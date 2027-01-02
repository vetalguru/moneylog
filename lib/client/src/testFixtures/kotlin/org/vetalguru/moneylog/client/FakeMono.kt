package org.vetalguru.moneylog.client

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import org.junit.rules.ExternalResource

/** monobank with made-up accounts and purchases, and its rules: 500 lines and 31 days at once. */
class FakeMono : ExternalResource() {
    private lateinit var http: HttpServer
    val url get() = "http://127.0.0.1:${http.address.port}"

    /** Lines by account, in any order. */
    val lines = HashMap<String, MutableList<MonoLine>>()
    val asked = ArrayList<String>()

    /** Other cards in hryvnias. */
    val cards = ArrayList<String>()

    private val jars = LinkedHashMap<String, String>()

    /** What was on an account before all of its lines, and how much of it the bank lends. */
    val opening = HashMap<String, Long>()
    val limits = HashMap<String, Long>()

    /** Whether the balance after a line has the limit in it, as that of the account has. */
    var limitInLines = true

    private fun sum(account: String) = (opening[account] ?: 0) + lines[account].orEmpty().sumOf { it.amount }
    private fun limit(account: String) = limits[account] ?: 0

    /** Answers this status to everything when set. */
    var status = OK

    /** What stands before the bank answers for it. */
    var page: String? = null

    override fun before() {
        http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/personal/") { answer(it) }
            start()
        }
    }

    override fun after() = http.stop(0)

    fun line(account: String, id: String, time: Long, amount: Long, description: String = "", mcc: Int = 0, hold: Boolean = false) {
        lines.getOrPut(account) { ArrayList() }.apply { removeIf { it.id == id } } += MonoLine(id, time, description, mcc, hold, amount)
    }

    private fun answer(x: HttpExchange) {
        val path = x.requestURI.path
        asked += path
        val text = when {
            page != null -> page!!

            status != OK -> """{"errorDescription":"no"}"""

            path == "/personal/client-info" ->
                """{"clientId":"x","name":"Made Up","accounts":[${accounts()}],"jars":[${jars.values.joinToString(",")}]}"""

            else -> statement(path.removePrefix("/personal/statement/").split('/'))
        }
        val body = text.toByteArray()
        val code = if (x.requestHeaders.getFirst("X-Token") == TOKEN) status else FORBIDDEN
        x.sendResponseHeaders(code, body.size.toLong())
        x.responseBody.use { it.write(body) }
    }

    private fun accounts(): String {
        val own = (listOf("uah" to "black") + cards.map { it to "white" }).map { (id, type) ->
            """{"id":"$id","sendId":"s","balance":${sum(id) + limit(id)},"creditLimit":${limit(id)},"type":"$type",""" +
                """"currencyCode":980,"cashbackType":"UAH","maskedPan":["444111******1234"],"iban":"UA1"}"""
        }
        return own.joinToString(",") + """,
            {"id":"usd","balance":${sum("usd")},"type":"black","currencyCode":840,"maskedPan":[]},
            {"id":"pln","balance":1,"type":"black","currencyCode":985}"""
    }

    /** A jar of savings; the bank tells its balance and no lines. */
    fun jar(id: String, title: String, balance: Long) {
        jars[id] = """{"id":"$id","sendId":"s","title":"$title","description":"","currencyCode":980,"balance":$balance,"goal":10000000}"""
    }

    private fun statement(parts: List<String>): String {
        val (from, to) = parts.drop(1).map { it.toLong() }
        check(to - from <= Mono.MAX_SPAN) { "too long a span" }
        var now = (opening[parts[0]] ?: 0) + if (limitInLines) limit(parts[0]) else 0
        // Lines of one second are in the order in which they were made.
        val after = lines[parts[0]].orEmpty().sortedBy { it.time }.associate { l -> l.id to (now + l.amount).also { now = it } }
        return lines[parts[0]].orEmpty().filter { it.time in from..to }.sortedByDescending { it.time }.take(Mono.PAGE)
            .joinToString(",", "[", "]") {
                """{"id":"${it.id}","time":${it.time},"description":"${it.description}","mcc":${it.mcc},"originalMcc":${it.mcc},""" +
                    """"hold":${it.hold},"amount":${it.amount},""" +
                    """"operationAmount":${it.amount},"currencyCode":980,"balance":${after[it.id]}}"""
            }
    }

    companion object {
        const val TOKEN = "made-up-token"
        private const val OK = 200
        private const val FORBIDDEN = 403
    }
}
