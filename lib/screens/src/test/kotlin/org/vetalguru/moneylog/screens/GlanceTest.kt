package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/** Today is 15 January 2027. */
class GlanceTest {
    private val desk = Desk("phone")
    private val glance get() = Glance.of(desk.books, Russian, DAY)
    private fun buy(sum: String, category: String) = desk.put(desk.type(sum).copy(category = category, whose = Whose.MINE))

    @Test
    fun `what can be spent today, or what was spent`() {
        assertEquals(Glance("Январь, потрачено 0\u00A0₴", "", glance.categories), glance)
        assertEquals("nothing yet: the first ones", listOf("groceries", "cafe", "car"), glance.categories.map { it.id })
        buy("300,5", "travel")
        assertEquals("Январь, потрачено 300\u00A0₴", glance.main)
        assertEquals("travel", glance.categories.first().id)
        Budget.set(desk.store, false, "travel", "2027-01", 2_000_50)
        assertEquals("1700 for 17 days", "Можно 100\u00A0₴ в день", glance.main)
        assertEquals("Январь, потрачено 300\u00A0₴", glance.below)
        buy("2000", "travel")
        assertEquals("Перерасход 300\u00A0₴", glance.main)
        desk.app.record(desk.type("10").copy(category = "home", whose = Whose.MINE, date = DAY.plusDays(1).toString()))
        val p = desk.books.planned.single()
        desk.store.save(p.copy(body = p.body.copy(first = DAY.toString())))
        assertEquals("1 платёж ждёт", glance.below)
    }
}
