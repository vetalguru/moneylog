package org.vetalguru.moneylog.client

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/**
 * Everything on a device in one file, readable without the app: JSON with
 * the records as they are in api/openapi.yaml. Loading a copy never throws
 * anything away: of two versions of a record the later one stays.
 */
@Serializable
data class Backup(
    @EncodeDefault val format: String = FORMAT,
    @EncodeDefault val version: Int = VERSION,
    @SerialName("exported_at") val exportedAt: Long,
    val books: List<Book>,
    val records: List<Record>,
) {
    fun toJson(): String = wire.encodeToString(serializer(), this)

    /** The same with other book ids, inside the records too. */
    internal fun moved(to: List<Book>): Backup {
        val ids = books.mapNotNull { b -> to.find { it.kind == b.kind }?.let { b.id to it.id } }.filter { it.first != it.second }
        if (ids.isEmpty()) return this
        fun String.moved() = ids.fold(this) { s, (from, into) -> if (s == from) into else s }
        return copy(
            books = books.map { it.copy(id = it.id.moved()) },
            records = records.map { r ->
                val body = ids.fold(r.body.toString()) { s, (from, into) -> s.replace(from, into) }
                r.copy(book = r.book.moved(), id = r.id.moved(), body = wire.decodeFromString(body))
            },
        )
    }

    companion object {
        const val FORMAT = "moneylog-backup"
        const val VERSION = 1

        /** Null when [text] is not a copy that this version can read. */
        fun parse(text: String): Backup? = try {
            wire.decodeFromString(serializer(), text).takeIf { b ->
                b.format == FORMAT && b.version in 1..VERSION &&
                    b.books.map { it.kind }.toSet() == BookKind.entries.toSet() &&
                    b.books.size == BookKind.entries.size &&
                    b.records.all { r -> b.books.any { it.id == r.book } }
            }
        } catch (_: SerializationException) {
            null
        }
    }
}
