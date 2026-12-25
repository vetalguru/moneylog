package org.vetalguru.moneylog.core

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MoneyTest {
    @Test
    fun `reads sums the way people type them`() {
        val cases = mapOf(
            "450" to 450_00L,
            "450,5" to 450_50L,
            "1 240,50" to 1_240_50L,
            "1\u00A0240.5" to 1_240_50L,
            ".5" to 50L,
            "12." to 12_00L,
            "120+35,5" to 155_50L,
            "120+35,5*2" to 191_00L,
            "3×40" to 120_00L,
            "500-120" to 380_00L,
            "0,005" to 1L,
            "10000000000000" to Amounts.MAX,
        )
        assertEquals(cases, cases.keys.associateWith { Amounts.parse(it) })
    }

    @Test
    fun `refuses what is not a sum above zero`() {
        val bad = listOf(
            "", " ", "0", "0,00", "-5", "5-10", "abc", "1,2,3", "1..2", "+", "5+", "5**2", "1e3", "٣", "0.001", "10000000000000,01", "9".repeat(65),
        )
        assertEquals(bad.associateWith { null }, bad.associateWith { Amounts.parse(it) })
    }

    @Test
    fun `reads bitcoin to the satoshi`() {
        assertEquals(1_234_567L, Amounts.parse("0,01234567", Currency.BTC))
        assertEquals(1L, Amounts.parse("0,00000001", Currency.BTC))
    }

    @Test
    fun `writes sums without needless zeros`() {
        val s = "\u00A0"
        assertEquals("450$s₴", Amounts.format(450_00))
        assertEquals("1${s}240,50$s₴", Amounts.format(1_240_50))
        assertEquals("−95$s₴", Amounts.format(-95_00))
        assertEquals("0,05$s₴", Amounts.format(5))
        assertEquals("0$s₴", Amounts.format(0))
        assertEquals("1${s}234${s}567,01$s$", Amounts.format(1_234_567_01, Currency.USD))
        assertEquals("0,0123$s₿", Amounts.format(1_230_000, Currency.BTC))
        assertEquals("2$s₿", Amounts.format(200_000_000, Currency.BTC))
        assertEquals("1${s}234,5${s}ETH", Amounts.format(123_450_000_000, Currency.ETH))
        assertEquals(listOf("UAH", "USD", "EUR"), Currency.entries.filterNot { it.isCoin }.map { it.name })
    }

    @Test
    fun `what is written reads back the same`() {
        for (m in listOf(1L, 5L, 50L, 99_99L, 100_00L, 1_000_00L, 123_456_78L, Amounts.MAX)) {
            assertEquals(m, Amounts.parse(Amounts.plain(m)))
        }
        for (m in listOf(1L, 100L, 123_456_789L)) assertEquals(m, Amounts.parse(Amounts.plain(m, Currency.BTC), Currency.BTC))
    }

    @Test
    fun `a rate turns foreign money into kopecks`() {
        assertEquals(4_405_00L, Rate(Currency.USD, BigDecimal("44.05")).valueOf(100_00))
        assertEquals(-4_405_00L, Rate(Currency.USD, BigDecimal("44.05")).valueOf(-100_00))
        assertEquals(1L, Rate(Currency.USD, BigDecimal("0.5")).valueOf(1))
        assertEquals(40_000_00L, Rate(Currency.BTC, BigDecimal("4000000")).valueOf(1_000_000))
        assertThrows(IllegalArgumentException::class.java) { Rate(Currency.USD, BigDecimal.ZERO) }
        assertThrows(IllegalArgumentException::class.java) { Rate(Currency.UAH, BigDecimal("2")) }
    }

    @Test
    fun `knows its currencies`() {
        assertEquals(Currency.EUR, Currency.of("EUR"))
        assertEquals(null, Currency.of("eur"))
    }
}
