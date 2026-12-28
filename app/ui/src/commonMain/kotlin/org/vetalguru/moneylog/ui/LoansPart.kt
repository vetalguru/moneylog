package org.vetalguru.moneylog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.LoanBody
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Extra
import org.vetalguru.moneylog.core.Loan
import org.vetalguru.moneylog.core.LoanKind
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Count
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.Keypad
import org.vetalguru.moneylog.screens.LoanView
import org.vetalguru.moneylog.screens.Loans
import org.vetalguru.moneylog.screens.ReadyAccount
import org.vetalguru.moneylog.screens.Source

/** Debts to banks and shops: how much is left and when they end. */
@Composable
internal fun LoansPart(book: String, tone: Color) {
    val ui = LocalUi.current
    val w = ui.words
    var open: Account? by remember { mutableStateOf(null) }
    val all = remember(ui.books, LocalDate.now()) { Loans.all(ui.books, LocalDate.now()).filter { it.account.book == book } }
    Title(w.loans)
    for (v in all) LoanCard(v, tone) { open = v.account }
    SmallButton(w.newLoan, { open = ui.model.guide.make(ReadyAccount("", AccountType.LOAN), book) }, Modifier.fillMaxWidth())
    SmallButton(w.count.calculators, { ui.counting = Count.LOAN }, Modifier.fillMaxWidth())
    open?.let { a -> LoanSheet(a) { open = null } }
}

@Composable
private fun LoanCard(v: LoanView, tone: Color, onChange: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val c = v.account.currency
    var all by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    Card {
        PictureOf(v.account.id, v.account.name)
        Row {
            Heading(v.account.name, Modifier.weight(1f))
            Text(w.money(v.owed, c), fontWeight = FontWeight.Bold)
        }
        Progress(v.paid, tone)
        Quiet(w.savedOf(w.money(v.total - v.owed, c), w.money(v.total, c)))
        when {
            v.owed == 0L -> Text(w.paidOff, fontWeight = FontWeight.SemiBold)
            !v.hasTerms -> Quiet(w.noTerms)
            v.endless -> Text(w.endlessLoan, color = p.bad, fontWeight = FontWeight.SemiBold)
            else -> {
                Text(w.endsOn(w.day(v.end!!.toString())), fontWeight = FontWeight.SemiBold)
                if (v.interest > 0) Quiet(w.interestLeft(w.money(v.interest, c)))
                val next = v.payments.first()
                Quiet("${w.nextPayment}: ${w.nearDay(next.date.toString())}, ${w.money(next.sum, c)}")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(w.change, onChange, Modifier.weight(1f))
            if (v.payments.isNotEmpty()) SmallButton(w.allPayments, { all = !all }, Modifier.weight(1f))
        }
        if (v.payments.isNotEmpty()) SmallButton(w.whatIfMore, { more = !more }, Modifier.fillMaxWidth())
        if (more && v.payments.isNotEmpty()) PayMore(v)
        if (all) {
            for (x in v.payments) {
                val interest = if (x.interest > 0) "${w.ofItInterest.lowercase()} ${w.money(x.interest, c)}" else null
                Line(
                    w.day(x.date.toString()),
                    w.money(x.sum, c),
                    below = listOfNotNull(interest, w.leftAfter(w.money(x.left, c))).joinToString(", "),
                )
            }
            Quiet(w.loanText)
        }
    }
}

/** What an extra payment changes, before it is made. */
@Composable
private fun PayMore(v: LoanView) {
    val w = LocalUi.current.words
    val c = v.account.currency
    var monthly by remember { mutableStateOf("") }
    var once by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf(Extra.SOONER) }
    Input(monthly, { monthly = it }, w.moreMonthly, number = true, suffix = c.sign)
    Input(once, { once = it }, w.moreOnce, number = true, suffix = c.sign)
    Tiles(listOf(Extra.SOONER to w.shorterTerm, Extra.SMALLER to w.smallerPayment), 2) { (x, name), m ->
        Choice(name, x == extra, { extra = x }, m)
    }
    val a = Amounts.parse(monthly, c) ?: 0
    val b = Amounts.parse(once, c) ?: 0
    if (a == 0L && b == 0L) return
    val r = v.whatIf(a, b, extra) ?: return
    val saved = w.money(r.saved, c)
    val text = if (extra == Extra.SMALLER) w.whatIfSmaller(w.money(r.nextSum, c), saved) else w.whatIfSooner(w.day(r.end.toString()), saved)
    Text(text, fontWeight = FontWeight.SemiBold)
}

