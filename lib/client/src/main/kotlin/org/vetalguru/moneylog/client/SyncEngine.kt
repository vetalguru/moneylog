package org.vetalguru.moneylog.client

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.vetalguru.offlinesync.Record as LibraryRecord
import org.vetalguru.offlinesync.ServerSync
import org.vetalguru.offlinesync.SyncServer

/** The records against a moneylog server. [server] tells servers and accounts apart: the address and the login. */
class SyncEngine(private val store: Store, private val api: ApiClient, private val server: String) {
    private val sync = ServerSync(
        store.records,
        object : SyncServer {
            override fun exchange(cursor: Long, changes: List<LibraryRecord>): SyncServer.Answer {
                val own = store.ownBooks()
                // The family's half of what another person paid: the server takes it only with the
                // other half, so it comes from their device. It is here when the books met in a folder.
                val mine = changes.filterNot { r ->
                    val pair = (r.body["pair"] as? JsonPrimitive)?.contentOrNull
                    r.kind == Kinds.TX && pair != null && own.none { it.id == pair }
                }
                val res = api.sync(cursor, own, mine.map { it.toWire() })
                return SyncServer.Answer(
                    res.cursor,
                    res.more,
                    res.records.map { it.toLibrary() },
                    res.dropped.map { Key(it.book, it.kind, it.id) },
                )
            }
        },
        server,
    )

    /** How many changes here the server has not seen. */
    val unsent: Int get() = sync.unsent

    fun run(): ServerSync.Report {
        if (store.lastSync(server) == null) store.adopt(api.books())
        return sync.sync().also { store.synced(server) }
    }
}
