package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class KeypadTest {
    private fun type(vararg keys: String) = keys.fold("") { t, k -> Keypad.press(t, k, 2) }

    @Test
    fun `numbers grow the way a calculator does`() {
        assertEquals("450", type("4", "5", "0"))
        assertEquals("0", type("0", "0"))
        assertEquals("5", type("0", "5"))
        assertEquals("0", type("00"))
        assertEquals("100", type("1", "00"))
        assertEquals("0,5", type(",", "5"))
        assertEquals("12,34", type("1", "2", ",", "3", "4", "5"))
        assertEquals("12,3", type("1", "2", ",", "3", ","))
        assertEquals("", type("1", "C"))
        assertEquals("1", type("1", "2", "<"))
        assertEquals("", type("<"))
    }

    @Test
    fun `a receipt can be added up`() {
        assertEquals("120+35,5", type("1", "2", "0", "+", "3", "5", ",", "5"))
        assertEquals("155,5", type("1", "2", "0", "+", "3", "5", ",", "5", "="))
        assertEquals("120+", type("1", "2", "0", "+", "+"))
        assertEquals("120+", type("1", "2", "0", "+", "="))
        assertEquals("7", type("7", "="))
        assertEquals("", type("+"))
    }

    @Test
    fun `the length is bounded`() {
        assertEquals(12, type(*Array(30) { "9" }).length)
    }

    @Test
    fun `thousands stand apart`() {
        assertEquals("1\u00A0240,5 + 30", Keypad.pretty("1240,5+30"))
        assertEquals("120 +", Keypad.pretty("120+"))
        assertEquals("", Keypad.pretty(""))
    }
}
