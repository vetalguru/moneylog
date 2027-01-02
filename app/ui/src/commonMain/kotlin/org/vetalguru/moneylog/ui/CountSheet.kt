package org.vetalguru.moneylog.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.time.LocalDate
import kotlin.math.abs
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.core.BondOffer
import org.vetalguru.moneylog.core.Coupon
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.DepositOffer
import org.vetalguru.moneylog.core.LoanKind
import org.vetalguru.moneylog.core.LoanOffer
import org.vetalguru.moneylog.core.Payout
import org.vetalguru.moneylog.screens.Count
import org.vetalguru.moneylog.screens.Words

/** Tries a loan, a deposit or bonds. Nothing here is written into the books. */
@Composable
internal fun CountSheet(what: Count) {
    val ui = LocalUi.current
    val w = ui.words
    Sheet({ ui.counting = null }, w.count.calculators) {
        Quiet(w.count.calculatorsText)
        val all = listOf(Count.LOAN to w.count.loanWord, Count.DEPOSIT to w.count.depositWord, Count.BONDS to w.type(AccountType.BOND))
        Tiles(all, 3) { (x, name), m ->
            Choice(name, x == what, { ui.counting = x }, m)
        }
        when (what) {
            Count.LOAN -> CountLoan()
            Count.DEPOSIT -> CountDeposit()
            Count.BONDS -> CountBonds()
        }
        Quiet(w.count.countDays)
    }
}

@Composable
private fun Money(chosen: Currency, onChoose: (Currency) -> Unit) {
    Tiles(listOf(Currency.UAH, Currency.USD, Currency.EUR), 3) { c, m -> Choice(c.sign, c == chosen, { onChoose(c) }, m) }
}

private fun Words.rate(percent: BigDecimal?): String = percent?.let { "${plain(it)}%" } ?: "?"
private fun Words.plain(percent: BigDecimal): String = number(percent.toPlainString().replace('.', ',').replace('-', '\u2212'))

@Composable
private fun CountLoan() {
    val ui = LocalUi.current
    val w = ui.words
    val d = ui.loanDraft
    val sign = d.currency.sign
    Money(d.currency) { ui.loanDraft = d.copy(currency = it) }
    Input(d.sum, { ui.loanDraft = d.copy(sum = it) }, w.count.loanSum, number = true, suffix = sign)
    Input(d.percent, { ui.loanDraft = d.copy(percent = it) }, w.percentAYear, number = true, suffix = "%")
    Input(d.months, { ui.loanDraft = d.copy(months = it.digits()) }, w.count.inMonths, number = true)
    Tiles(listOf(LoanKind.ANNUITY to w.annuity, LoanKind.EQUAL_PARTS to w.equalParts), 2) { (k, text), m ->
        Choice(text, k == d.kind, { ui.loanDraft = d.copy(kind = k) }, m)
    }
    Input(d.fee, { ui.loanDraft = d.copy(fee = it) }, w.count.feeAtOnce, number = true, suffix = "%", placeholder = "0")
    Input(d.monthlyFee, { ui.loanDraft = d.copy(monthlyFee = it) }, w.count.feeMonthly, number = true, suffix = "%", placeholder = "0")
    Input(d.insurance, { ui.loanDraft = d.copy(insurance = it) }, w.count.insuranceYearly, number = true, suffix = sign, placeholder = "0")
    val o = remember(d) { d.offer(LocalDate.now()) } ?: return
    LoanResult(o, d.currency)
}

@Composable
private fun LoanResult(o: LoanOffer, c: Currency) {
    val w = LocalUi.current.words
    val first = o.payments.first().sum + o.eachMonth
    val last = o.payments.last().sum + o.eachMonth
    val payment = w.money(first, c)
    Result(if (o.kind == LoanKind.ANNUITY) w.count.monthlyIs(payment) else w.count.monthlyFalls(payment, w.money(last, c))) {
        val fees = o.cost - o.interest
        Line(w.count.overpay, w.money(o.cost, c), below = if (fees > 0) w.count.feesOfIt(w.money(fees, c)) else null)
        Line(w.count.payBack, w.money(o.total, c))
        Line(w.count.realRate, w.rate(o.yearly))
        Quiet(w.count.realRateText)
        Unfolded(w.allPayments) {
            if (o.atOnce > 0) Line(w.today, w.money(o.atOnce, c))
            o.payments.forEachIndexed { i, x ->
                Line(w.day(x.date.toString()), w.money(o.toPay(i + 1), c), below = w.leftAfter(w.money(x.left, c)))
            }
        }
    }
}

