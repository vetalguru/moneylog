package org.vetalguru.moneylog.client

import java.math.BigDecimal
import java.net.HttpURLConnection
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import org.vetalguru.moneylog.core.Currency

/**
 * The last market prices of Binance from its address for open data: no key,
 * no account, no trade. A request carries the code of a coin and nothing
 * else. Blocks: call it off the screen's thread.
 */
class Market(private val baseUrl: String = "https://data-api.binance.vision", private val timeoutMs: Int = 20_000) {
    /**
     * Dollars for one [coin], or null when it is not traded there. A price
     * stands in USDT, which is taken for a dollar.
     */
    fun price(coin: Currency): BigDecimal? {
        require(coin.isCoin) { "only a coin has a market price" }
        if (coin == Currency.USDT) return BigDecimal.ONE
        return try {
            read(get("$baseUrl/api/v3/ticker/price?symbol=${coin.name}USDT", timeoutMs))
        } catch (e: RefusedException) {
            // It does not know such a pair.
            if (e.status == HttpURLConnection.HTTP_BAD_REQUEST) null else throw e
        }
    }

    private fun read(text: String): BigDecimal? = try {
        BigDecimal(wire.decodeFromString(Price.serializer(), text).price).takeIf { it.signum() > 0 }
    } catch (e: SerializationException) {
        throw RefusedException(HttpURLConnection.HTTP_OK, e)
    } catch (e: NumberFormatException) {
        throw RefusedException(HttpURLConnection.HTTP_OK, e)
    }

    @Serializable
    private data class Price(val price: String)
}
