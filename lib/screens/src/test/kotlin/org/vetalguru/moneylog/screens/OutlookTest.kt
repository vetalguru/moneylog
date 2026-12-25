package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Every

/** Today is 15 January 2027. Of an income 40% goes to the family. */
class OutlookTest {
    private val desk = Desk("phone")
    private val app get() = desk.app
    private fun mine(less: Map<String, Long> = emptyMap()) = app.coming.outlook(shared = false, less)

    private fun spend(sum: String, date: String, category: String = "groceries") =
        checkNotNull(app.record(desk.type(sum).copy(category = category, whose = Whose.MINE, source = Source.From("my-card"), date = date)))

    private fun earn(sum: String, date: String) =
        checkNotNull(app.record(desk.type(sum, app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", source = Source.From("my-card"), date = date)))

    /** Four whole months: 10 000 comes (6 000 stays), 4 000 goes; in one of them a sofa too. */
    private fun months() {
        for (m in listOf("2026-09", "2026-10", "2026-11", "2026-12")) {
            earn("10000", "$m-02")
            spend("3000", "$m-03")
            spend("1000", "$m-20", "cafe")
        }
        spend("9000", "2026-11-25", "home")
    }

    @Test
    fun `nothing to go by, and it says so`() {
        assertEquals(Trust.NONE, mine().trust)
        assertEquals(0L, mine().after(12).sum)
        spend("100", "2027-01-10")
        assertEquals(Trust.NONE, mine().trust)
    }

    @Test
    fun `in the first weeks by the pace of the days`() {
        spend("280", "2027-01-02")
        assertEquals(Trust.ROUGH, mine().trust)
        assertEquals("280 in 14 days", 600_00L, mine().spending)
        val year = mine().after(12)
        assertEquals(-280_00L - 12 * 600_00L, year.sum)
        assertTrue("wide", year.high - year.low > 1000_00)
    }

    @Test
    fun `one large purchase does not bend the line`() {
        months()
        val o = mine()
        assertEquals(Trust.GOOD, o.trust)
        assertEquals(6000_00L to 4000_00L, o.income to o.spending)
        // 40 000 came and 25 000 went; what is promised to the family is still on the card.
        assertEquals(15_000_00L, o.now)
        assertEquals("16 000 is promised to the family", -16_000_00L, o.settling)
        assertEquals(1_000_00L, o.after(1).sum)
        assertEquals(11_000_00L, o.after(6).sum)
        assertEquals(23_000_00L, o.after(12).sum)
        assertEquals("the ordinary months are all alike", o.after(12).sum, o.after(12).low)
        assertNull(o.runsOut)
    }

    @Test
    fun `a payment that is planned and was paid before counts once`() {
        months()
        val rent = desk.type("3500").copy(category = "groceries", whose = Whose.MINE, source = Source.From("my-card"), date = "2027-01-20", every = Every.MONTH)
        app.record(rent)
        assertEquals("the larger of 3 000 and 3 500", 500_00L, mine().after(1).sum)
        val yearly = desk.type("2400").copy(category = "travel", whose = Whose.MINE, source = Source.From("my-card"), date = "2027-07-01", every = Every.YEAR)
        app.record(yearly)
        assertEquals(-1_000_00L + 12 * 1500_00L - 2400_00L, mine().after(12).sum)
        assertEquals(listOf("groceries" to 3500_00L, "cafe" to 1000_00L, "travel" to 200_00L), mine().movers.map { it.category to it.perMonth })
        assertEquals(3500_00L, mine().movers.first().planned)
    }

    @Test
    fun `less for one thing, and what it makes in a year`() {
        months()
        val less = mine(mapOf("cafe" to 400_00L))
        assertEquals(6 * 400_00L, less.after(6).sum - mine().after(6).sum)
        assertEquals(12 * 400_00L, less.after(12).sum - mine().after(12).sum)
        assertEquals("no more than it takes", 12 * 1000_00L, mine(mapOf("cafe" to 5000_00L)).after(12).sum - mine().after(12).sum)
    }

    @Test
    fun `keeping to the limits is a line of its own`() {
        months()
        assertNull(mine().byLimits)
        Budget.set(desk.store, false, "groceries", "2027-01", 2500_00)
        Budget.set(desk.store, false, "cafe", "2027-01", 5000_00)
        assertEquals("a limit above the habit changes nothing", 12 * 500_00L, mine().byLimits!!.last().sum - mine().after(12).sum)
    }

    @Test
    fun `it tells when nothing will be left`() {
        for (m in listOf("2026-10", "2026-11", "2026-12")) spend("1000", "$m-03")
        desk.app.record(desk.type("5000", app.newEntry().inMode(Mode.TRANSFER)).copy(source = Source.From("my-cash"), target = "my-card", date = "2027-01-02"))
        assertEquals("all of it is owed", -3000_00L, mine().now)
        assertEquals(mine().line[1], mine().runsOut)
    }

    @Test
    fun `the family's book counts what everyone puts into it`() {
        months()
        val family = app.coming.outlook(shared = true)
        assertEquals("nothing was given yet", 0L, family.now)
        assertEquals(Trust.GOOD, family.trust)
    }

    @Test
    fun `the middle month`() {
        assertEquals(2L, Outlook.middle(listOf(1, 900, 2)))
        assertEquals(3L, Outlook.middle(listOf(1, 2, 4, 900)))
    }
}
