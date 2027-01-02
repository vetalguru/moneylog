package org.vetalguru.moneylog.client

import kotlin.math.abs

/** Which account here a monobank account fills, and how far it has been read. All times in seconds. */
data class MonoLink(
    val mono: String,
    val account: String,
    /** Nothing before this is asked for. */
    val since: Long,
    /** Everything from [have] to this is here. */
    val upTo: Long = since,
    /** A stretch longer than one page is being read, newest first: from this moment back. */
    val older: Long? = null,
    /** The end of that stretch. */
    val end: Long = 0,
    /** How far back it has been read: it goes on towards [since], newest first. */
    val have: Long = since,
) {
    /** What was bought before is still to come. */
    val isLoading: Boolean get() = have > since

    /** How many requests it takes at least, one a minute. */
    val requests: Int get() = if (isLoading) ((have - since + Mono.MAX_SPAN - 1) / Mono.MAX_SPAN).toInt() else 0

    /** Whether there may be new purchases that nobody asked for yet. */
    fun isLate(now: Long, patience: Long = MonoFeed.FRESH): Boolean = older != null || upTo < now - patience

    /** Another first day. What is here stays; what is missing before it is read. */
    fun startingAt(day: Long, now: Long): MonoLink = if (day < upTo) copy(since = day) else from(mono, account, day, now)

    companion object {
        /** Nothing is read yet: it begins with the newest and goes back to [since]. */
        fun from(mono: String, account: String, since: Long, now: Long) = MonoLink(mono, account, minOf(since, now), upTo = now, have = now)
    }
}

/**
 * Reads statements bit by bit. monobank allows one request a minute, so
 * [step] makes one and says what to do next time; nothing is lost when the
 * app closes in between, because the links are kept after every step.
 */
class MonoFeed(private val store: Store, private val bank: Mono, private val now: () -> Long = { System.currentTimeMillis() / MS }) {
    /** One request: new purchases first, then those of before the time that is here. */
    fun step(links: List<MonoLink>): List<MonoLink> {
        val time = now()
        val open = links.filter { store.books.account(it.account) != null }
        val loading = open.filter { it.isLoading }.maxByOrNull { it.have }
        // With many accounts the new purchases alone would take every minute.
        val patience = if (loading == null) FRESH else FRESH + open.size * 2 * MINUTE
        val late = open.filter { it.isLate(time, patience) }.minByOrNull { if (it.older == null) it.upTo else 0 }
        val done = late?.let { forward(it, time) } ?: loading?.let(::back) ?: return links
        return links.map { if (it.mono == done.mono) done else it }
    }

    private fun forward(l: MonoLink, time: Long): MonoLink {
        // A held payment may change for days after it was made.
        val from = maxOf(l.since, l.upTo - OVERLAP)
        val end = l.older ?: minOf(time, from + Mono.MAX_SPAN)
        val whole = if (l.older == null) end else l.end
        val rest = read(l, from, end)
        return if (rest != null) l.copy(older = rest, end = whole) else l.copy(upTo = whole, older = null, end = 0)
    }

    private fun back(l: MonoLink): MonoLink {
        val from = maxOf(l.since, l.have - Mono.MAX_SPAN)
        return l.copy(have = read(l, from, l.have) ?: from)
    }

    /** Null when everything between the two is here, or the moment that it came back to: a page has an end. */
    private fun read(l: MonoLink, from: Long, to: Long): Long? {
        val lines = bank.statement(l.mono, from, to)
        keep(l.account, lines)
        val oldest = lines.minOfOrNull { it.time } ?: to
        return oldest.takeIf { lines.size >= Mono.PAGE && it < to }
    }

    private fun keep(account: String, lines: List<MonoLine>) {
        val a = store.books.account(account) ?: return
        val here = store.books.bank.associateBy { it.id }
        val balances = HashMap<String, Long>()
        // Purchases that came from a file already, each good for one of the bank's.
        val files = store.books.bank.filterTo(ArrayList()) { it.account == a.id && it.isFromFile }
        val fresh = lines.mapNotNull { m -> line(m, a)?.also { l -> m.balance?.let { balances[l.id] = it } } }.filter { l ->
            val known = here[l.id]
            when {
                known == null -> files.indexOfFirst { it.amount == l.amount && abs(it.at - l.at) < MINUTE * MS }.let { i ->
                    if (i >= 0) balances.remove(l.id)?.let { balances[files.removeAt(i).id] = it }
                    i < 0
                }

                // The account was chosen anew: what the person has dealt with stays where it is.
                known.account != a.id -> known.tx == null && !known.skip

                else -> true
            }
        }
        store.forgetBank(fresh.filter { l -> here[l.id].let { it != null && it.book != l.book } }.map { it.id })
        store.keepBalances(balances)
        store.addBank(fresh)
    }

    private fun line(m: MonoLine, a: Account): BankLine? {
        if (m.amount == 0L) return null
        val id = "mono-" + m.id.map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")
        if (id.length > MAX_ID) return null
        val words = listOf(m.description.replace('\n', ' '), m.comment.orEmpty()).filter { it.isNotBlank() }.joinToString(". ")
        return BankLine(id, a.book, a.id, m.time * MS, m.amount, words, m.mcc.coerceIn(0, MAX_MCC), m.hold)
    }

    companion object {
        /** New purchases are asked for once in so many seconds. */
        const val FRESH = 300L
        private const val MINUTE = 60L
        private const val MS = 1000L
        private const val OVERLAP = 3 * 86_400L
        private const val MAX_ID = 64
        private const val MAX_MCC = 9999
    }
}
