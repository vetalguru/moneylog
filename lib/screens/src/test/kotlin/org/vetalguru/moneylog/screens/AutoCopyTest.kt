package org.vetalguru.moneylog.screens

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.AutoBackup
import org.vetalguru.moneylog.client.BackupFolder
import org.vetalguru.moneylog.client.Retention

private class MemoryFolder : BackupFolder {
    val files = LinkedHashMap<String, Pair<Long, ByteArray>>()
    var broken = false
    private var clock = 0L

    private fun reach() {
        if (broken) throw IOException("gone")
    }

    override fun list(): List<BackupFolder.Entry> = reach().let { files.map { BackupFolder.Entry(it.key, it.value.first) } }
    override fun read(name: String) = reach().let { files.getValue(name).second }
    override fun write(name: String, bytes: ByteArray) {
        reach()
        files[name] = ++clock to bytes
    }
    override fun delete(name: String) {
        reach()
        files.remove(name)
    }
}

class AutoCopyTest {
    private val folder = MemoryFolder()
    private val waiting = ArrayList<() -> Unit>()
    private val folders = object : Folders {
        override fun open(id: String) = folder
        override fun label(id: String) = "Documents/$id"
    }

    private fun desk(name: String, start: Boolean = true) = Desk(name, start, folders = folders, outside = Outside(later = { _, f -> waiting += f }))

    private fun minute() = waiting.toList().also { waiting.clear() }.forEach { it() }

    @Test
    fun `several changes make one copy`() {
        val d = desk("phone")
        d.buy("450")
        assertTrue(folder.files.isEmpty())
        d.app.pickFolder("moneylog")
        assertEquals("Documents/moneylog", d.app.copy.folder)
        assertEquals(1, folder.files.size)
        waiting.clear()
        d.clock += 60_000
        d.buy("95")
        d.buy("96")
        assertEquals(1, folder.files.size)
        minute()
        assertEquals(2, folder.files.size)
        assertTrue(d.app.copy.last!! > 0)
        d.app.copyNow()
        assertEquals("nothing changed", 2, folder.files.size)
        d.app.pickFolder(null)
        d.buy("97")
        minute()
        assertEquals(2, folder.files.size)
        assertNull(d.app.copy.folder)
    }

    @Test
    fun `the newest ten of a day stay, and nothing of another device goes`() {
        val other = desk("computer")
        other.app.pickFolder("x")
        val d = desk("phone")
        d.app.pickFolder("x")
        repeat(15) {
            d.clock += 60_000
            d.buy("1")
            minute()
        }
        val mine = AutoBackup.prefix(d.store.deviceId)
        assertEquals(Retention.LATEST, folder.files.keys.count { it.startsWith(mine) })
        assertEquals(1, folder.files.keys.count { it.startsWith(AutoBackup.prefix(other.store.deviceId)) })
    }

    @Test
    fun `a new device takes the newest copy from the folder`() {
        val old = desk("old")
        old.buy("450")
        old.app.pickFolder("x")
        folder.files["moneylog-2027.json"] = 1_000L to "broken".toByteArray()
        folder.files["photo.json"] = 2_000L to old.app.copyText().toByteArray()
        val new = desk("new", start = false)
        new.app.pickFolder("x")
        assertFalse(new.app.isNew)
        assertEquals(old.books.operations, new.books.operations)
        val empty = desk("empty", start = false)
        folder.files.clear()
        empty.app.pickFolder("x")
        assertTrue(empty.app.isNew)
        assertTrue("nothing to copy yet", folder.files.isEmpty())
    }

    @Test
    fun `a lost folder says so and recovers`() {
        val d = desk("phone")
        d.app.pickFolder("x")
        folder.broken = true
        d.clock += 60_000
        d.buy("450")
        minute()
        assertTrue(d.app.copy.failed)
        folder.broken = false
        d.app.copyNow()
        assertFalse(d.app.copy.failed)
        assertEquals(2, folder.files.size)
    }
}
