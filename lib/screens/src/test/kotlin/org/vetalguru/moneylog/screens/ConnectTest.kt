package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.vetalguru.moneylog.client.TestServer
import org.vetalguru.moneylog.core.Claim

/** The app and the real server: what a person would do on a phone and a computer. */
class ConnectTest {
    @get:Rule
    val server = TestServer()

    private fun Desk.connect(login: String = "alex", password: String = TestServer.PASSWORD) = app.connect(server.url, login, password)
    private fun Desk.ids() = books.operations.map { it.book to it.id }.toSet()

    @Test
    fun `a purchase recorded with no network shows on both`() {
        val phone = Desk("phone", someone = "")
        val computer = Desk("computer", someone = "")
        phone.connect()
        computer.connect()
        server.stop()
        val bought = phone.buy("860", party = "Market")
        assertEquals(SyncProblem.UNREACHABLE, phone.app.sync.problem)
        assertEquals(2, phone.app.sync.waiting)
        val typed = computer.buy("95", Whose.MINE, "cafe")
        server.start()
        phone.app.syncNow()
        computer.app.syncNow()
        phone.app.syncNow()
        for (d in listOf(phone, computer)) {
            assertNull(d.app.sync.problem)
            assertEquals(0, d.app.sync.waiting)
            assertEquals(setOf(bought, typed), d.books.operations.map { it.id }.toSet())
            assertEquals(-955_00L, d.balance("my-card"))
            assertEquals(860_00L, d.books.claim(Claim.BACK, d.books.me))
        }
    }

    @Test
    fun `a server connected after months loses nothing and doubles nothing`() {
        val phone = Desk("phone")
        repeat(30) { phone.buy("100") }
        val before = phone.ids().map { it.second }.toSet()
        phone.connect()
        assertEquals(server.url, phone.app.sync.server)
        assertEquals("alex", phone.app.sync.login)
        assertNotNull(phone.app.sync.last)
        assertEquals(before, phone.books.operations.map { it.id }.toSet())

        val computer = Desk("computer", start = false)
        computer.connect()
        assertFalse(computer.app.isNew)
        assertEquals(phone.ids(), computer.ids())
        assertEquals(phone.books.accounts, computer.books.accounts)
        assertEquals(phone.books.people, computer.books.people)
        assertEquals(phone.app.sharePercent, computer.app.sharePercent)
    }

    @Test
    fun `nothing a person types stops the sync`() {
        val d = Desk()
        d.connect()
        d.buy("450", party = " " + "Магазин ".repeat(100))
        d.app.addPerson("  " + "Имя ".repeat(50))
        Catalog.save(d.store, "long", "Категория ".repeat(20), income = false, icon = null)
        d.store.save(d.books.account("my-cash")!!.copy(name = "Счёт 💳".repeat(40)))
        assertNull(d.app.sync.problem)
        assertEquals(0, d.app.sync.waiting)
    }

    @Test
    fun `a new device may meet an empty server first`() {
        val d = Desk(start = false)
        d.connect()
        assertNull(d.app.sync.problem)
        assertTrue(d.app.isNew)
        d.app.start(Russian, "Alex", 40, "")
        d.buy("450")
        assertEquals(0, d.app.sync.waiting)
        val other = Desk("o", start = false)
        other.connect()
        assertEquals(d.ids(), other.ids())
    }

    @Test
    fun `a wrong password and a stopped server say so`() {
        val d = Desk()
        d.connect(password = "nope-nope")
        assertEquals(SyncProblem.WRONG_PASSWORD, d.app.sync.problem)
        assertNull(d.app.sync.server)
        server.stop()
        d.connect()
        assertEquals(SyncProblem.UNREACHABLE, d.app.sync.problem)
        assertFalse(d.app.sync.running)
    }

    @Test
    fun `disconnecting keeps the records and connecting again goes on`() {
        val d = Desk()
        d.buy("450")
        d.connect()
        d.app.disconnect()
        assertNull(d.app.sync.server)
        d.buy("95")
        d.connect()
        assertEquals(0, d.app.sync.waiting)
        val other = Desk("o", start = false)
        other.connect()
        assertEquals(d.ids(), other.ids())
    }

    @Test
    fun `records of one person do not go to another's account`() {
        val d = Desk()
        d.buy("95", Whose.MINE)
        d.connect()
        d.app.disconnect()
        d.connect("sam")
        assertEquals(SyncProblem.OTHER_ACCOUNT, d.app.sync.problem)
        assertNull(d.app.sync.server)
        val sam = Desk("s", start = false)
        sam.connect("sam")
        assertTrue(sam.books.operations.isEmpty())
    }

    @Test
    fun `a key ended on the server asks to sign in again`() {
        val d = Desk()
        d.connect()
        org.vetalguru.moneylog.client.ApiClient(server.url, d.prefs["token"]).logout()
        d.buy("450")
        assertEquals(SyncProblem.SIGN_IN_AGAIN, d.app.sync.problem)
        d.connect()
        assertNull(d.app.sync.problem)
        assertEquals(0, d.app.sync.waiting)
    }
}
