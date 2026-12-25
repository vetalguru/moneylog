package org.vetalguru.moneylog.client

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** What goes over the wire, against a stand-in. With the real server: [RealServerTest]. */
class ApiClientTest {
    private var status = 200
    private var answer = ""
    private lateinit var asked: String
    private var auth: String? = null
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
        createContext("/") { it.reply() }
        start()
    }
    private val url = "http://127.0.0.1:${server.address.port}"

    private fun HttpExchange.reply() {
        asked = "$requestMethod $requestURI ${requestBody.readBytes().decodeToString()}".trim()
        auth = requestHeaders.getFirst("Authorization")
        val b = answer.toByteArray()
        sendResponseHeaders(status, if (b.isEmpty()) -1 else b.size.toLong())
        responseBody.use { if (b.isNotEmpty()) it.write(b) }
    }

    @After
    fun stop() = server.stop(0)

    @Test
    fun `signs in and out`() {
        answer = """{"token":"T","user":{"id":1,"login":"alex","display_name":"Alex","household_id":1},"later":true}"""
        val r = ApiClient(url).login("alex", "secret-1", "Laptop")
        assertEquals("""POST /api/v1/auth/login {"login":"alex","password":"secret-1","device_name":"Laptop"}""", asked)
        assertEquals(LoginResponse("T", User(1, "alex", "Alex", 1)), r)
        assertEquals(null, auth)

        status = 204
        answer = ""
        ApiClient(url, "T").logout()
        assertEquals("POST /api/v1/auth/logout", asked)
        assertEquals("Bearer T", auth)
    }

    @Test
    fun `asks for the version`() {
        answer = """{"version":"0.1.0","commit":"abc","api":"v1"}"""
        assertEquals(VersionInfo("0.1.0", "abc", "v1"), ApiClient(url).version())
    }

    @Test
    fun `an empty sync still says that it has no records`() {
        answer = """{"cursor":5,"more":false,"books":[],"records":[],"dropped":[]}"""
        assertEquals(SyncResponse(5, false, emptyList(), emptyList()), ApiClient(url, "T").sync(5, emptyList(), emptyList()))
        assertEquals("""POST /api/v1/sync {"since":5,"books":[],"records":[]}""", asked)
    }

    @Test
    fun `a refusal carries the server's words`() {
        status = 422
        answer = """{"error":"invalid_field","field":"since","message":"is required"}"""
        val e = assertThrows(ApiException::class.java) { ApiClient(url, "T").books() }
        assertEquals("HTTP 422 invalid_field since is required", e.message)

        status = 502
        answer = "<html>"
        assertEquals("HTTP 502", assertThrows(ApiException::class.java) { ApiClient(url, "T").books() }.message)
    }
}
