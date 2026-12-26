package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.TxType

class ListsTest {
    private val d = Desk()
    private val facts get() = Facts(d.store.newOperationId(), DAY.toString())

    @Test
    fun `each operation is one line`() {
        d.buy("860", party = "Market")
        d.buy("95", Whose.MINE, "cafe")
        d.buy("630", category = "health", from = Source.Someone(d.maria.id))
        d.put(d.type("1500").copy(category = "groceries", whose = Whose.SPLIT, own = "400"))
        d.earn("1000")
        val rows = Operations.rows(d.books)
        assertEquals(5, rows.size)
        assertEquals(listOf("Зарплата", "Продукты", "Здоровье", "Кафе", "Market"), rows.map { it.title })
        assertEquals(listOf(null, Whose.SPLIT, Whose.SHARED, Whose.MINE, Whose.SHARED).drop(1), rows.drop(1).map { it.whose })
        assertEquals(listOf(1000_00L, 1500_00L, 630_00L, 95_00L, 860_00L), rows.map { it.amount })
        assertEquals("Maria", rows[2].someone)
        assertEquals("", rows[4].someone)
        assertTrue(rows[0].income)
        assertEquals("Моя карта", rows[4].account)
    }

    @Test
    fun `each scope shows its own part`() {
        d.buy("860")
        d.buy("95", Whose.MINE, "cafe")
        d.put(d.type("1500").copy(category = "groceries", whose = Whose.SPLIT, own = "400"))
        assertEquals("the last one the family gives back", listOf(400_00L, 95_00L, 860_00L), Operations.rows(d.books, Scope.MINE).map { it.amount })
        assertEquals(listOf(1100_00L, 860_00L), Operations.rows(d.books, Scope.SHARED).map { it.amount })
        assertEquals(495_00L, Operations.spent(d.books, Scope.MINE, "2027-01"))
        assertEquals(1960_00L, Operations.spent(d.books, Scope.SHARED, "2027-01"))
        assertEquals(2455_00L, Operations.spent(d.books, Scope.ALL, "2027-01"))
        assertEquals(1960_00L, Operations.spent(d.books, Scope.SHARED, "2027-01", "groceries"))
        assertEquals(0L, Operations.spent(d.books, Scope.ALL, "2026-12"))
        assertEquals(listOf("2027-01"), Operations.months(d.books))
    }

    @Test
    fun `income is not negative spending`() {
        d.earn("1000")
        assertEquals(0L, Operations.spent(d.books, Scope.ALL, "2027-01"))
    }

    @Test
    fun `search looks at words`() {
        d.buy("860", party = "Market")
        d.buy("95", Whose.MINE, "cafe")
        assertEquals(1, Operations.rows(d.books, query = "mark").size)
        assertEquals(1, Operations.rows(d.books, query = " кафе").size)
        assertEquals(2, Operations.rows(d.books, query = "карта").size)
        assertEquals(0, Operations.rows(d.books, query = "zoo").size)
    }

    @Test
    fun `debts stand apart and close one by one`() {
        d.buy("450")
        d.buy("630", from = Source.Someone(d.maria.id))
        d.earn("1000")
        val debts = FamilyView(d.books).debts
        assertEquals(listOf(Claim.BACK to 450_00L, Claim.PLEDGE to 400_00L, Claim.BACK to 630_00L), debts.map { it.kind to it.amount })
        assertEquals(listOf(400_00L), FamilyView(d.books).openShares(d.books.me).map { it.left })
        assertEquals("Зарплата", FamilyView(d.books).openShares(d.books.me).single().name)
        val card = d.books.account("my-card")!!.ref
        val common = d.books.account("common-card")!!.ref
        fun settle(i: Int, sum: Long) = Settling.settle(d.books, d.store.rules(), debts[i], facts, card, common, sum, d.store::newOperationId)
        assertNull(settle(0, 451_00))
        assertNull(settle(0, 0))
        d.store.saveAll(settle(0, 200_00)!!)
        d.store.saveAll(settle(1, 400_00)!!)
        d.store.saveAll(settle(2, 630_00)!!)
        assertEquals(listOf(250_00L), FamilyView(d.books).debts.map { it.amount })
        assertEquals(-450_00L + 1000_00 + 200_00 - 400_00, d.balance("my-card"))
    }

    @Test
    fun `what I took for myself is given back`() {
        d.fromCommon(95_00, Whose.MINE, "cafe")
        val debt = FamilyView(d.books).debts.single()
        assertEquals(Claim.BORROW, debt.kind)
        val card = d.books.account("my-card")!!.ref
        val common = d.books.account("common-card")!!.ref
        d.store.saveAll(Settling.settle(d.books, d.store.rules(), debt, facts, card, common, 95_00, d.store::newOperationId)!!)
        assertTrue(FamilyView(d.books).debts.isEmpty())
        assertEquals(0L, d.balance("common-card"))
    }

