package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.NoTable
import org.vetalguru.moneylog.client.NoTableException
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Rate

/** Files with made-up purchases. The names of the columns are those of the banks. */
class StatementTest {
    private val d = Desk()
    private val card get() = d.books.account("my-card")!!
    private fun file(name: String) = javaClass.getResource("/statements/$name")!!.readBytes()
    private fun csv(text: String) = Statement.of(text.toByteArray())
    private fun Statement.sums() = lines.map { it.amount.toPlainString() }
    private fun take(s: Statement) = d.app.statements.take(s, s.cards.associateWith { card })

    @Test
    fun `PrivatBank's Excel, new and old`() {
        for (name in listOf("privat.xlsx", "privat.xls")) {
            val s = Statement.of(file(name))
            assertTrue(name, s.isClear)
            assertEquals(1, s.header)
            assertEquals(listOf("-1234.56", "-95", "-95", "-432.1", "2000", "-20"), s.sums())
            val first = s.lines.first()
            assertEquals(LocalDate.of(2027, 1, 15) to LocalTime.of(9, 12, 41), first.date to first.time)
            assertEquals("Магазин «Ромашка»", first.text)
            assertEquals(listOf(Currency.UAH, Currency.USD), s.lines.map { it.currency }.distinct())
            assertEquals(listOf("5168 **** **** 1111", "5168 **** **** 2222"), s.cards)
            assertFalse(s.noSigns)
        }
    }

    @Test
    fun `an old Excel with many words, days kept as numbers and sums with no sign`() {
        val s = Statement.of(file("old.xls"))
        assertEquals("under what is written over the table", 1, s.header)
        assertEquals(400, s.lines.size)
        assertEquals("Крамниця номер 399 на розі вулиць, відділ «Для дому», каса 0", s.lines.last().text)
        assertEquals((0 until 400).map { BigDecimal(-100).subtract(BigDecimal(it).divide(BigDecimal(4))).stripTrailingZeros().toPlainString() }, s.sums())
        assertEquals(LocalDate.of(2027, 1, 14) to null, s.lines[13].let { it.date to it.time })
        assertTrue(s.noSigns)
        assertEquals("100", s.copy(allCame = true).sums().first())
    }

    @Test
    fun `the same purchases do not come twice`() {
        val s = Statement.of(file("privat.xlsx"))
        val one = take(s)
        assertEquals(listOf(5, 0, 1), listOf(one.fresh, one.known, one.foreign.size))
        assertEquals(5, Inbox(d.books).count)
        assertEquals(listOf(5, 0), take(Statement.of(file("privat.xls"))).let { listOf(it.known, it.fresh) })
        // Another period that overlaps, in another file and with other words for the same purchase.
        val next = csv(
            "Дата;Опис операції;Сума в валюті картки;Валюта картки\n" +
                "16.01.2027 10:00:00;New;-10,00;UAH\n15.01.2027 09:12:41;Ромашка, оплачено;-1 234,56;UAH\n" +
                "14.01.2027 18:05:03;Кав'ярня & Ко;-95,00;UAH\n14.01.2027 18:05:03;Кав'ярня & Ко;-95,00;UAH\n",
        )
        assertEquals(listOf(1, 3), take(next).let { listOf(it.fresh, it.known) })
        assertEquals("two coffees are two", 2, d.books.bank.count { it.amount == -95_00L })
        // What was sorted out stays so.
        val item = Inbox(d.books).items().first { it.line.amount == -1234_56L }
        d.app.record((item.guess as Guess.New).entry.copy(category = "groceries"))
        assertEquals(0, take(next).fresh)
        assertEquals(5, Inbox(d.books).count)
    }

    @Test
    fun `a wrong account is taken back, and the file can be read again`() {
        val s = Statement.of(file("privat.xlsx"))
        val cash = d.books.account("my-cash")!!
        val taken = d.app.statements.take(s, mapOf(s.cards[0] to cash))
        assertEquals("the other card was left out", 4, taken.fresh)
        assertEquals("my-cash", d.app.statements.account(s.cards[0])!!.id)
        assertNull(d.app.statements.account(s.cards[1]))
        taken.undo()
        assertEquals(0, d.books.bank.size)
        assertEquals(4, d.app.statements.take(s, mapOf(s.cards[0] to cash)).fresh)
    }

    @Test
    fun `what monobank told itself is not doubled`() {
        val at = LocalDate.of(2027, 1, 14).atTime(18, 5, 3).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        d.store.addBank(listOf(BankLine("m", d.books.mine!!, "my-card", at, -95_00, "Coffee")))
        val taken = take(csv("Date and time,Description,MCC,\"Card currency amount, (UAH)\"\n14.01.2027 18:05:03,Coffee,5814,-95.0\n13.01.2027 18:05:03,Tea,5814,-40.0\n"))
        assertEquals(1, taken.fresh)
        assertEquals("cafe", (Inbox(d.books).items().first { it.line.description == "Tea" }.guess as Guess.New).entry.category)
    }

