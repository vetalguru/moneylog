package org.vetalguru.moneylog.screens

import org.vetalguru.moneylog.client.Books

/** A line of a bank that leaves nothing to ask, as one tap would record it. */
data class Clear(val item: InboxItem, val entry: Entry?) {
    /** It is recorded already and only gets its line; null when it is new. */
    val recorded: Guess.Recorded? get() = item.guess as? Guess.Recorded

    companion object {
        /**
         * Of [items] those that may be recorded all at once: recorded already
         * beyond doubt, a transfer between accounts of one book, a purchase
         * where the last ones were all alike. Whatever touches an income, its
         * share or a debt between the person and the family stays to be looked at.
         */
        fun of(items: List<InboxItem>, books: Books, plan: (Entry) -> Plan): List<Clear> = items.mapNotNull { i ->
            when (val g = i.guess) {
                is Guess.Recorded -> if (g.sure) Clear(i, null) else null
                is Guess.Similar -> null
                is Guess.Transfer -> g.entry.takeIf { g.sure && it.sourceAccount(books)?.book == it.targetAccount(books)?.book }
                is Guess.New -> g.entry.takeIf { g.always && it.id == null && it.mode == Mode.EXPENSE }
            }.let { x ->
                when (x) {
                    is Clear -> x
                    // A rate of today is no rate of that day.
                    is Entry -> if (!x.needsRate(books) && plan(x) is Plan.Ready) Clear(i, x) else null
                    else -> null
                }
            }
        }
    }
}