    @Test
    fun `a balance told after the first purchases is still the one at the start`() {
        d.put(d.type("450").copy(category = "groceries", whose = Whose.MINE, date = "2027-01-10"))
        d.put(d.type("50").copy(category = "cafe", whose = Whose.MINE, date = "2027-01-12"))
        val a = d.books.account("my-card")!!
        Accounts.count(d.store, a, 9_500_00, Rate.BASE, DAY.toString())
        val opening = d.books.operations.single { it.type == TxType.OPENING }
        assertEquals(10_000_00L, d.books.balance(a) + 500_00)
        assertEquals("before the first purchase", "2027-01-10", opening.date)
        assertEquals("it is no spending and no income", 500_00L, Operations.spent(d.books, Scope.MINE, "2027-01"))
        Accounts.count(d.store, a, 9_000_00, Rate.BASE, DAY.toString())
        assertEquals(-500_00L, d.books.operations.single { it.type == TxType.ADJUSTMENT }.lines.first().amount)
    }

    @Test
    fun `counting an account opens it, then corrects it`() {
        val a = d.books.account("my-cash")!!
        fun count(sum: Long) = Accounts.count(d.store, a, sum, Rate.BASE, DAY.toString())
        assertFalse(Accounts.inUse(d.books, a.id))
        assertTrue(count(2800_00))
        assertEquals(TxType.OPENING, d.books.operations.single().type)
        assertEquals(0L, Operations.spent(d.books, Scope.ALL, "2027-01"))
        assertFalse(count(2800_00))
        assertTrue(count(2700_00))
        assertEquals(2700_00L, d.balance("my-cash"))
        assertEquals(100_00L, Operations.spent(d.books, Scope.MINE, "2027-01"))
        assertEquals(listOf(Currency.UAH to 2700_00L), Accounts.totals(d.books, d.books.mine!!))
        assertEquals(listOf(Currency.UAH, Currency.USD, Currency.EUR), Accounts.totals(d.books, d.books.family!!).map { it.first })
    }

    @Test
    fun `a category is one word in both books`() {
        Catalog.save(d.store, "pets", "Животные", income = false, icon = null)
        assertEquals("Животные", Catalog.categories(d.books, income = false).last().name)
        d.buy("100", Whose.SHARED, "pets")
        d.buy("100", Whose.MINE, "pets")
        Catalog.save(d.store, "pets", "Питомцы", income = false, icon = null, hidden = true)
        assertTrue(Catalog.categories(d.books, income = false).none { it.id == "pets" })
        assertEquals(listOf("Питомцы", "Питомцы"), Operations.rows(d.books).map { it.title })
    }

    @Test
    fun `the table holds every line and no formulas`() {
        d.buy("450,5", party = "=1+1; \"x\"")
        val lines = d.app.table(Russian, ',').trim().split("\r\n")
        assertEquals(1 + 4, lines.size)
        assertTrue(lines[0].startsWith("\uFEFFДата;Чьё;"))
        assertTrue(lines.any { it.startsWith("2027-01-15;Моё;Расход;Моя карта;-450,5;UAH;-450,5;\"'=1+1; \"\"x\"\"\";") })
        assertTrue(lines.any { "Семья должна: Alex" in it })
        assertTrue(lines.all { it.count { c -> c == ';' } >= 10 })
    }

    @Test
    fun `the table follows the system's decimal sign`() {
        d.buy("1450,5", party = "Cars, etc")
        val lines = d.app.table(English, '.').trim().split("\r\n")
        assertTrue(lines[0].startsWith("\uFEFFDate,Whose,"))
        assertTrue(lines.toString(), lines.any { ",-1450.5,UAH,-1450.5,\"Cars, etc\"," in it })
    }

    @Test
    fun `days and months have names`() {
        assertEquals("Сегодня", Russian.nearDay("2027-01-15", DAY))
        assertEquals("Учора", Ukrainian.nearDay("2027-01-14", DAY))
        assertEquals("25 дек 2026", Russian.nearDay("2026-12-25", DAY))
        assertEquals("Январь", Russian.month("2027-01", DAY))
        assertEquals("Грудень 2026", Ukrainian.month("2026-12", DAY))
        assertEquals("Ждут отправки: 21 запись", Russian.waiting(21))
        assertEquals("Ждут отправки: 12 записей", Russian.waiting(12))
        assertEquals("Чекають на відправлення: 3 записи", Ukrainian.waiting(3))
        assertEquals(Ukrainian, Words.of("uk"))
        assertEquals(Russian, Words.of("ru"))
        assertEquals(English, Words.of("en"))
        assertEquals("others read English", English, Words.of("pl"))
        for (w in Words.languages.map { Words.of(it.first) }) assertEquals(11, w.csvHeader.size)
    }
}
