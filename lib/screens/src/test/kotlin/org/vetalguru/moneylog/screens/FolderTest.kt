package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.vetalguru.moneylog.client.FolderAddress
import org.vetalguru.offlinesync.LocalFolder
import org.vetalguru.offlinesync.Storage
import org.vetalguru.offlinesync.StorageException

/** The books in a folder, as the screens see it. */
class FolderTest {
    @get:Rule
    val dir = TemporaryFolder()

    private var failure: StorageException? = null
    private val asked = ArrayList<Triple<FolderAddress, String, String>>()

    // The desks' own clock stands in the past, so the folder says no times unless asked to.
    private var times = false

    private fun storage(a: FolderAddress, user: String, password: String): Storage {
        asked += Triple(a, user, password)
        val real = LocalFolder(dir.root.toPath())
        return object : Storage by real {
            override fun list(dir: String) = failure?.let { throw it } ?: real.list(dir).map { if (times) it else it.copy(modified = null) }
            override fun read(path: String) = failure?.let { throw it } ?: real.read(path)
        }
    }

    private fun desk(name: String, start: Boolean = true) = Desk(name, start, outside = Outside(storage = ::storage))

    private val nas = "//nas/home/money"
    private fun Desk.connect(code: String = "") = app.folder.connect(nas, "alex", "secret", code)
    private val Desk.folder get() = app.folder.state

    @Test
    fun `a purchase on the phone is on the computer`() {
        val phone = desk("phone")
        phone.buy("450")
        phone.connect()
        assertNull(phone.folder.problem)
        assertEquals(nas, phone.folder.address)
        assertEquals("alex", asked.last().second)
        assertTrue(phone.folder.last!! > 0)

        val computer = desk("computer", start = false)
        computer.connect(phone.folder.code)
        assertNull(computer.folder.problem)
        assertFalse(computer.app.isNew)
        assertEquals(phone.books.operations, computer.books.operations)

        // A change goes at once; the other device asks every minute.
        computer.buy("95", Whose.MINE)
        assertEquals(0, computer.folder.waiting)
        phone.app.everyMinute()
        assertEquals(computer.books.operations.toSet(), phone.books.operations.toSet())
    }

    @Test
    fun `with no network everything waits and then goes`() {
        val phone = desk("phone")
        phone.connect()
        failure = StorageException.Offline("no network")
        phone.buy("450")
        assertEquals(FolderProblem.UNREACHABLE, phone.folder.problem)
        assertTrue(phone.folder.waiting > 0)
        failure = null
        phone.app.everyMinute()
        assertNull(phone.folder.problem)
        assertEquals(0, phone.folder.waiting)
    }

    @Test
    fun `says who can help`() {
        val phone = desk("phone")
        phone.app.folder.connect("nas", "", "", "")
        assertEquals(FolderProblem.BAD_ADDRESS, phone.folder.problem)
        failure = StorageException.Denied("no")
        phone.connect()
        assertEquals(FolderProblem.DENIED, phone.folder.problem)
        assertNull("not connected yet", phone.folder.address)
        failure = StorageException.Full("no")
        phone.connect()
        assertEquals(FolderProblem.FULL, phone.folder.problem)
        failure = null
        phone.connect()
        assertNull(phone.folder.problem)

        val other = desk("other")
        other.connect()
        assertEquals(FolderProblem.TAKEN, other.folder.problem)
        other.connect("0000-0000")
        assertEquals(FolderProblem.WRONG_CODE, other.folder.problem)
        dir.root.listFiles()!!.forEach { it.deleteRecursively() }
        phone.app.everyMinute()
        assertEquals(FolderProblem.EMPTY, phone.folder.problem)
    }

    @Test
    fun `an empty device needs a code, and the way out keeps the records`() {
        val new = desk("new", start = false)
        new.connect()
        assertEquals(FolderProblem.WRONG_CODE, new.folder.problem)
        val phone = desk("phone")
        phone.buy("450")
        phone.connect()
        val before = phone.books.operations
        phone.app.folder.disconnect()
        assertNull(phone.folder.address)
        assertEquals("", phone.folder.code)
        assertEquals(before, phone.books.operations)
        assertTrue(phone.prefs.map.none { it.value == "secret" })
    }

    @Test
    fun `after a restart it goes on by itself`() {
        val phone = desk("phone")
        phone.connect()
        val again = Desk("phone", start = false, outside = Outside(storage = ::storage), before = phone)
        assertEquals(nas, again.folder.address)
        assertEquals(phone.folder.code, again.folder.code)
        again.buy("10")
        assertNull(again.folder.problem)
        assertEquals(0, again.folder.waiting)
    }

    @Test
    fun `clocks far apart are said, and the exchange still works`() {
        val phone = desk("phone")
        times = true
        phone.connect()
        phone.buy("10")
        assertEquals(FolderProblem.CLOCK, phone.folder.problem)
        assertEquals(0, phone.folder.waiting)
    }

    @Test
    fun `every problem has words in every language`() {
        for ((code, _) in Words.languages) {
            val texts = FolderProblem.entries.map { Words.of(code).problem(it) }
            assertEquals(texts.size, texts.filter { it.isNotBlank() }.distinct().size)
        }
    }
}
