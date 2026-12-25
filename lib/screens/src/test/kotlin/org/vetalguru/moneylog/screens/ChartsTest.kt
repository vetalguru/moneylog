package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Today is 15 January 2027. */
class ChartsTest {
    private val desk = Desk("phone")
    private val app get() = desk.app
    private val mine get() = app.coming.charts(shared = false)

    private fun buy(sum: String, date: String, category: String = "groceries", whose: Whose = Whose.MINE) =
        app.record(desk.type(sum).copy(category = category, whose = whose, date = date))

    @Test
    fun `an empty book has one empty month`() {
        assertEquals(listOf("2027-01"), mine.months)
        assertEquals(listOf(MonthBar("2027-01", 0, 0)), mine.bars)
        assertTrue(mine.categories("2027-01").isEmpty())
        assertEquals(List(15) { 0L }, mine.pace("2027-01").byDay)
    }

    @Test
    fun `a year of months at most, from the first record`() {
        buy("100", "2026-11-05")
        assertEquals(listOf("2026-11", "2026-12", "2027-01"), mine.months)
        buy("100", "2024-11-05")
        assertEquals("2026-02", mine.months.first())
        assertEquals(12, mine.months.size)
    }

    @Test
    fun `day by day, against the limits`() {
        buy("100", "2027-01-02")
        buy("50", "2027-01-02")
        buy("30", "2027-01-15")
        buy("999", "2027-01-15", whose = Whose.SHARED)
        val p = mine.pace("2027-01")
        assertEquals(15, p.byDay.size)
        assertEquals(31, p.days)
        assertEquals(listOf(0L, 150_00L, 150_00L), p.byDay.take(3))
        assertEquals(180_00L, p.byDay.last())
        assertNull(p.plan)
        Budget.set(desk.store, false, "groceries", "2027-01", 500_00)
        assertEquals(500_00L, mine.pace("2027-01").plan)
        assertEquals("a month that is over is whole", 31, mine.pace("2026-12").byDay.size)
    }

    @Test
    fun `categories beside what is usual`() {
        buy("300", "2026-12-05")
        buy("80", "2026-12-06", "cafe")
        buy("450", "2027-01-05")
        assertEquals(listOf(CategoryBar("groceries", 450_00, 300_00), CategoryBar("cafe", 0, 80_00)), mine.categories("2027-01"))
    }

    @Test
    fun `all the money, dollars at the rate of their time`() {
        val income = { sum: String, to: String, rate: String, date: String ->
            app.record(desk.type(sum, app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", source = Source.From(to), rate = rate, date = date))
        }
        income("100", "envelope-usd", "40", "2026-11-05")
        income("1000", "common-card", "", "2026-12-05")
        income("1", "envelope-usd", "42", "2027-01-05")
        assertEquals(listOf(4000_00L, 5000_00L, 5242_00L), app.coming.charts(shared = true).wealth.map { it.sum })
    }
}
