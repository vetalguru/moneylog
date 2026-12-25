package org.vetalguru.moneylog

import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataDirTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun `settings outlive a restart`() {
        val file = tmp.root.toPath().resolve("settings.properties")
        FilePrefs(file).apply {
            set("theme", "dark")
            set("name", "Олена = 1")
            set("theme", null)
        }
        assertNull(FilePrefs(file)["theme"])
        assertEquals("Олена = 1", FilePrefs(file)["name"])
    }

    @Test
    fun `copies go to a folder on the disk`() {
        val folder = DiskFolder(tmp.root)
        folder.write("a.json", byteArrayOf(1))
        folder.write("a.json", byteArrayOf(2))
        assertEquals(listOf("a.json"), folder.list().map { it.name })
        assertEquals(2.toByte(), folder.read("a.json").single())
        folder.delete("a.json")
        folder.delete("a.json")
        assertTrue(folder.list().isEmpty())
        assertThrows(java.io.IOException::class.java) { DiskFolder(java.io.File(tmp.root, "none")).list() }
    }

    @Test
    fun `the folder follows the system`() {
        val dir = DataDir.default({ if (it == "XDG_DATA_HOME") "/x" else null }, "/home/alex")
        assertEquals("moneylog", dir.fileName.toString())
        if (java.io.File.separatorChar == '/') {
            assertEquals(Path.of("/x/moneylog"), dir)
            assertEquals(Path.of("/home/alex/.local/share/moneylog"), DataDir.default({ null }, "/home/alex"))
        }
        assertTrue(DataDir.claim(tmp.root.toPath().resolve("a")))
    }
}
