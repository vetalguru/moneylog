package org.vetalguru.moneylog.client

import org.vetalguru.offlinesync.FolderSync
import org.vetalguru.offlinesync.SpaceFolder
import org.vetalguru.offlinesync.SpaceSecret
import org.vetalguru.offlinesync.Storage
import org.vetalguru.offlinesync.WrongKeyException

/**
 * Both books in a folder on a network storage. The own book's code opens
 * everything of one person, because the family book's code is a setting in
 * it. Another person of the family gets only the family book's code.
 */
class FolderBooks(private val store: Store, private val storage: Storage, private val ownCode: String) {
    /** One exchange of both books. Keep one object: two syncs at once are one too many. */
    private val syncs by lazy {
        val own = SpaceSecret.parse(ownCode)!!
        val family = SpaceSecret.parse(store.books.setting(store.books.me, FAMILY_CODE)!!)!!
        listOf(store.books.me to own, store.books.family!! to family).map { (book, secret) ->
            FolderSync(storage, store.records, book, secret)
        }
    }

    fun sync(): List<FolderSync.Report> = syncs.map { it.sync() }

    /** Changes that are not in the folder yet. Needs no network. */
    val unsent: Int get() = syncs.sumOf { it.unsent }

    /** Leaves the folder. The records stay here and there. */
    fun forget() = syncs.forEach { it.forget() }

    companion object {
        private const val APP = "moneylog"
        private const val FAMILY_CODE = "folder-family"

        class UnknownCodeException : IllegalArgumentException("no book in this folder opens with the code")

        /** The folder has books already, so it takes their code to join them. */
        class FolderTakenException : IllegalStateException("the folder has books of its own")

        /** A code for [start]. Keep it before the first call: a call that was cut short goes on with the same one. */
        fun newCode(): String = SpaceSecret.random().code

        /** The first device of a person. [familyCode] is the code another person of the family gave. */
        fun start(store: Store, storage: Storage, ownCode: String, familyCode: String? = null): FolderBooks {
            val own = SpaceSecret.parse(ownCode) ?: throw UnknownCodeException()
            val mine = setOf(store.books.me, store.books.family)
            if (familyCode == null && (SpaceFolder.spaces(storage, APP) - mine).isNotEmpty()) throw FolderTakenException()
            create(storage, store.books.me, own)
            val family = if (familyCode == null) {
                val secret = store.books.setting(store.books.me, FAMILY_CODE)?.let(SpaceSecret::parse) ?: SpaceSecret.random()
                // Before the folder has it, or a start that is cut short could not go on.
                store.setSetting(store.books.me, FAMILY_CODE, secret.code)
                create(storage, store.books.family!!, secret)
            } else {
                store.adopt(listOf(Book(find(storage, familyCode), BookKind.FAMILY)))
                SpaceSecret.parse(familyCode)!!
            }
            store.setSetting(store.books.me, FAMILY_CODE, family.code)
            return FolderBooks(store, storage, own.code)
        }

        private fun create(storage: Storage, book: String, secret: SpaceSecret): SpaceSecret = try {
            SpaceFolder.create(storage, book, APP, secret)
        } catch (e: WrongKeyException) {
            throw FolderTakenException().initCause(e)
        }

        /** Another device of the same person. */
        fun join(store: Store, storage: Storage, ownCode: String): FolderBooks {
            val own = find(storage, ownCode)
            // Look first and send later: the operations here must name the right family book.
            val there = SpaceFolder.look(storage, own, SpaceSecret.parse(ownCode)!!)
            val familyCode = there.firstNotNullOf { r ->
                r.takeIf {
                    it.kind == Kinds.SETTING && it.id == FAMILY_CODE
                }?.let { wire.decodeFromJsonElement(SettingBody.serializer(), it.body).value }
            }
            store.adopt(listOf(Book(own, BookKind.PERSONAL), Book(find(storage, familyCode), BookKind.FAMILY)))
            store.setSetting(own, FAMILY_CODE, familyCode)
            return FolderBooks(store, storage, ownCode)
        }

        private fun find(storage: Storage, code: String): String =
            SpaceSecret.parse(code)?.let { SpaceFolder.find(storage, APP, it) } ?: throw UnknownCodeException()
    }
}
