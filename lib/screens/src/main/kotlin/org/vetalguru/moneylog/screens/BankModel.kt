package org.vetalguru.moneylog.screens

import java.io.IOException
import java.util.concurrent.Executor
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.client.MonoAccount
import org.vetalguru.moneylog.client.MonoFeed
import org.vetalguru.moneylog.client.MonoJar
import org.vetalguru.moneylog.client.MonoLink
import org.vetalguru.moneylog.client.MonoTokenException
import org.vetalguru.moneylog.client.MonoTooSoonException
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency

enum class BankProblem { BAD_TOKEN, UNREACHABLE }

data class BankState(
    val connected: Boolean = false,
    val accounts: List<MonoAccount> = emptyList(),
    val links: List<MonoLink> = emptyList(),
    val jars: List<MonoJar> = emptyList(),
    val jarLinks: List<JarLink> = emptyList(),
    val running: Boolean = false,
    /** Older purchases are still on their way: one request a minute. */
    val behind: Boolean = false,
    val problem: BankProblem? = null,
)

/**
 * monobank on this device. The token stays in this device's own settings:
 * it is not a record, so it is neither synced nor copied to a file.
 */
class BankModel(
    private val store: Store,
    private val prefs: Prefs,
    private val background: Executor,
    private val changed: () -> Unit,
    private val bank: (String) -> Mono = { Mono(it) },
    private val now: () -> Long = { System.currentTimeMillis() / MS },
) {
    @Volatile
    var state = read(BankState())
        private set

    private val reading = Any()

    // monobank answers one request a minute; the clock may be set back.
    private var asked = 0L

    /** Asks monobank which accounts the token opens, and keeps it if it does. */
    fun connect(token: String) {
        val key = token.trim()
        if (key.isEmpty()) return
        ask {
            readAccounts(key)
            prefs[TOKEN] = key
        }
    }

    private fun readAccounts(key: String) {
        val time = now()
        val client = bank(key).client()
        prefs[ACCOUNTS] = client.accounts.filter { it.currency != null }.joinToString("\n") {
            listOf(it.id, it.currency!!.name, it.type, it.card, it.balance ?: "", it.limit, time).joinToString("\t")
        }
        val jars = client.jars.filter { it.currency != null }.map { it.copy(title = it.title.replace(blank, " ").trim(), at = time) }
        prefs[JARS] = jars.joinToString("\n") { listOf(it.id, it.currency!!.name, it.title, it.balance, it.at).joinToString("\t") }
        synchronized(reading) {
            // Renamed there: the older lines of a card still have the older name.
            write(jarLinks().map { l -> jars.find { it.id == l.jar }?.let { l.copy(titles = l.titles + it.title) } ?: l })
        }
    }

    /** What goes into this jar and out of it is a transfer to [account] and from it; null stops it. */
    fun linkJar(jar: String, account: String?) {
        synchronized(reading) {
            val title = state.jars.find { it.id == jar }?.title
            val before = jarLinks().find { it.jar == jar }
            val others = jarLinks().filter { it.jar != jar }
            write(if (account == null) others else others + JarLink(jar, account, before?.titles.orEmpty() + listOfNotNull(title)))
        }
        refresh { it }
    }

    @JvmName("writeJars")
    private fun write(links: List<JarLink>) {
        prefs[JAR_LINKS] = links.joinToString("\n") { (listOf(it.jar, it.account) + it.titles).joinToString("\t") }
    }

    private fun jarLinks() = rows(JAR_LINKS).map { JarLink(it[0], it[1], it.drop(2).toSet()) }

    /** Forgets the token. What has come from the bank stays. */
    fun disconnect() {
        listOf(TOKEN, ACCOUNTS, LINKS, JARS, JAR_LINKS).forEach { prefs[it] = null }
        refresh { it.copy(problem = null) }
    }

    /**
     * Purchases of a monobank account from [since] on go to [account]; null
     * stops it. For one that is connected already it changes the first day:
     * nothing that is here goes away, and what is missing is read.
     */
    fun link(mono: String, account: String?, since: Long) {
        synchronized(reading) {
            val before = state.links.find { it.mono == mono }
            val others = state.links.filter { it.mono != mono }
            write(
                when {
                    account == null -> others
                    before?.account == account -> others + before.startingAt(minOf(since, now()), now())
                    else -> others + MonoLink.from(mono, account, since, now())
                },
            )
            if (account != null) Accounts.beforeOlder(store, account, since * MS)
        }
        refresh { it }
        tick()
    }

    /** Call it every minute while the app is open: it makes one request when there is something to ask. */
    fun tick() {
        val token = prefs[TOKEN] ?: return
        val time = now()
        if (state.running || !(behind(state.links) || isOld())) return
        if (time - asked in 0 until (if (state.problem == null) PAUSE else MonoFeed.FRESH)) return
        asked = time
        ask { step(token) }
    }

    // The person may choose another day or account while the bank is answering: then the answer counts for nothing, and it is asked again.
    private fun step(token: String) {
        if (isOld()) return readAccounts(token)
        val asked = state.links
        val read = MonoFeed(store, bank(token), now).step(asked)
        synchronized(reading) { if (kept() == asked) write(read) }
    }

    // A limit may change, and up to 0.7 neither it nor the jars were kept: a look a day, in place of a
    // statement. A jar has no statement, so its balance is asked for more often.
    private fun isOld(): Boolean {
        val time = now()
        val used = state.jars.filter { j -> state.jarLinks.any { it.jar == j.id } }
        return prefs[JARS] == null || used.any { time - it.at > QUARTER } ||
            state.accounts.any { a -> state.links.any { it.mono == a.id } && time - a.at > DAY }
    }

    private fun ask(block: () -> Unit) {
        refresh { it.copy(running = true) }
        background.execute {
            val problem = try {
                block()
                null
            } catch (_: MonoTooSoonException) {
                // The next minute will do.
                state.problem
            } catch (_: MonoTokenException) {
                BankProblem.BAD_TOKEN
            } catch (_: IOException) {
                BankProblem.UNREACHABLE
            }
            refresh { it.copy(running = false, problem = problem) }
        }
    }

    private fun refresh(f: (BankState) -> BankState) {
        synchronized(this) { state = read(f(state)) }
        changed()
    }

    private fun read(s: BankState): BankState {
        val links = kept()
        return s.copy(
            connected = prefs[TOKEN] != null,
            accounts = rows(ACCOUNTS).map { r ->
                val f = r.iterator()
                val a = MonoAccount(f.next(), Currency.of(f.next()), f.next(), f.next())
                if (f.hasNext()) a.copy(balance = f.next().toLongOrNull(), limit = f.next().toLong(), at = f.next().toLong()) else a
            },
            links = links,
            jars = rows(JARS).map { r ->
                val f = r.iterator()
                MonoJar(f.next(), currency = Currency.of(f.next()), title = f.next(), balance = f.next().toLong(), at = f.next().toLong())
            },
            jarLinks = jarLinks(),
            behind = behind(links),
        )
    }

    private fun kept(): List<MonoLink> = rows(LINKS).map { r ->
        val f = r.iterator()
        val l = MonoLink(f.next(), f.next(), f.next().toLong(), f.next().toLong(), f.next().toLongOrNull(), f.next().toLong())
        // Up to 0.7 everything was read from the first day on.
        if (f.hasNext()) l.copy(have = f.next().toLong()) else l
    }

    private fun behind(links: List<MonoLink>) = links.any { it.isLoading || it.isLate(now()) }

    private fun write(links: List<MonoLink>) {
        prefs[LINKS] = links.joinToString("\n") { row(it).joinToString("\t") }
    }

    private fun row(l: MonoLink): List<String> =
        listOf(l.mono, l.account, "${l.since}", "${l.upTo}", l.older?.toString().orEmpty(), "${l.end}", "${l.have}")

    private fun rows(key: String) = prefs[key].orEmpty().lines().filter { it.isNotEmpty() }.map { it.split('\t') }

    private companion object {
        const val TOKEN = "mono_token"
        const val ACCOUNTS = "mono_accounts"
        const val LINKS = "mono_links"
        const val JARS = "mono_jars"
        const val JAR_LINKS = "mono_jar_links"
        val blank = Regex("\\s+")
        const val MS = 1000L
        const val PAUSE = 60L
        const val DAY = 86_400L
        const val QUARTER = 21_600L
    }
}
