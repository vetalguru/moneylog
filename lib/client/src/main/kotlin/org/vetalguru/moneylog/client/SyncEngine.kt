package org.vetalguru.moneylog.client

/**
 * One sync: push what the server has not seen, pull what is new, and repeat
 * while either side has more. Each round is applied in one transaction, so
 * a lost connection loses nothing: the next sync goes on from there.
 */
class SyncEngine(private val store: Store, private val api: ApiClient) {
    data class Report(val rounds: Int, val pushed: Int, val pulled: Int)

    fun run(): Report {
        if (store.lastSync == null) store.adopt(api.books())
        var pushed = 0
        var pulled = 0
        for (round in 1..MAX_ROUNDS) {
            val out = store.pending(BATCH)
            val res = api.sync(store.cursor, store.ownBooks(), out)
            store.apply(res.cursor, res.records, res.dropped, out)
            pushed += out.size
            pulled += res.records.size
            if (!res.more && store.pendingCount == 0) return Report(round, pushed, pulled)
        }
        error("the sync did not finish in $MAX_ROUNDS rounds")
    }

    companion object {
        /** The most records the server takes at once. */
        const val BATCH = 1000
        private const val MAX_ROUNDS = 500
    }
}
