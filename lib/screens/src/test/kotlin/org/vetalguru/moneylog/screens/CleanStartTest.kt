package org.vetalguru.moneylog.screens

import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.BackupFolder
import org.vetalguru.moneylog.client.FakeMono
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Rate

private const val DAY_S = 86_400L
private const val SALARY = "Pay"

/**
 * The app is installed anew, the balances of today are typed, and the bank
 * brings the two months before: purchases, pay, transfers between own cards
 * and to and from a card of the family. The bank and the people are made up.
 */
class CleanStartTest {
    @get:Rule
    val mono = FakeMono()

    private val files = HashMap<String, ByteArray>()
    private val folders = object : Folders {
        override fun label(id: String) = id
        override fun open(id: String) = object : BackupFolder {
            override fun list() = files.keys.map { BackupFolder.Entry(it, 0) }
            override fun read(name: String) = files.getValue(name)
            override fun write(name: String, bytes: ByteArray) = files.set(name, bytes)
            override fun delete(name: String) {
                files.remove(name)
            }
        }
    }

    private val today = DAY.minusDays(1)
    private val first: LocalDate = today.minusDays(62)
    private var time = today.atTime(12, 0).toEpochSecond(ZoneOffset.UTC)
    private val desk by lazy { Desk("new", folders = folders, outside = Outside(mono = { Mono(it, mono.url) }, clock = { time })) }
    private val books get() = desk.books
    private val now = mapOf("my-card" to 8_431_00L, "white" to 2_000_00L, "common-card" to 5_120_00L)
    private var n = 0

    private fun tell(account: String, days: Long, amount: Long, words: String, mcc: Int = 5411, second: Long = 0) =
        mono.line(account, "l${++n}", first.plusDays(days).atTime(10, 0).toEpochSecond(ZoneOffset.UTC) + second + n, amount, words, mcc)

    private fun transfer(days: Long, from: String, to: String, sum: Long) {
        tell(from, days, -sum, "To a card", 4829)
        // The other half comes a minute and more later.
        tell(to, days, sum, "From a card", 4829, second = 80)
    }

    /** Two months, and what has to come out of them. */
    private var owed = 0L
    private var open = 0L

    private fun twoMonths() {
        for (month in listOf(0L, 30L)) {
            tell("uah", month + 1, 20_000_00, SALARY, 4829)
            // 40 per cent of it, and in the second month only a part.
            val passed = if (month == 0L) 8_000_00L else 5_000_00L
            transfer(month + 3, "uah", "fam", passed)
            open += 8_000_00 - passed
            for (week in 0L..3L) {
                val sum = (900 + 50 * week + month) * 100
                tell("uah", month + 5 + week * 5, -sum, "Family shop")
                owed += sum
                tell("white", month + 6 + week * 5, -(60 + week) * 100, "Coffee", 5814)
                transfer(month + 4 + week * 5, "uah", "white", 300_00)
            }
            // The family pays back what was bought so far, all but the last week.
            val back = (900 + 950 + 1000 + 3 * month) * 100
            transfer(month + 18, "fam", "uah", back)
            owed -= back
        }
        for ((mine, here) in listOf("uah" to "my-card", "white" to "white", "fam" to "common-card")) {
            mono.opening[mine] = now.getValue(here) - mono.lines.getValue(mine).sumOf { it.amount }
        }
    }

    private fun begin() {
        mono.cards += listOf("white", "fam")
        twoMonths()
        desk.clock = time * 1000
        desk.store.save(Account("white", books.mine!!, "White", AccountType.CARD, order = 3))
        for ((id, sum) in now) Accounts.count(desk.store, books.account(id)!!, sum, Rate.BASE, today.toString())
        val bank = desk.app.bank
        bank.connect(FakeMono.TOKEN)
        val since = first.atStartOfDay().toEpochSecond(ZoneOffset.UTC)
        for ((id, here) in listOf("uah" to "my-card", "white" to "white", "fam" to "common-card")) bank.link(id, here, since)
        repeat(20) {
            time += 60
            bank.tick()
        }
        assertFalse(bank.state.behind)
    }

    /** What the person would tap. */
    private fun sort(pick: (List<InboxItem>) -> InboxItem) {
        while (true) {
            val items = Inbox(books, ZoneOffset.UTC).items()
            if (items.isEmpty()) return
            val i = pick(items)
            val e = when (val g = i.guess) {
                is Guess.New -> when (i.line.description) {
                    SALARY -> g.entry.copy(category = "salary")
                    "Family shop" -> g.entry.copy(category = "groceries", whose = Whose.SHARED)
                    "Coffee" -> g.entry.copy(category = "cafe", whose = Whose.MINE)
                    else -> error("a half of a transfer alone: ${i.line}")
                }

                is Guess.Transfer -> g.entry

                else -> error("asked about ${i.line}")
            }
            checkNotNull(desk.app.record(e)) { "${desk.app.plan(e)}" }
        }
    }

    private fun claim(k: Claim) = books.claim(k, books.me)

    private fun balancesHold() {
        for ((id, sum) in now) {
            assertEquals(id, sum, desk.balance(id))
            val check = desk.app.check(books.account(id)!!)!!
            assertEquals(id, 0L to emptyList<Difference>(), check.by to check.differences)
        }
    }

    private fun debtsAreRight() {
        // The taps that the family screen offers after an order that is not the order of life.
        while (true) desk.app.asShare(FamilyView(books).earlyGifts.lastOrNull() ?: break)
        desk.app.setOff()
        assertEquals(owed, claim(Claim.BACK))
        assertEquals(0L, claim(Claim.BORROW))
        assertEquals(open, claim(Claim.PLEDGE))
        assertEquals(13_000_00L, FamilyView(books).given.single().second)
    }

    @Test
    fun `sorted from the oldest on, nothing is left to put right`() {
        begin()
        balancesHold()
        sort { it.minBy { i -> i.line.at } }
        balancesHold()
        assertTrue(FamilyView(books).earlyGifts.isEmpty())
        assertEquals(listOf(owed, 0L, open), listOf(Claim.BACK, Claim.BORROW, Claim.PLEDGE).map(::claim))
        debtsAreRight()
    }

    @Test
    fun `sorted from the newest back, two taps put the debts right`() {
        begin()
        sort { it.first() }
        balancesHold()
        debtsAreRight()
        balancesHold()
    }

    @Test
    fun `sorted in any order`() {
        for (seed in 1L..5L) CleanStartTest().let { t ->
            t.mono.apply(t.anyOrder(seed), Description.EMPTY).evaluate()
        }
    }

    private fun anyOrder(seed: Long) = object : Statement() {
        override fun evaluate() = inOrder(seed)
    }

    private fun inOrder(seed: Long) {
        begin()
        // The same every time.
        val random = Random(seed)
        sort { it[random.nextInt(it.size)] }
        balancesHold()
        debtsAreRight()
        balancesHold()
    }

    @Test
    fun `old copies in the folder stay there and bring nothing back`() {
        val old = Desk("old", folders = folders)
        old.buy("450", party = "Long ago")
        old.app.pickFolder("copies")
        old.app.copyNow()
        val before = files.toMap()
        assertEquals(1, before.size)

        begin()
        desk.app.pickFolder("copies")
        sort { it.first() }
        desk.app.copyNow()
        assertTrue(books.operations.none { it.party == "Long ago" })
        assertEquals(3, books.accounts.count { it.id in now })
        balancesHold()
        assertTrue("the old copy is whole", before.all { (name, bytes) -> files[name].contentEquals(bytes) })
        assertTrue("and the new ones are beside it", files.size > 1)
    }
}
