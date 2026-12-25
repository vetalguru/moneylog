package org.vetalguru.moneylog.screens

import com.sun.net.httpserver.HttpServer
import java.io.IOException
import java.math.BigDecimal
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Nbu
import org.vetalguru.moneylog.core.Currency

/** Today is 15 January 2027. */
class RatesTest {
    private var answer = """[{"r030":840,"txt":"Долар США","rate":41.8705,"cc":"USD","exchangedate":"15.01.2027"},
        {"r030":978,"txt":"Євро","rate":48.196,"cc":"EUR","exchangedate":"15.01.2027"},
        {"r030":36,"txt":"Австралійський долар","rate":27.1,"cc":"AUD","exchangedate":"15.01.2027"}]"""
    private var status = 200
    private var asked = 0
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/NBUStatService/v1/statdirectory/exchangenew") { x ->
            asked++
            val body = if (x.requestURI.query == "json") answer.toByteArray() else ByteArray(0)
            x.sendResponseHeaders(status, body.size.toLong())
            x.responseBody.use { it.write(body) }
        }
        start()
    }
    private val nbu get() = Nbu("http://127.0.0.1:${server.address.port}")
    private var time = 1_800_000_000L
    private val desk = Desk("phone", outside = Outside(nbu = { nbu }, clock = { time }))
    private val app get() = desk.app
    private fun usd(month: String? = null) = Rates(desk.books).of(Currency.USD, month)

    @After
    fun stop() = server.stop(0)

    @Test
    fun `asks only when wanted, and once a day`() {
        app.everyMinute()
        assertEquals(0, asked)
        app.rates.on = true
        assertEquals(1, asked)
        assertEquals(RateOn(BigDecimal("41.8705"), "2027-01-15"), usd())
        assertEquals("48,196", Accounts.lastRate(desk.books, Currency.EUR))
        assertNull(Rates(desk.books).of(Currency.BTC))
        time += 7200
        app.everyMinute()
        assertEquals(1, asked)
        app.rates.on = false
        assertFalse(app.rates.on)
    }

    @Test
    fun `with no answer it tries again in ten minutes`() {
        status = 503
        app.rates.on = true
        assertTrue(app.rates.failed)
        time += 60
        app.everyMinute()
        assertEquals(1, asked)
        status = 200
        time += 600
        app.everyMinute()
        assertFalse(app.rates.failed)
        assertEquals(2, asked)
        for (bad in listOf("<html>", "[{}]", """[{"cc":"USD","rate":"x","exchangedate":"15.01.2027"}]""", """[{"cc":"USD","rate":1,"exchangedate":"2027"}]""")) {
            answer = bad
            assertThrows(bad, IOException::class.java) { nbu.rates() }
        }
    }

    @Test
    fun `the newer one holds, and a month keeps its last`() {
        Rates.set(desk.store, Currency.USD, RateOn(BigDecimal("40"), "2026-11-10"))
        Rates.set(desk.store, Currency.USD, RateOn(BigDecimal("40.5"), "2026-11-20"))
        Rates.set(desk.store, Currency.USD, RateOn(BigDecimal("39"), "2026-11-15"))
        Rates.set(desk.store, Currency.USD, RateOn(BigDecimal("42"), "2027-01-10"))
        assertEquals("40.5", usd("2026-11")!!.rate.toPlainString())
        assertEquals("nothing new in December", "40.5", usd("2026-12")!!.rate.toPlainString())
        assertNull(usd("2026-10"))
        app.record(desk.type("10").copy(source = Source.From("envelope-usd"), category = "gifts", rate = "43"))
        assertEquals("a purchase today", 0, usd()!!.rate.compareTo(BigDecimal("43")))
        assertEquals("40.5", usd("2026-12")!!.rate.toPlainString())
    }

    @Test
    fun `everything in hryvnias`() {
        val accounts = desk.books.accounts.filter { it.book == desk.books.family }
        app.record(desk.type("100", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", source = Source.From("envelope-usd"), rate = "40"))
        app.record(desk.type("500", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", source = Source.From("common-card")))
        assertEquals(4500_00L to emptyList<Currency>(), Rates(desk.books).total(accounts))
        app.rates.on = true
        assertEquals("at the bank's rate now", 4687_05L, Rates(desk.books).total(accounts).first)
        val coin = accounts.first().copy(id = "coin", currency = Currency.BTC)
        desk.store.save(coin)
        assertEquals("an empty one needs no rate", emptyList<Currency>(), Rates(desk.books).total(accounts + coin).second)
    }
}