/** The debt as the contract has it. Its payment becomes a planned one, so the phone reminds of it. */
@Composable
internal fun LoanSheet(a: Account, onClose: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val c = a.currency
    val isNew = ui.books.account(a.id) == null
    val v = remember { LoanView(ui.books, a, LocalDate.now()) }
    val before = ui.books.loan(a.id)?.body
    var name by remember { mutableStateOf(a.name) }
    var owed by remember { mutableStateOf(if (v.owed > 0) Entry.typed(v.owed, c) else "") }
    var total by remember { mutableStateOf(before?.total?.let { Entry.typed(it, c) }.orEmpty()) }
    var percent by remember { mutableStateOf(before?.percent?.replace('.', ',').orEmpty()) }
    var kind by remember { mutableStateOf(before?.let(Loans::kind) ?: LoanKind.ANNUITY) }
    var byTerm by remember { mutableStateOf(before?.payment == null) }
    var months by remember { mutableStateOf(v.payments.size.takeIf { it > 0 }?.toString().orEmpty()) }
    var payment by remember { mutableStateOf(before?.payment?.let { Entry.typed(it, c) }.orEmpty()) }
    var next by remember { mutableStateOf((v.next ?: LocalDate.now().plusMonths(1)).toString()) }
    var picking by remember { mutableStateOf(false) }
    // The family's loan too is paid by someone, from an own card, and the family returns it.
    val from: List<Pair<Source, String>> =
        Catalog.paying(ui.books).filter { it.currency == c && it.type != AccountType.LOAN }.map { Source.From(it.id) to it.name } +
            ui.books.people.filter { a.book == ui.books.family && c == Currency.BASE && it.id != ui.books.mine }
                .map { Source.Someone(it.id) to it.name }
    val planned = v.planned?.body?.let { b -> b.person?.let { Source.Someone(it) } ?: b.source?.let { Source.From(it) } }
    var source by remember { mutableStateOf(planned ?: from.firstOrNull()?.first?.takeIf { a.book == ui.books.mine }) }

    val sum = Amounts.parse(owed, c)
    val body = body(percent, kind, next, months.takeIf { byTerm }, Amounts.parse(payment, c).takeIf { !byTerm }, Amounts.parse(total, c))
    // A credit card has no term and no payment of its own.
    val blank = before == null && months.isBlank() && payment.isBlank()
    Sheet(onClose, a.name.ifEmpty { w.newLoan }) {
        Input(name, { name = it }, w.name)
        Input(owed, { owed = it }, w.owedNow, number = true, suffix = c.sign)
        Quiet(w.owedNowHint)
        Input(percent, { percent = it }, w.percentAYear, number = true, suffix = "%")
        Tiles(listOf(LoanKind.ANNUITY to w.annuity, LoanKind.EQUAL_PARTS to w.equalParts), 2) { (k, text), m ->
            Choice(text, k == kind, { kind = k }, m)
        }
        Tiles(listOf(true to w.knowTerm, false to w.knowPayment), 2) { (k, text), m -> Choice(text, k == byTerm, { byTerm = k }, m) }
        if (byTerm) {
            Input(months, { months = it.filter(Char::isDigit).take(3) }, w.monthsLeft, number = true)
        } else {
            val what = if (kind == LoanKind.ANNUITY) w.monthlyPayment else w.monthlyPart
            Input(payment, { payment = it }, what, number = true, suffix = c.sign)
        }
        if (blank) Quiet(w.cardHint)
        SmallButton("${w.nextPayment}: ${w.day(next)}", { picking = true }, Modifier.fillMaxWidth())
        Quiet(w.payFrom)
        Tiles(from, 2) { (s, name), m -> Choice(name, s == source, { source = s }, m) }
        Input(total, { total = it }, "${w.totalAtFirst} (${w.optional.lowercase()})", number = true, suffix = c.sign)
        if (!isNew) PicturePick(a.book, a.id)
        BigButton(w.saveChange, {
            ui.model.saveLoan(a.copy(name = name), sum!!, body, source)
            if (body != null) ui.host.allowReminders()
            onClose()
        }, enabled = name.isNotBlank() && sum != null && (body != null || blank))
        if (!isNew) {
            SmallButton(if (a.closed) w.reopenAccount else w.closeAccount, {
                if (a.closed) ui.model.store.save(a.copy(closed = false)) else ui.model.closeLoan(a)
                onClose()
            }, Modifier.fillMaxWidth())
        }
    }
    if (picking) {
        DayPicker(next, { picking = false }) {
            next = it
            picking = false
        }
    }
}

private fun body(percent: String, kind: LoanKind, next: String, months: String?, payment: Long?, total: Long?): LoanBody? {
    val rate = Keypad.number(percent.ifBlank { "0" })?.takeIf { it.signum() >= 0 } ?: return null
    val term = months?.toIntOrNull()?.takeIf { it in 1..Loan.MOST_MONTHS }
    if (term == null && payment == null) return null
    return LoanBody(rate.stripTrailingZeros().toPlainString(), Loans.word(kind), next, term, payment, total)
}
