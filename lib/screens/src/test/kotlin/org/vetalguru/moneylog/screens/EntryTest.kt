package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.TxType

class EntryTest {
    private val d = Desk()

    @Test
    fun `a purchase in a shop takes a sum and a category`() {
        val e = d.type("450")
        assertEquals(Missing.CATEGORY, d.missing(e))
        assertEquals(Missing.AMOUNT, d.missing(d.app.newEntry()))
        val ready = d.app.pickCategory(e, "groceries")
        assertEquals(Effect.FamilyOwesMe(450_00), d.effect(ready))
        val next = d.app.record(ready)!!
        assertEquals("", next.amount)
        assertNull(next.category)
        assertEquals(-450_00L, d.balance("my-card"))
        assertEquals(450_00L, d.books.claim(Claim.BACK, d.books.me))
    }

    @Test
    fun `a split receipt`() {
        var e = d.type("1500").copy(category = "groceries").borneBy(Whose.SPLIT)
        assertEquals(Missing.OWN_PART, d.missing(e))
        e = d.type("400", e)
        assertEquals("1500", e.amount)
        assertEquals("400", e.own)
        assertEquals(Effect.FamilyOwesMe(1100_00), d.effect(e))
        assertEquals(Missing.OWN_PART, d.missing(e.copy(own = "1500")))
        d.put(e)
        assertEquals(-1500_00L, d.balance("my-card"))
    }

    @Test
    fun `someone else pays for the family`() {
        val e = d.type("630").copy(category = "health", source = Source.Someone(d.maria.id))
        assertEquals(Effect.FamilyOwes(d.maria.id, 630_00), d.effect(e))
        assertEquals(Missing.NOT_YOURS, d.missing(e.copy(whose = Whose.MINE)))
        d.put(e)
        assertEquals(630_00L, d.books.claim(Claim.BACK, d.maria.id))
        assertEquals(0L, d.books.claim(Claim.BACK, d.books.me))
    }

    @Test
    fun `common money spent on myself is owed back`() {
        val e = d.type("95").copy(category = "cafe", whose = Whose.MINE, source = Source.From("common-card"))
        assertEquals(Effect.IOwe(95_00), d.effect(e))
        d.put(e)
        assertEquals(95_00L, d.books.claim(Claim.BORROW, d.books.me))
    }

    @Test
    fun `dollars need a rate and remember it`() {
        val e = d.app.pickSource(d.type("20").copy(category = "travel"), Source.From("envelope-usd"))
        assertTrue(e.needsRate(d.books))
        assertEquals(Missing.RATE, d.missing(e))
        d.put(e.copy(rate = "44,05"))
        assertEquals(-20_00L, d.balance("envelope-usd"))
        assertEquals(881_00L, Operations.spent(d.books, Scope.SHARED, "2027-01"))
        assertEquals("44,05", d.app.pickSource(d.app.newEntry(), Source.From("envelope-usd")).rate)
        assertEquals("", d.app.pickSource(d.app.newEntry(), Source.From("my-cash")).rate)
    }

    @Test
    fun `income tells the share at once`() {
        val e = d.type("48000", d.app.newEntry().inMode(Mode.INCOME)).copy(category = "salary")
        assertEquals(Effect.Shared(19_200_00, 28_800_00), d.effect(e))
        d.put(e)
        assertEquals(19_200_00L, d.books.claim(Claim.PLEDGE, d.books.me))
        assertEquals(48_000_00L, d.balance("my-card"))
    }

    @Test
    fun `interest on common money has no share`() {
        val e = d.type("290", d.app.newEntry().inMode(Mode.INCOME)).copy(category = "interest", source = Source.From("common-card"))
        assertEquals(Effect.None, d.effect(e))
        d.put(e)
        assertEquals(290_00L, d.balance("common-card"))
    }

    @Test
    fun `money from someone else comes to a common account`() {
        val e = d.type("5000", d.app.newEntry().inMode(Mode.INCOME)).copy(source = Source.Someone(d.maria.id))
        assertEquals(Missing.TARGET, d.missing(e))
        d.put(e.copy(target = "common-card"))
        assertEquals(5_000_00L, d.balance("common-card"))
        assertEquals(5_000_00L, FamilyView(d.books).given.single { it.first == d.maria }.second)
    }

    @Test
    fun `an exchange keeps both sides and the rate between them`() {
        var e = d.type("4400", d.app.newEntry().inMode(Mode.TRANSFER)).copy(source = Source.From("envelope-uah"))
        assertEquals(Missing.TARGET, d.missing(e))
        assertEquals(Missing.SAME_ACCOUNT, d.missing(e.copy(target = "envelope-uah")))
        e = e.copy(target = "envelope-usd")
        assertTrue(e.needsReceived(d.books))
        assertEquals(Missing.RECEIVED, d.missing(e))
        d.put(e.copy(received = "100"))
        assertEquals(-4400_00L, d.balance("envelope-uah"))
        assertEquals(100_00L, d.balance("envelope-usd"))
        assertEquals("44", Accounts.lastRate(d.books, org.vetalguru.moneylog.core.Currency.USD))
    }

