package org.vetalguru.moneylog.client

/** Which account here a monobank account fills, and how far it has been read. All times in seconds. */
data class MonoLink(
    val mono: String,
    val account: String,
    /** Nothing before this is asked for. */
    val since: Long,
    /** Everything before this is here. */
    val upTo: Long = since,
    /** A stretch longer than one page is being read, newest first: from this moment back. */
    val older: Long? = null,
    /** The end of that stretch. */
    val end: Long = 0,
)

/**
 * Reads statements bit by bit. monobank allows one request a minute, so
 * [step] makes one and says what to do next time; nothing is lost when the
 * app closes in between, because the links are kept after every step.
 */
class MonoFeed(private val store: Store, private val bank: Mono, private val now: () -> Long = { System.currentTimeMillis() / MS }) {
    /** [left] is false when everything up to now is here. */
    data class Step(val links: List<MonoLink>, val added: Int, val left: Boolean)

    fun step(links: List<MonoLink>): Step {
        val time = now()
        val next = links.filter { store.books.account(it.account) != null }
            .minByOrNull { if (it.older == null) it.upTo else 0 } ?: return Step(links, 0, left = false)
        // A held payment may change for days after it was made.
        val from = maxOf(next.since, next.upTo - OVERLAP)
        val end = next.older ?: minOf(time, from + Mono.MAX_SPAN)
        val lines = bank.statement(next.mono, from, end)
        val added = store.addBank(lines.mapNotNull { line(it, next.account) })
        val oldest = lines.minOfOrNull { it.time } ?: end
        val whole = if (next.older == null) end else next.end
        val done = if (lines.size >= Mono.PAGE &&
            oldest < end
        ) {
            next.copy(older = oldest, end = whole)
        } else {
            next.copy(upTo = whole, older = null, end = 0)
        }
        val all = links.map { if (it.mono == next.mono) done else it }
        return Step(all, added, left = all.any { it.older != null || it.upTo < time })
    }

    private fun line(m: MonoLine, account: String): BankLine? {
        val a = store.books.account(account) ?: return null
        if (m.amount == 0L) return null
        val id = "mono-" + m.id.map { if (it.isLetterOrDigit() || it == '-') it else '_' }.joinToString("")
        if (id.length > MAX_ID) return null
        val words = listOf(m.description.replace('\n', ' '), m.comment.orEmpty()).filter { it.isNotBlank() }.joinToString(". ")
        return BankLine(id, a.book, a.id, m.time * MS, m.amount, words, m.mcc.coerceIn(0, MAX_MCC), m.hold)
    }

    private companion object {
        const val MS = 1000L
        const val OVERLAP = 3 * 86_400L
        const val MAX_ID = 64
        const val MAX_MCC = 9999
    }
}
