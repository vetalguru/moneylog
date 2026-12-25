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
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Market
import org.vetalguru.moneylog.client.Nbu
import org.vetalguru.moneylog.core.Currency

/** Today is 15 January 2027. */
class RatesTest {
    private var answer = """[{"r030":840,"txt":"Долар США","rate":41.8705,"cc":"USD","exchangedate":"15.01.2027"},
        {"r030":978,"txt":"Євро","rate":48.196,"cc":"EUR","exchangedate":"15.01.2027"},
        {"r030":36,"txt":"Австралійський долар","rate":27.1,"cc":"AUD","exchangedate":"15.01.2027"}]"""
    private var status = 200
    private var asked = 0
    private val coins = ArrayList<String>()
    private var blocked = false
    private var prices = mapOf("BTCUSDT" to "87654.32000000", "ETHUSDT" to "2900.10000000")
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/NBUStatService/v1/statdirectory/exchangenew") { x ->
            asked++
            val body = if (x.requestURI.query == "json") answer.toByteArray() else ByteArray(0)
            x.sendResponseHeaders(status, body.size.toLong())
            x.responseBody.use { it.write(body) }
        }
        // As the exchange answers, by its documentation: a price is a string, and an unknown pair is a 400.
        createContext("/api/v3/ticker/price") { x ->
            coins += x.requestURI.query
            val price = prices[x.requestURI.query.removePrefix("symbol=")]
            val body = (if (price == null) """{"code":-1121,"msg":"Invalid symbol."}""" else """{"symbol":"x","price":"$price"}""").toByteArray()
            x.sendResponseHeaders(
                if (blocked) {
                    451
                } else if (price == null) {
                    400
                } else {
                    200
                },
                body.size.toLong(),
            )
            x.responseBody.use { it.write(body) }
        }
        start()
    }
    private val market get() = Market("http://127.0.0.1:${server.address.port}")
    private val nbu get() = Nbu("http://127.0.0.1:${server.address.port}")
    private var time = 1_800_000_000L
    private val desk = Desk("phone", outside = Outside(nbu = { nbu }, market = { market }, clock = { time }))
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
        assertEquals(listOf(RateProblem(RateSource.BANK, 503)), app.rates.problems)
        assertNull(app.rates.last)
        time += 60
        app.everyMinute()
        assertEquals(1, asked)
        status = 200
        time += 600
        app.everyMinute()
        assertEquals(emptyList<RateProblem>(), app.rates.problems)
        assertEquals(time, app.rates.last)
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

    private fun hold(c: Currency) = desk.store.save(Account("a-${c.name}".lowercase(), desk.books.mine!!, c.name, AccountType.CRYPTO, c))

    @Test
    fun `coins take the market's price, every hour, and only the ones that are held`() {
        app.rates.on = true
        assertEquals("nobody holds a coin", emptyList<String>(), coins)
        hold(Currency.BTC)
        hold(Currency.USDT)
        app.everyMinute()
        assertEquals("wait a little", 0, coins.size)
        time += 600
        app.everyMinute()
        assertEquals("the code of the coin and nothing else", listOf("symbol=BTCUSDT"), coins)
        val rates = Rates(desk.books)
        // 87654.32 × 41.8705
        assertEquals(RateOn(BigDecimal("3670130.2056"), "2027-01-15"), rates.of(Currency.BTC))
        assertEquals("a dollar coin is a dollar", BigDecimal("41.8705"), rates.of(Currency.USDT)!!.rate)
        app.everyMinute()
        time += 1800
        app.everyMinute()
        assertEquals(1, coins.size)
        prices = mapOf("BTCUSDT" to "90000.00000000")
        time += 1800
        app.everyMinute()
        assertEquals(2, coins.size)
        assertEquals("the bank is not asked again", 1, asked)
        assertEquals("3768345", Rates(desk.books).of(Currency.BTC)!!.rate.toPlainString())
        assertEquals(time, app.rates.last)
    }

    @Test
    fun `a coin of a new account is asked for at once`() {
        app.rates.want(Currency.ETH)
        assertEquals("the person did not turn it on", 0, coins.size)
        app.rates.on = true
        app.rates.want(Currency.ETH)
        assertEquals("2900,1 × 41,8705", "121428,6371", Accounts.lastRate(desk.books, Currency.ETH))
        app.rates.want(Currency.ETH)
        app.rates.want(Currency.USD)
        assertEquals(1, coins.size)
    }

    @Test
    fun `says why there is no price and keeps the last one`() {
        hold(Currency.BTC)
        hold(Currency.TON)
        app.rates.on = true
        assertEquals("typed by hand", listOf(Currency.TON), app.rates.notTraded)
        assertEquals(emptyList<RateProblem>(), app.rates.problems)
        val before = Rates(desk.books).of(Currency.BTC)
        blocked = true
        app.rates.refresh()
        assertEquals(listOf(RateProblem(RateSource.MARKET, 451)), app.rates.problems)
        server.stop(0)
        app.rates.refresh()
        assertEquals(RateSource.entries.map { RateProblem(it, null) }, app.rates.problems)
        assertEquals(before, Rates(desk.books).of(Currency.BTC))
    }

    @Test
    fun `a new price changes what is owned and is no income`() {
        hold(Currency.BTC)
        app.rates.on = true
        val coin = desk.books.account("a-btc")!!
        val known = org.vetalguru.moneylog.core.Rate(Currency.BTC, Rates(desk.books).of(Currency.BTC)!!.rate)
        val facts = org.vetalguru.moneylog.core.Facts("open", "2027-01-15")
        desk.store.save(Accounts.count(desk.books, desk.store.rules(), facts, coin, 1_234_567, known)!!)
        assertEquals("0,01234567 of it", 45_310_22L, Rates(desk.books).total(listOf(coin)).first)
        prices = mapOf("BTCUSDT" to "175308.64000000")
        val before = desk.books.operations
        app.rates.refresh()
        assertEquals(90_620_43L, Rates(desk.books).total(listOf(coin)).first)
        assertEquals(before, desk.books.operations)
        assertEquals(1_234_567L, desk.books.balance(coin))
    }
}
