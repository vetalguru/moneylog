package org.vetalguru.moneylog.client

import java.io.IOException
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonPrimitive
import org.vetalguru.moneylog.core.Currency

/** Hryvnias for one unit of [currency], as the National Bank set it for [date]. */
data class NbuRate(val currency: Currency, val rate: BigDecimal, val date: LocalDate)

/**
 * The official rates of the National Bank of Ukraine, open to everyone: no
 * key, and nothing about the person is sent. Blocks: call it off the
 * screen's thread.
 */
class Nbu(private val baseUrl: String = "https://bank.gov.ua", private val timeoutMs: Int = 20_000) {
    fun rates(): List<NbuRate> {
        val conn = URL("$baseUrl/NBUStatService/v1/statdirectory/exchangenew?json").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("bank.gov.ua: HTTP ${conn.responseCode}")
            return read(conn.inputStream.use { it.readBytes().decodeToString() })
        } finally {
            conn.disconnect()
        }
    }

    private fun read(text: String): List<NbuRate> = try {
        wire.decodeFromString(ListSerializer(Row.serializer()), text).mapNotNull { r ->
            val c = Currency.entries.find { it.name == r.cc && it != Currency.BASE } ?: return@mapNotNull null
            // From the text of the number, not through a binary fraction.
            NbuRate(c, BigDecimal(r.rate.content), LocalDate.parse(r.exchangedate, day)).takeIf { it.rate.signum() > 0 }
        }
    } catch (e: SerializationException) {
        throw IOException("bank.gov.ua answered something else", e)
    } catch (e: NumberFormatException) {
        throw IOException("bank.gov.ua answered something else", e)
    } catch (e: DateTimeParseException) {
        throw IOException("bank.gov.ua answered something else", e)
    }

    @Serializable
    private data class Row(val cc: String, val rate: JsonPrimitive, val exchangedate: String)

    private companion object {
        val day: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    }
}
