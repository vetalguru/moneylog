package org.vetalguru.moneylog.client

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

@Serializable
data class VersionInfo(val version: String, val commit: String, val api: String)

@Serializable
data class User(
    val id: Long,
    val login: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("household_id") val householdId: Long,
)

@Serializable
internal data class LoginRequest(val login: String, val password: String, @SerialName("device_name") val deviceName: String)

@Serializable
data class LoginResponse(val token: String, val user: User)

@Serializable
internal data class BooksResponse(val books: List<Book>)

@Serializable
internal data class SyncRequest(val since: Long, val books: List<Book>, @EncodeDefault val records: List<Record> = emptyList())

@Serializable
data class SyncResponse(
    val cursor: Long,
    val more: Boolean,
    val books: List<Book>,
    val records: List<Record>,
    val dropped: List<WireKey> = emptyList(),
)

@Serializable
data class ApiErrorBody(val error: String, val field: String? = null, val message: String? = null)

/** The server answered with an error status. */
class ApiException(val status: Int, val body: ApiErrorBody?) :
    IOException(listOfNotNull("HTTP $status", body?.error, body?.field, body?.message).joinToString(" "))

/** The address answers, but not as a moneylog server. */
class NotMoneylogException(cause: Throwable) : IOException("not a moneylog server", cause)

/** The moneylog server's API (api/openapi.yaml). Blocks: call it off the screen's thread. */
class ApiClient(private val baseUrl: String, private val token: String? = null, private val timeoutMs: Int = 15_000) {
    fun version(): VersionInfo = call("GET", "/api/version", null, VersionInfo.serializer())

    fun login(login: String, password: String, deviceName: String): LoginResponse {
        val body = wire.encodeToString(LoginRequest.serializer(), LoginRequest(login, password, deviceName))
        return call("POST", "/api/v1/auth/login", body, LoginResponse.serializer())
    }

    /** Ends this device's token on the server. */
    fun logout() {
        exchange("POST", "/api/v1/auth/logout", null)
    }

    fun books(): List<Book> = call("GET", "/api/v1/books", null, BooksResponse.serializer()).books

    fun sync(since: Long, books: List<Book>, records: List<Record>): SyncResponse = call(
        "POST",
        "/api/v1/sync",
        wire.encodeToString(SyncRequest.serializer(), SyncRequest(since, books, records)),
        SyncResponse.serializer(),
    )

    private fun <T> call(method: String, path: String, body: String?, ser: KSerializer<T>): T = try {
        wire.decodeFromString(ser, exchange(method, path, body))
    } catch (e: SerializationException) {
        // Something else answers at this address.
        throw NotMoneylogException(e)
    }

    /** One request: the body of a 2xx answer, or [ApiException] with the server's error. */
    private fun exchange(method: String, path: String, body: String?): String {
        val conn = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept", "application/json")
            token?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = conn.responseCode
            if (status !in HttpURLConnection.HTTP_OK until HttpURLConnection.HTTP_MULT_CHOICE) {
                val text = conn.errorStream?.use { it.readBytes().decodeToString() }.orEmpty()
                throw ApiException(status, runCatching { wire.decodeFromString(ApiErrorBody.serializer(), text) }.getOrNull())
            }
            return conn.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            conn.disconnect()
        }
    }
}
