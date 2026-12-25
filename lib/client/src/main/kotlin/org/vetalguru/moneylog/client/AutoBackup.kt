package org.vetalguru.moneylog.client

import java.io.IOException
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * A folder the person picked outside the app: it stays after the app is
 * removed. Every call throws [IOException] when the folder can't be
 * reached, for example after it was deleted.
 */
interface BackupFolder {
    /** A file in the folder: its name and when it was last written (ms). */
    data class Entry(val name: String, val modified: Long)

    fun list(): List<Entry>
    fun read(name: String): ByteArray

    /** Writes [bytes] as [name], replacing a file of that name. */
    fun write(name: String, bytes: ByteArray)
    fun delete(name: String)
}

/**
 * The automatic copy: the same file as a copy saved by hand, written into
 * [folder] when the records changed since the last one. Each copy is a new
 * file, so a failed write never spoils the one before it. Which copies of
 * this device stay is [Retention]'s rule: they reach back for years. Copies
 * of another device in the same folder are left alone.
 */
class AutoBackup(private val store: Store, private val folder: BackupFolder, private val zone: ZoneId = ZoneId.systemDefault()) {
    /** What a run did: [written] is the new copy's name, or null when nothing changed since [hash]. */
    data class Saved(val written: String?, val hash: String)

    /** A copy found in the folder. */
    data class Found(val name: String, val copy: Backup)

    /** Writes a new copy unless the records are those of the copy with [lastHash] and a copy is still there. */
    fun run(lastHash: String?): Saved {
        val copy = store.backup()
        val hash = sha256(copy.copy(exportedAt = 0).toJson())
        val mine = prefix(store.deviceId)
        val names = folder.list().map { it.name }.filter { it.startsWith(mine) }
        if (hash == lastHash && names.isNotEmpty()) return Saved(null, hash)
        val at = Instant.ofEpochMilli(copy.exportedAt).atZone(zone)
        val name = "$mine${stamp.format(at)}-n${copy.records.count { !it.deleted }}.json.gz"
        folder.write(name, copy.toGzip())
        val copies = (names + name).distinct().mapNotNull { Retention.parse(it, mine) }
        val keep = Retention.keep(copies, at.toLocalDate())
        copies.filter { it.name !in keep }.forEach { folder.delete(it.name) }
        return Saved(name, hash)
    }

    /** The newest copy in the folder that can be read: automatic or saved by hand, of any device. */
    fun newest(): Found? = folder.list()
        .filter { it.name.startsWith(NAME) && JSON in it.name }
        .sortedWith(compareByDescending<BackupFolder.Entry> { it.modified }.thenByDescending { it.name })
        .firstNotNullOfOrNull { e -> Backup.parse(folder.read(e.name))?.let { Found(e.name, it) } }

    companion object {
        private const val NAME = "moneylog"
        private const val JSON = ".json"
        private const val DEVICE_CHARS = 8
        private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")

        /** `moneylog-auto-<first 8 characters of the device id>-`; then the local time, so that names sort by time. */
        fun prefix(device: String): String = "$NAME-auto-${device.filter { it.isLetterOrDigit() }.take(DEVICE_CHARS)}-"

        private fun sha256(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
