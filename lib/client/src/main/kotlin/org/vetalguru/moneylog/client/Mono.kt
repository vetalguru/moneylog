package org.vetalguru.moneylog.client

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import org.vetalguru.moneylog.core.Currency

/** An account at monobank. */
data class MonoAccount(
    val id: String,
    /** Null for a currency the books do not hold. */
    val currency: Currency?,
    /** Such as `black` or `fop`. */
    val type: String,
    /** The last four digits of its first card, or empty. */
    val card: String,
    /** What the bank showed on it at [at], in seconds; null when it was not asked yet. */
    val balance: Long? = null,
    /** How much of it is lent by the bank. */
    val limit: Long = 0,
    val at: Long = 0,
)

/** Savings at monobank that cards fill: the bank tells their balance and no lines. */
data class MonoJar(
    val id: String,
    val title: String,
    /** Null for a currency the books do not hold. */
    val currency: Currency?,
    /** What was in it at [at], in seconds. */
    val balance: Long,
    val at: Long = 0,
)

/** What a token opens. */
data class MonoClient(val accounts: List<MonoAccount>, val jars: List<MonoJar>)

/** monobank refused the token. */
class MonoTokenException : IOException("monobank does not know this token")

/** monobank answers each request only once a minute. */
class MonoTooSoonException : IOException("monobank asks to wait a minute")

/**
 * monobank's API for one's own accounts (api.monobank.ua). It only reads:
 * a personal token cannot move money. Blocks: call it off the screen's thread.
 */
class Mono(private val token: String, private val baseUrl: String = "https://api.monobank.ua", private val timeoutMs: Int = 20_000) {
    fun client(): MonoClient {
        val info = decode(get("/personal/client-info"), ClientInfo.serializer())
        val accounts = info.accounts.map { a ->
            val card = a.maskedPan.firstOrNull()?.takeLast(CARD_DIGITS).orEmpty()
            MonoAccount(a.id, codes[a.currencyCode], a.type, card, a.balance, a.creditLimit)
        }
        return MonoClient(accounts, info.jars.orEmpty().map { MonoJar(it.id, it.title, codes[it.currencyCode], it.balance ?: 0) })
    }

    /**
     * What happened on an account from [from] to [to], in seconds, newest
     * first: no more than [MAX_SPAN] at once and at most [PAGE] lines, the
     * newest of them. A full page means that there may be older ones.
     */
    fun statement(account: String, from: Long, to: Long): List<MonoLine> =
        decode(get("/personal/statement/$account/$from/$to"), ListSerializer(MonoLine.serializer()))

    private fun <T> decode(text: String, ser: kotlinx.serialization.KSerializer<T>): T = try {
        wire.decodeFromString(ser, text)
    } catch (e: SerializationException) {
        throw IOException("monobank answered something else", e)
    }

    private fun get(path: String): String {
        val conn = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            // The token must not follow a redirect anywhere.
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("X-Token", token)
            val status = conn.responseCode
            if (status != HttpURLConnection.HTTP_OK) throw refusal(status, conn)
            return conn.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            conn.disconnect()
        }
    }

    private fun refusal(status: Int, conn: HttpURLConnection): IOException = when (status) {
        // The gate before the bank also says 403, with a page of its own, when it blocks an address for a day.
        HttpURLConnection.HTTP_FORBIDDEN, HttpURLConnection.HTTP_UNAUTHORIZED ->
            if (conn.errorStream?.use { it.readBytes().decodeToString() }.orEmpty().trim().startsWith("{")) {
                MonoTokenException()
            } else {
                IOException("monobank: the address is blocked for now")
            }

        TOO_MANY -> MonoTooSoonException()
        else -> IOException("monobank: HTTP $status")
    }

    companion object {
        /** 31 days and an hour, in seconds. */
        const val MAX_SPAN = 2_682_000L
        const val PAGE = 500
        private const val TOO_MANY = 429
        private const val CARD_DIGITS = 4
        private val codes = mapOf(980 to Currency.UAH, 840 to Currency.USD, 978 to Currency.EUR)
    }
}

@Serializable
private data class ClientInfo(val accounts: List<AccountInfo> = emptyList(), val jars: List<JarInfo>? = null)

@Serializable
private data class JarInfo(val id: String, val title: String = "", val currencyCode: Int, val balance: Long? = null)

@Serializable
private data class AccountInfo(
    val id: String,
    val currencyCode: Int,
    val type: String = "",
    val maskedPan: List<String> = emptyList(),
    val balance: Long? = null,
    val creditLimit: Long = 0,
)

/** One line of monobank's statement; the fields that are not used are left out. */
@Serializable
data class MonoLine(
    val id: String,
    /** In seconds. */
    val time: Long,
    val description: String = "",
    val mcc: Int = 0,
    val hold: Boolean = false,
    /** In the account's currency, below zero when paid. */
    val amount: Long,
    val comment: String? = null,
    /** What was on the account after it. */
    val balance: Long? = null,
)
