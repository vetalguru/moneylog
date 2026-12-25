package org.vetalguru.moneylog.screens

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Every

/** Today is 15 January 2027. */
class YearPlanTest {
    private val desk = Desk("phone")
    private val app get() = desk.app
    private fun year(shared: Boolean = false, y: Int = 2027) = app.coming.year(shared, y)
    private fun YearPlan.sums(category: String) = rows.single { it.category.id == category }.cells.map { it.sum / 100 }

    private fun december() {
        val day = LocalDate.of(2026, 12, 10).toString()
        app.record(desk.type("10000", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", sharePercent = 0, date = day))
        app.record(desk.type("3000").copy(category = "home", whose = Whose.MINE, date = day))
    }

    @Test
    fun `what is over is a fact, what is ahead is a guess or a limit`() {
        december()
        val before = year(y = 2026)
        assertEquals(listOf<Long>(0, 3000), before.sums("home").takeLast(2))
        assertEquals(CellKind.FACT, before.rows.first().cells.last().kind)
        assertEquals(7000_00L, before.totals.last().left)
        assertEquals("with no limit: as usual", List(12) { 3000L }, year().sums("home"))
        Budget.set(desk.store, false, "home", "2027-03", 2000_00)
        assertEquals(listOf<Long>(3000, 3000, 2000, 2000), year().sums("home").take(4))
        assertEquals(CellKind.LIMIT, year().rows.single { it.category.id == "home" }.cells[2].kind)
    }

    @Test
    fun `one month alone, the next goes on as before`() {
        Budget.set(desk.store, false, "travel", "2027-01", 500_00)
        Budget.setOnly(desk.store, false, "travel", "2027-07", 9000_00)
        assertEquals(listOf<Long>(500, 9000, 500), year().sums("travel").subList(5, 8))
        Budget.setOnly(desk.store, false, "travel", "2027-07", null)
        assertEquals(listOf<Long>(500, 0, 500), year().sums("travel").subList(5, 8))
        Budget.setOnly(desk.store, false, "gifts", "2027-12", 3000_00)
        assertEquals("nothing before, nothing after", listOf<Long>(0, 3000), year().sums("gifts").takeLast(2))
        assertEquals(0L, year(y = 2028).sums("gifts").first())
    }

    @Test
    fun `an expensive month is seen ahead, with what to put aside`() {
        december()
        assertNull(year().setAside)
        Budget.setOnly(desk.store, false, "travel", "2027-07", 16_000_00)
        val y = year()
        assertEquals(listOf("2027-07"), y.totals.filter { it.over }.map { it.month })
        assertEquals("9000 short, six months before it", SetAside("2027-07", 1500_00), y.setAside)
    }

    @Test
    fun `planned payments are in it`() {
        december()
        app.record(desk.type("5000").copy(category = "car", whose = Whose.MINE, date = "2027-04-10", every = Every.QUARTER))
        app.record(desk.type("20000", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", date = "2027-02-05"))
        val y = year()
        assertEquals(listOf<Long>(0, 0, 0, 5000, 0, 0, 5000, 0, 0, 5000, 0, 0), y.sums("car"))
        assertEquals("less 40%", 12_000_00L, y.totals[1].income)
        assertEquals(10_000_00L, y.totals[2].income)
    }

    @Test
    fun `in the first month, what has come and gone already`() {
        app.record(desk.type("1000", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", sharePercent = 0))
        app.record(desk.type("300").copy(category = "home", whose = Whose.MINE))
        Budget.set(desk.store, false, "home", "2027-01", 200_00)
        val y = year()
        assertEquals("2027-01", y.first)
        assertEquals(YearMonthPlan("2027-01", 1000_00, 300_00, false), y.totals.first())
        assertEquals("the same is expected ahead", 1000_00L, y.totals[1].income)
        assertEquals(200_00L, y.rows.first().cells[0].limit)
    }

    @Test
    fun `the family has a year of its own`() {
        app.record(desk.type("700").copy(category = "groceries", whose = Whose.SHARED, date = "2027-05-01", every = Every.MONTH))
        assertEquals(0, year().rows.sumOf { it.total })
        assertEquals(700_00L, year(shared = true).totals[4].spending)
        assertTrue(year(shared = true).totals[4].over)
    }
}
