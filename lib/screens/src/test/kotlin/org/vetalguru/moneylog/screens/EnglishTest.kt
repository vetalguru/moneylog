package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.core.Currency

class EnglishTest {
    @Test
    fun `sums are written the English way`() {
        assertEquals("₴1,240.50", English.money(1_240_50))
        assertEquals("\u2212$95", English.money(-95_00, Currency.USD))
        assertEquals("1\u00A0240,50\u00A0₴", Russian.money(1_240_50))
        assertEquals("₴1,240.5 + 30", English.signed(English.number(Keypad.pretty("1240,5+30")), "₴"))
    }

    @Test
    fun `what is typed reads back`() {
        val cases = mapOf("12.5" to "12,5", "12,5" to "12,5", "1,240.50" to "1240,50", "1,234,567.8" to "1234567,8", "450" to "450", "" to "")
        assertEquals(cases, cases.mapValues { English.typed(it.key) })
        for (s in listOf("0,5", "1240,05", "-95", "12,")) assertEquals(s, English.typed(English.number(s)))
        assertEquals("1240.5", Ukrainian.typed("1240.5"))
    }

    @Test
    fun `days, months and counts`() {
        assertEquals("25 Dec 2026", English.nearDay("2026-12-25", DAY))
        assertEquals("January", English.month("2027-01", DAY))
        assertEquals("of ₴100 for January", English.ofLimits("₴100", English.monthInside("2027-01", DAY)))
        assertEquals("из 100 на январь", Russian.ofLimits("100", Russian.monthInside("2027-01", DAY)))
        assertEquals("Loaded 1 record", English.loaded(1))
        assertEquals("21 records to send", English.waiting(21))
    }

    @Test
    fun `no language lacks a word or borrows one`() {
        fun texts(c: Class<*>, w: Any) = c.methods.filter { it.parameterCount == 0 && it.returnType == String::class.java }
            .associate { it.name to it.invoke(w) as String }
        val all = Words.languages.associate { (code, _) ->
            code to texts(Words::class.java, Words.of(code)) + texts(CountWords::class.java, Words.of(code).count)
        }
        for ((code, t) in all) assertTrue(code, t.values.none { it.isBlank() })
        assertTrue(all.getValue("en").values.none { s -> s.any { it in '\u0400'..'\u04FF' } })
        assertTrue(all.getValue("ru").values.none { s -> s.any { it in "іїєґ" } })
        assertTrue(all.getValue("uk").values.none { s -> s.any { it in "ыэъё" } })
    }
}
