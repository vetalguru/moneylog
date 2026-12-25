package org.vetalguru.moneylog.screens

import java.io.IOException
import java.util.concurrent.Executor
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.client.MonoAccount
import org.vetalguru.moneylog.client.MonoFeed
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

    // monobank answers one request a minute; the clock may be set back.
    private var asked = 0L

    /** Asks monobank which accounts the token opens, and keeps it if it does. */
    fun connect(token: String) {
        val key = token.trim()
        if (key.isEmpty()) return
        ask {
            val accounts = bank(key).accounts().filter { it.currency != null }
            prefs[TOKEN] = key
            prefs[ACCOUNTS] = accounts.joinToString("\n") { listOf(it.id, it.currency!!.name, it.type, it.card).joinToString("\t") }
        }
    }

    /** Forgets the token. What has come from the bank stays. */
    fun disconnect() {
        listOf(TOKEN, ACCOUNTS, LINKS).forEach { prefs[it] = null }
        refresh { it.copy(problem = null) }
    }

    /** Purchases of a monobank account go to [account] from now on; null stops it. */
    fun link(mono: String, account: String?, since: Long) {
        val others = state.links.filter { it.mono != mono }
        write(if (account == null) others else others + MonoLink(mono, account, since))
        refresh { it }
        tick()
    }

    /** Call it every minute while the app is open: it makes one request when there is something to ask. */
    fun tick() {
        val token = prefs[TOKEN] ?: return
        val time = now()
        if (!behind(state.links) || state.running || time - asked in 0 until (if (state.problem == null) PAUSE else FRESH)) return
        asked = time
        ask { write(MonoFeed(store, bank(token), now).step(state.links).links) }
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
        val links = rows(LINKS).map { r ->
            val f = r.iterator()
            MonoLink(f.next(), f.next(), f.next().toLong(), f.next().toLong(), f.next().toLongOrNull(), f.next().toLong())
        }
        return s.copy(
            connected = prefs[TOKEN] != null,
            accounts = rows(ACCOUNTS).map { r ->
                val f = r.iterator()
                MonoAccount(f.next(), Currency.of(f.next()), f.next(), f.next())
            },
            links = links,
            behind = behind(links),
        )
    }

    private fun behind(links: List<MonoLink>) = links.any { it.older != null || it.upTo < now() - FRESH }

    private fun write(links: List<MonoLink>) {
        prefs[LINKS] =
            links.joinToString("\n") { listOf(it.mono, it.account, it.since, it.upTo, it.older ?: "", it.end).joinToString("\t") }
    }

    private fun rows(key: String) = prefs[key].orEmpty().lines().filter { it.isNotEmpty() }.map { it.split('\t') }

    private companion object {
        const val TOKEN = "mono_token"
        const val ACCOUNTS = "mono_accounts"
        const val LINKS = "mono_links"
        const val MS = 1000L
        const val PAUSE = 60L
        const val FRESH = 300L
    }
}
