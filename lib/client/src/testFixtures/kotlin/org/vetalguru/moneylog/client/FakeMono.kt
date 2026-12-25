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
                """{"clientId":"x","name":"Made Up","accounts":[
                {"id":"uah","sendId":"s","balance":1,"creditLimit":0,"type":"black","currencyCode":980,"cashbackType":"UAH","maskedPan":["444111******1234"],"iban":"UA1"},
                {"id":"usd","balance":1,"type":"black","currencyCode":840,"maskedPan":[]},
                {"id":"pln","balance":1,"type":"black","currencyCode":985}],"jars":[]}"""

            else -> statement(path.removePrefix("/personal/statement/").split('/'))
        }
        val body = text.toByteArray()
        val code = if (x.requestHeaders.getFirst("X-Token") == TOKEN) status else FORBIDDEN
        x.sendResponseHeaders(code, body.size.toLong())
        x.responseBody.use { it.write(body) }
    }

    private fun statement(parts: List<String>): String {
        val (from, to) = parts.drop(1).map { it.toLong() }
        check(to - from <= Mono.MAX_SPAN) { "too long a span" }
        return lines[parts[0]].orEmpty().filter { it.time in from..to }.sortedByDescending { it.time }.take(Mono.PAGE)
            .joinToString(",", "[", "]") {
                """{"id":"${it.id}","time":${it.time},"description":"${it.description}","mcc":${it.mcc},"originalMcc":${it.mcc},""" +
                    """"hold":${it.hold},"amount":${it.amount},"operationAmount":${it.amount},"currencyCode":980,"balance":0}"""
            }
    }

    companion object {
        const val TOKEN = "made-up-token"
        private const val OK = 200
        private const val FORBIDDEN = 403
    }
}
