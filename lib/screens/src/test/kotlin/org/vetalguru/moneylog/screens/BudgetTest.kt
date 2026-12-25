package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Today is January 15, 2027: 15 of 31 days have passed. */
class BudgetTest {
    private val desk = Desk()
    private fun budget(shared: Boolean = false, month: String = "2027-01") = Budget(desk.books, shared, month, DAY)
    private fun limit(category: String, sum: Long?, month: String = "2027-01", shared: Boolean = false) = Budget.set(desk.store, shared, category, month, sum)

    private fun buy(sum: String, date: String, category: String = "cafe", whose: Whose = Whose.MINE) = desk.put(desk.type(sum).copy(category = category, whose = whose, date = date))

    @Test
    fun `what is left and how fast it goes`() {
        limit("cafe", 2_000_00)
        limit("hobby", 3_000_00)
        limit("car", 4_000_00)
        buy("900", "2027-01-03")
        buy("3250", "2027-01-04", "hobby")
        buy("2500", "2027-01-05", "car")
        buy("95", "2027-01-05", "home")
        buy("777", "2026-12-31")
        val b = budget()
        assertEquals(listOf("hobby" to Pace.OVER, "car" to Pace.FAST, "cafe" to Pace.FINE), b.lines.map { it.category to it.pace })
        assertEquals(listOf(-250_00L, 1_500_00L, 1_100_00L), b.lines.map { it.left })
        assertEquals(9_000_00L, b.limits)
        assertEquals(2_350_00L, b.left)
        assertEquals("17 days with today", 2_350_00L / 17, b.perDay)
        assertEquals(listOf("home" to 95_00L), b.free)
    }

    @Test
    fun `a limit holds from its month on and the past keeps its own`() {
        limit("cafe", 1_000_00, "2026-11")
        limit("cafe", 2_000_00, "2027-01")
        limit("cafe", null, "2027-03")
        val months = listOf("2026-10", "2026-11", "2026-12", "2027-01", "2027-02", "2027-03", "2027-08")
        assertEquals(listOf(null, 1_000_00L, 1_000_00L, 2_000_00L, 2_000_00L, null, null), months.map { budget(month = it).limit("cafe") })
        limit("cafe", 1_000_00, "2027-01")
        assertEquals("2026-11:100000;2027-03:0", desk.books.setting(desk.books.mine, "limit-cafe"))
    }

    @Test
    fun `the family's limit goes down on the day of the purchase`() {
        limit("groceries", 10_000_00, shared = true)
        buy("860", "2027-01-10", "groceries", Whose.SHARED)
        assertEquals(9_140_00L, budget(shared = true).left)
        assertTrue("it is not mine", budget().lines.isEmpty())
        val split = desk.type("1000").copy(category = "groceries", whose = Whose.SPLIT, own = "400")
        desk.put(split)
        assertEquals(8_540_00L, budget(shared = true).left)
        // Compensation moves money, not the limit.
        val back = desk.type("1000", desk.app.newEntry().inMode(Mode.TRANSFER)).copy(source = Source.From("common-card"), target = "my-card")
        desk.put(back)
        assertEquals(8_540_00L, budget(shared = true).left)
    }

    @Test
    fun `the plan shows what is usual and what has no purpose yet`() {
        for (m in listOf("2026-11", "2026-12")) {
            buy("1900", "$m-05")
            desk.put(desk.type("40000", desk.app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", date = "$m-01"))
        }
        buy("1300", "2026-12-06")
        val next = budget(month = "2027-02")
        val cafe = next.plan.first()
        assertEquals("cafe", cafe.category.id)
        assertEquals("only two months are known", 2_550_00L, cafe.usual)
        assertNull(cafe.limit)
        assertEquals("less 40% for the family", 24_000_00L, next.usualIncome)
        limit("cafe", 2_500_00, "2027-02")
        assertEquals(21_500_00L, budget(month = "2027-02").unplanned)
        assertEquals(16_000_00L, budget(shared = true, month = "2027-02").usualIncome)
        assertNull("not a day of it has come", budget(month = "2027-02").perDay)
        assertEquals(Pace.FINE, budget(month = "2027-02").lines.single().pace)
    }

    @Test
    fun `an empty book has an empty plan`() {
        val b = budget()
        assertEquals(0L, b.usualIncome)
        assertTrue(b.lines.isEmpty() && b.free.isEmpty())
        assertNull(b.perDay)
        assertEquals(12, b.plan.size)
    }

    @Test
    fun `what is left goes on to the next month, and what was overspent too`() {
        limit("travel", 1_000_00, "2026-10")
        buy("400", "2026-11-05", "travel")
        assertEquals("not asked for", 1_000_00L, budget().lines.single().limit)
        Budget.carry(desk.store, false, "travel", "2026-10")
        assertTrue(budget().carries("travel"))
        assertEquals("1000 of October, 600 of November, 1000 of December", 2_600_00L, budget().carried("travel"))
        assertEquals(LimitLine("travel", 3_600_00, 0, Pace.FINE, 2_600_00), budget().lines.single())
        assertEquals(3_600_00L, budget().limitWithRest("travel"))
        assertEquals("the plan itself is as it was", 1_000_00L, budget().planned)
        buy("5000", "2026-12-05", "travel")
        assertEquals(-2_400_00L, budget().carried("travel"))
        assertEquals(Pace.OVER, budget().lines.single().pace)
        limit("travel", null, "2026-12")
        limit("travel", 500_00, "2027-01")
        assertEquals("a month with no limit starts anew", 0, budget().carried("travel"))
        Budget.carry(desk.store, false, "travel", null)
        assertEquals(0, budget().carried("travel"))
    }
}
