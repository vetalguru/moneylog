package org.vetalguru.moneylog.screens

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Every

class ForecastTest {
    private val desk = Desk("phone")
    private val app get() = desk.app
    private val mine get() = app.coming.forecast(shared = false)
    private val family get() = app.coming.forecast(shared = true)

    private fun have(sum: String) {
        val e = desk.type(sum, app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", sharePercent = 0)
        app.record(e)
    }

    private fun plan(sum: String, day: Long, whose: Whose = Whose.MINE, every: Every = Every.ONCE) = app.record(desk.type(sum).copy(category = "home", whose = whose, date = DAY.plusDays(day).toString(), every = every))

    @Test
    fun `with nothing planned it stays as it is`() {
        have("1000")
        assertEquals(DAY to 1000_00L, mine.lowest)
        assertEquals(0, mine.perDay)
        assertTrue(mine.lines.isEmpty())
    }

    @Test
    fun `finds the day when it is not enough`() {
        have("1000")
        plan("700", 5)
        plan("500", 10)
        assertEquals(DAY.plusDays(10) to -200_00L, mine.lowest)
        assertEquals(listOf(300_00L, -200_00L), mine.lines.map { it.left })
        assertEquals(listOf(-700_00L, -500_00L), mine.lines.map { it.change })
    }

    @Test
    fun `a salary brings its share to the family`() {
        have("100")
        val day = DAY.plusDays(3)
        app.record(desk.type("1000", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", date = day.toString()))
        assertEquals("40% goes on", 700_00L, mine.lines.single().left)
        // The day's own line stands in the book the money comes to.
        assertTrue(family.lines.isEmpty())
        plan("200", 5, Whose.SHARED)
        assertEquals(400_00L, family.lines.single().left)
    }

    @Test
    fun `usual spending goes on, the planned part of it once`() {
        val before = LocalDate.of(2026, 12, 10).toString()
        app.record(desk.type("6000", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", sharePercent = 0, date = before))
        app.record(desk.type("3000").copy(category = "home", whose = Whose.MINE, date = before))
        assertEquals("3000 in one month", 100_00L, mine.perDay)
        assertEquals(DAY.plusDays(60) to -3000_00L, mine.lowest)
        plan("1500", 3, every = Every.MONTH)
        assertEquals("two rents in 60 days are in it already", 50_00L, mine.perDay)
        assertEquals(DAY.plusDays(60) to -3000_00L, mine.lowest)
    }

    @Test
    fun `in the first month it goes by the days so far`() {
        app.record(desk.type("1000", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", sharePercent = 0, date = DAY.minusDays(3).toString()))
        app.record(desk.type("40").copy(category = "home", whose = Whose.MINE))
        assertEquals("too few days to tell", 0, mine.perDay)
        app.record(desk.type("60").copy(category = "home", whose = Whose.MINE, date = DAY.minusDays(9).toString()))
        assertEquals("100 in 10 days", 10_00L, mine.perDay)
    }

    @Test
    fun `an overdue payment counts today`() {
        have("1000")
        plan("300", 1)
        val p = desk.books.planned.single()
        desk.store.save(p.copy(body = p.body.copy(first = DAY.minusDays(4).toString())))
        assertEquals(DAY to 700_00L, mine.lowest)
    }

    @Test
    fun `what cannot be counted is said`() {
        val e = desk.type("100").copy(source = Source.From("envelope-usd"), category = "gifts", rate = "41,5", date = DAY.plusDays(1).toString())
        app.record(e)
        assertNull(family.lines.single().change)
        assertEquals(DAY to 0L, family.lowest)
    }
}