@Composable
private fun CountDeposit() {
    val ui = LocalUi.current
    val w = ui.words
    val d = ui.depositDraft
    val sign = d.currency.sign
    Money(d.currency) { ui.depositDraft = d.copy(currency = it) }
    Input(d.sum, { ui.depositDraft = d.copy(sum = it) }, w.count.putSum, number = true, suffix = sign)
    Input(d.percent, { ui.depositDraft = d.copy(percent = it) }, w.percentAYear, number = true, suffix = "%")
    Input(d.months, { ui.depositDraft = d.copy(months = it.digits()) }, w.count.inMonths, number = true)
    Quiet(w.count.interestGoes)
    val ways = listOf(Payout.AT_END to w.atTheEnd, Payout.MONTHLY to w.count.payoutMonthly, Payout.ADDED to w.count.payoutAdded)
    Tiles(ways, 1) { (x, name), m -> Choice(name, x == d.payout, { ui.depositDraft = d.copy(payout = x) }, m) }
    Input(d.topUp, { ui.depositDraft = d.copy(topUp = it) }, w.count.topUpMonthly, number = true, suffix = sign, placeholder = "0")
    Input(d.tax, { ui.depositDraft = d.copy(tax = it) }, w.taxPercent, number = true, suffix = "%", placeholder = "0")
    Quiet(w.count.bankTaxText)
    val o = remember(d) { d.offer(LocalDate.now()) } ?: return
    DepositResult(o, d.currency)
}

@Composable
private fun DepositResult(o: DepositOffer, c: Currency) {
    val w = LocalUi.current.words
    Result(w.count.onHand(w.day(o.end.toString()), w.money(o.total, c))) {
        if (o.payout == Payout.MONTHLY && o.months > 1) Quiet(w.count.monthlyAbout(w.money(o.payments[1].net, c)))
        if (o.topUp > 0) Line(w.count.ownMoney, w.money(o.put, c))
        Line(w.count.afterTax, w.money(o.net, c), below = if (o.taxed > 0) w.count.taxOfIt(w.money(o.taxed, c)) else null)
        Line(w.count.yieldAfterTax, w.rate(o.yearly))
        if (o.payments.size > 1) {
            Unfolded(w.allPayments) {
                for (x in o.payments) Line(w.day(x.date.toString()), w.money(x.net, c), below = w.count.holds(w.money(x.balance, c)))
            }
        }
    }
}

@Composable
private fun CountBonds() {
    val ui = LocalUi.current
    val w = ui.words
    val d = ui.bondDraft
    val sign = d.currency.sign
    Tiles(listOf(true to w.count.stateBonds, false to w.count.otherBonds), 2) { (x, name), m ->
        Choice(name, x == d.ofState, { ui.bondDraft = d.copy(ofState = x) }, m)
    }
    Quiet(if (d.ofState) w.count.stateBondsText else w.count.otherBondsText)
    Money(d.currency) { ui.bondDraft = d.copy(currency = it) }
    Input(d.price, { ui.bondDraft = d.copy(price = it) }, w.count.bondPrice, number = true, suffix = sign)
    Input(d.count, { ui.bondDraft = d.copy(count = it.digits(6)) }, w.count.howMany, number = true)
    Input(d.face, { ui.bondDraft = d.copy(face = it) }, w.count.faceValue, number = true, suffix = sign)
    val kinds = listOf(
        Coupon.HALF_YEAR to w.halfYear,
        Coupon.QUARTER to w.quarter,
        Coupon.YEAR to w.year,
        Coupon.NONE to w.count.noCoupon,
    )
    Quiet(w.howOften)
    Tiles(kinds, 2) { (x, name), m -> Choice(name, x == d.coupon, { ui.bondDraft = d.copy(coupon = x) }, m) }
    if (d.coupon != Coupon.NONE) {
        Input(d.percent, { ui.bondDraft = d.copy(percent = it) }, w.count.couponRate, number = true, suffix = "%")
    }
    val today = LocalDate.now()
    Day(w.count.boughtOn, d.bought ?: today) { ui.bondDraft = d.copy(bought = it) }
    Day(w.count.repaidOn, d.end, years = yearsAhead()) { ui.bondDraft = d.copy(end = it) }
    Input(d.fee, { ui.bondDraft = d.copy(fee = it) }, w.count.brokerFee, number = true, suffix = sign, placeholder = "0")
    val o = remember(d, today) { d.offer(today) } ?: return
    BondResult(o, d.currency)
}

@Composable
private fun BondResult(o: BondOffer, c: Currency) {
    val w = LocalUi.current.words
    Result(w.count.earned(w.money(abs(o.gain), c), loss = o.gain < 0)) {
        val inside = o.accrued * o.count
        Line(w.count.payNowSum, w.money(o.paid, c), below = if (inside > 0) w.count.accruedInside(w.money(inside, c)) else null)
        Line(w.count.comesBack, w.money(o.total, c))
        Line(w.count.yieldToEnd, w.rate(o.yearly), below = w.count.simpleYield(w.plain(o.simple)))
        Quiet(w.count.yieldText)
        if (o.flows.size > 1) {
            Unfolded(w.allPayments) {
                for (x in o.flows) Line(w.day(x.date.toString()), w.money(x.sum, c))
            }
        }
    }
}

/** What came out, set apart from what was typed. */
@Composable
private fun Result(main: String, content: @Composable () -> Unit) {
    Card(color = LocalPalette.current.background) {
        Text(main, fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun Unfolded(name: String, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    SmallButton(name, { open = !open }, Modifier.fillMaxWidth())
    if (open) content()
}

private fun String.digits(most: Int = 3) = filter(Char::isDigit).take(most)