    @Test
    fun `a transfer into common money pays the promised share first`() {
        d.earn("10000")
        d.earn("5000")
        val e = d.type("7000", d.app.newEntry().inMode(Mode.TRANSFER)).copy(source = Source.From("my-card"), target = "common-card")
        assertEquals(Effect.Settles(Claim.PLEDGE, 6000_00), d.effect(e))
        d.app.record(e)
        assertEquals(0L, d.books.claim(Claim.PLEDGE, d.books.me))
        assertEquals(7000_00L, d.balance("common-card"))
        assertEquals(2, d.books.operations.filter { it.type == TxType.PLEDGE }.map { it.id }.distinct().size)
        assertEquals(1, d.books.operations.filter { it.type == TxType.GIFT }.map { it.id }.distinct().size)
        assertEquals(Effect.Gift, d.effect(e))
    }

    @Test
    fun `common money comes to me only against a debt`() {
        d.buy("450")
        val e = d.type("450", d.app.newEntry().inMode(Mode.TRANSFER)).copy(source = Source.From("common-card"), target = "my-card")
        assertEquals(Effect.Settles(Claim.BACK, 450_00), d.effect(e))
        d.put(e)
        assertEquals(0L, d.books.claim(Claim.BACK, d.books.me))
        assertEquals(Missing.NOTHING_OWED, d.missing(e))
        assertEquals(Missing.HRYVNIAS_ONLY, d.missing(e.copy(source = Source.From("envelope-usd"), rate = "44")))
    }

    @Test
    fun `every entry opens again as it was typed`() {
        val split = d.type("1500,5").copy(category = "groceries", whose = Whose.SPLIT, own = "400", source = Source.From("my-card"), party = "Market")
        val entries = listOf(
            split,
            split.copy(whose = Whose.SHARED, own = ""),
            split.copy(whose = Whose.MINE, own = ""),
            split.copy(whose = Whose.SHARED, own = "", source = Source.Someone(d.maria.id)),
            split.copy(source = Source.From("envelope-usd"), rate = "44,05"),
            split.copy(whose = Whose.SHARED, own = "", mode = Mode.INCOME, category = "salary", party = ""),
            split.copy(whose = Whose.SHARED, own = "", mode = Mode.TRANSFER, category = null, source = Source.From("envelope-uah"), target = "envelope-eur", received = "31"),
        )
        for (e in entries) {
            val id = d.put(e)
            val again = Entry.of(d.books.operation(id), d.books)!!
            val before = d.books.operation(id)
            assertEquals(e.copy(id = id, sharePercent = again.sharePercent, field = Field.AMOUNT), again.copy(field = Field.AMOUNT))
            d.app.record(again)
            assertEquals(before, d.books.operation(id))
        }
    }

    @Test
    fun `an old income keeps its share when the setting changes`() {
        val id = d.earn("10000")
        d.app.sharePercent = 10
        val e = Entry.of(d.books.operation(id), d.books)!!
        d.app.record(e.copy(party = "Bonus"))
        assertEquals(4000_00L, d.books.claim(Claim.PLEDGE, d.books.me))
    }

    @Test
    fun `a changed sum replaces the old one`() {
        val id = d.buy("450")
        d.app.record(Entry.of(d.books.operation(id), d.books)!!.copy(amount = "500", whose = Whose.MINE))
        assertEquals(-500_00L, d.balance("my-card"))
        assertEquals(0L, d.books.claim(Claim.BACK, d.books.me))
        assertEquals(1, Operations.rows(d.books).size)
    }

    @Test
    fun `the next purchase starts from habits`() {
        d.put(d.app.pickSource(d.type("95").copy(category = "cafe", whose = Whose.MINE), Source.From("my-cash")))
        val e = d.app.newEntry()
        assertEquals(Source.From("my-cash"), e.source)
        assertEquals(Whose.MINE, d.app.pickCategory(e, "cafe").whose)
        assertEquals(Whose.SHARED, d.app.pickCategory(e, "groceries").whose)
    }

    @Test
    fun `changing the mode drops what does not fit`() {
        val e = d.type("450").copy(category = "cafe").borneBy(Whose.SPLIT).inMode(Mode.INCOME)
        assertNull(e.category)
        assertEquals("450", e.amount)
        assertEquals(Field.AMOUNT, e.field)
    }
}
