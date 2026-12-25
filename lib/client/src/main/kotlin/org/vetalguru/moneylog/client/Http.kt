package org.vetalguru.moneylog.client

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A source of rates answered, but not with a rate: [status] of HTTP, or 200 with something that cannot be read. */
class RefusedException(val status: Int, cause: Exception? = null) : IOException("HTTP $status", cause)

/** The text at an open address. */
internal fun get(url: String, timeoutMs: Int): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        val status = conn.responseCode
        if (status != HttpURLConnection.HTTP_OK) throw RefusedException(status)
        return conn.inputStream.use { it.readBytes().decodeToString() }
    } finally {
        conn.disconnect()
    }
}