    @Test
    fun `debit and credit, a day without time and a balance said that day`() {
        val s = csv("Рахунок;UA1\nДата;Дебет;Кредит;Призначення платежу\n2027-01-15;100,50;;Ринок\n2027-01-14;;1 000,00;Alex\n2027-01-13;;;порожньо\nРазом;100,50;1000,00;\n")
        assertEquals(listOf("-100.50", "1000.00"), s.sums())
        assertEquals("a row that has a day and no sum is told of", 1, s.unread)
        d.clock = LocalDate.of(2027, 1, 15).atTime(23, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        Accounts.count(d.store, card, 5000_00, Rate.BASE, "2027-01-15")
        take(s)
        for (i in Inbox(d.books).items()) d.app.record((i.guess as Guess.New).entry.let { it.copy(category = if (it.mode == Mode.INCOME) "other-income" else "groceries") })
        assertEquals("yesterday's is in it, today's nobody knows", 4899_50L, d.balance("my-card"))
    }

    @Test
    fun `money between two of my banks is one transfer`() {
        take(csv("Дата;Сума\n14.01.2027;-500\n"))
        val cash = d.books.account("my-cash")!!
        d.app.statements.take(csv("Дата;Сума\n14.01.2027 12:30;500\n15.01.2027 12:30;-1\n"), mapOf("" to cash))
        assertEquals(1, Inbox(d.books).items().count { it.guess is Guess.Transfer })
    }

    @Test
    fun `names that nobody knows are pointed at`() {
        val s = csv("Коли|Скільки|Де\n14.01.2027|-5|Shop\n")
        assertFalse(s.isClear)
        assertEquals(listOf(0 to "Коли", 1 to "Скільки", 2 to "Де"), s.names)
        assertTrue(s.lines.isEmpty())
        val told = s.with(Column.DATE, 0).with(Column.AMOUNT, 1).with(Column.TEXT, 2)
        assertEquals(listOf("-5" to "Shop"), told.lines.map { it.amount.toPlainString() to it.text })
        assertEquals(setOf(Column.DATE, Column.TEXT, Column.PAID), told.with(Column.PAID, 1).columns.keys)
        assertEquals(setOf(Column.DATE, Column.AMOUNT), told.with(Column.TEXT, null).columns.keys)
    }

    @Test
    fun `tables that are called Excel and are not`() {
        val web = "<html><table><tr><th>Дата</th><th>Опис</th><th>Сума</th></tr><tr><td>14.01.27</td><td>Tom &amp; Co&#33;</td><td>-5&nbsp;000,10 грн</td></tr></table></html>"
        assertEquals(listOf(Triple("-5000.10", "Tom & Co!", LocalDate.of(2027, 1, 14))), csv(web).lines.map { Triple(it.amount.toPlainString(), it.text, it.date) })
        val xml = "<?xml version=\"1.0\"?><Workbook><Row><Cell><Data ss:Type=\"String\">Дата</Data></Cell><Cell><Data>Сума</Data></Cell></Row>" +
            "<Row><Cell><Data>2027-01-14T10:00:00</Data></Cell><Cell><Data>-7.5</Data></Cell></Row></Workbook>"
        assertEquals(LocalTime.of(10, 0) to "-7.5", csv(xml).lines.single().let { it.time to it.amount.toPlainString() })
        val cyrillic = "Дата;Сума;Опис\n14.01.2027;-1;Ґанок\n".toByteArray(charset("windows-1251"))
        assertEquals("Ґанок", Statement.of(cyrillic).lines.single().text)
        val wide = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Дата\tСума\tОпис\n14.01.2027\t-1\t\"a \"\"b\"\"\nc\"\n".toByteArray(Charsets.UTF_16LE)
        assertEquals("a \"b\" c", Statement.of(wide).lines.single().text)
    }

    @Test
    fun `what is no table says so`() {
        fun reason(b: ByteArray) = assertThrows(NoTableException::class.java) { Statement.of(b) }.reason
        assertEquals(NoTable.PDF, reason("%PDF-1.7 ...".toByteArray()))
        for (b in listOf("", "hello", "PK\u0003\u0004 broken", "\u0000\u0001\u0002")) assertEquals(NoTable.UNKNOWN, reason(b.toByteArray()))
        val old = file("old.xls")
        for (n in listOf(600, 5_000, old.size / 2)) runCatching { Statement.of(old.copyOf(n)) }.exceptionOrNull()?.let { assertTrue("$it", it is NoTableException) }
        for (n in listOf(100, 3_000)) assertEquals(NoTable.UNKNOWN, reason(file("privat.xlsx").copyOf(n)))
    }

    @Test
    fun `sums as people and machines write them`() {
        val sums = mapOf("−1 234,56 ₴" to "-1234.56", "1,234.56" to "1234.56", "1.234,56" to "1234.56", "1234.5" to "1234.5", "+7" to "7", "1,234,567" to "1234567", "UAH" to null)
        for ((text, value) in sums) assertEquals(text, value, Cells.number(text)?.toPlainString())
        assertNull(Cells.day("31.02.2027"))
        assertNull(Cells.time("25:00"))
        assertEquals(Currency.UAH, Cells.currency("грн."))
    }
}
