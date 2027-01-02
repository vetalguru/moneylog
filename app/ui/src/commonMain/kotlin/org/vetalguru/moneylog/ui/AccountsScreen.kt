package org.vetalguru.moneylog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.LocalDate
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.TxType
import org.vetalguru.moneylog.screens.Accounts
import org.vetalguru.moneylog.screens.Count
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.Interest
import org.vetalguru.moneylog.screens.Keypad
import org.vetalguru.moneylog.screens.RateOn
import org.vetalguru.moneylog.screens.Rates
import org.vetalguru.moneylog.screens.ReadyAccount

@Composable
fun AccountsScreen(modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    var open: Account? by remember { mutableStateOf(null) }
    Page(modifier) {
        ScreenTitle(w.accounts)
        if (ui.books.operations.none { it.type == TxType.OPENING }) {
            Card(color = p.mineSoft) {
                Heading(w.fillBalances, color = p.mineText)
                Quiet(w.fillBalancesText, color = p.ink)
            }
        }
        for ((book, name, tone) in listOf(Triple(ui.books.mine, w.mine, p.mineText), Triple(ui.books.family, w.shared, p.sharedText))) {
            if (book != null) BookCard(book, name, tone) { open = it }
        }
        RatesCard()
        SmallButton(w.count.calculators, { ui.counting = Count.DEPOSIT }, Modifier.fillMaxWidth())
        val closed = ui.books.accounts.filter { it.closed }
        if (closed.isNotEmpty()) {
            Card {
                Heading(w.closedAccounts, color = p.mute)
                for (a in closed) AccountLine(a) { open = a }
            }
        }
        var help by remember { mutableStateOf(false) }
        if (help) AboutAccounts() else SmallButton(w.guide, { help = true })
    }
    open?.let { AccountSheet(it) { open = null } }
}

@Composable
internal fun BookCard(book: String, name: String, tone: Color, more: Boolean = true, onOpen: (Account) -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    Card {
        Heading(name, color = tone)
        val open = ui.books.accounts.filter { it.book == book && !it.closed }
        if (open.any { it.currency != Currency.BASE && ui.books.balance(it) != 0L }) {
            val (sum, unknown) = remember(ui.books) { Rates(ui.books).total(open) }
            val without = if (unknown.isEmpty()) "" else ", " + w.withoutRate(unknown.joinToString(", ") { it.sign })
            Text(w.allTogether(w.money(sum / WHOLE * WHOLE)) + without, fontWeight = FontWeight.Bold)
        }
        Quiet(Accounts.totals(ui.books, book).joinToString(" · ") { (c, sum) -> w.money(sum, c) })
        val list = ui.books.accounts.filter { it.book == book && !it.closed }
        for (a in list) AccountLine(a) { onOpen(a) }
        // The guide offers ready ones instead.
        if (more) {
            SmallButton(w.newAccount, {
                onOpen(ui.model.guide.make(ReadyAccount("", AccountType.CARD), book))
            })
        }
    }
}

/** What foreign money is worth. A tap types a rate by hand. */
@Composable
internal fun RatesCard() {
    val ui = LocalUi.current
    val w = ui.words
    val foreign = ui.books.accounts.filter { !it.closed && it.currency != Currency.BASE }.map { it.currency }.distinct().sorted()
    if (foreign.isEmpty()) return
    var typing: Currency? by remember { mutableStateOf(null) }
    val rates = remember(ui.books) { Rates(ui.books) }
    Card {
        Heading(w.rates)
        for (c in foreign) {
            val known = rates.of(c)
            Line(
                "1 ${c.name}",
                known?.let { w.money(Rate(c, it.rate).valueOf(UNIT.movePointRight(c.digits).toLong())) } ?: w.rateUnknown,
                Modifier.clickable(role = Role.Button) { typing = c }.padding(vertical = 4.dp),
                below = known?.let { w.nearDay(it.date) },
            )
        }
        if (ui.ratesOn) {
            RatesState()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton(w.ratesNow, { ui.model.rates.refresh() }, Modifier.weight(1f))
                SmallButton(w.nbuStop, { ui.model.rates.on = false }, Modifier.weight(1f))
            }
        } else {
            Quiet(w.nbuText)
            SmallButton(w.nbuStart, { ui.model.rates.on = true })
        }
    }
    typing?.let { c ->
        var rate by remember(c) { mutableStateOf(Accounts.lastRate(ui.books, c)) }
        val number = Keypad.number(rate)?.takeIf { it.signum() > 0 }
        val save = {
            if (number != null) {
                Rates.set(ui.model.store, c, RateOn(number, LocalDate.now().toString()))
                typing = null
            }
        }
        Sheet({ typing = null }, "1 ${c.name}") {
            Input(rate, { rate = it }, w.rateNow, number = true, suffix = "₴", onDone = save)
            BigButton(w.done, save, enabled = number != null)
        }
    }
}

/** When the rates came, or why they did not. */
@Composable
private fun RatesState() {
    val ui = LocalUi.current
    val w = ui.words
    val bad = LocalPalette.current.bad
    for (x in ui.rateProblems) Quiet(w.rateProblem(x), color = bad)
    val absent = ui.model.rates.notTraded
    if (absent.isNotEmpty()) Quiet(w.notTraded(absent.joinToString(", ") { it.name }), color = bad)
    ui.ratesLast?.let { Quiet(w.ratesFrom(clock(it * MS, w))) }
}

private const val MS = 1000L
private const val WHOLE = 100L
private val UNIT = BigDecimal.ONE

@Composable
private fun AccountLine(a: Account, onOpen: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val check = remember(ui.books, ui.bank) { ui.model.check(a)?.takeIf { it.afterSorting != 0L } }
    Line(
        a.name,
        w.money(ui.books.balance(a), a.currency),
        Modifier.clickable(role = Role.Button, onClick = onOpen).padding(vertical = 6.dp),
        below = listOfNotNull(
            w.type(a.type).takeIf { it != a.name },
            w.sumNotSet.takeIf { ui.guide != null && !Accounts.isOpened(ui.books, a.id) },
            check?.let { w.check.differs(w.money(kotlin.math.abs(it.afterSorting), a.currency)) },
        ).joinToString(", ").ifEmpty { null },
    )
}

/** An account's name and kind, and what it holds now. */
@Composable
internal fun AccountSheet(a: Account, onClose: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val before = ui.books.balance(a)
    val used = remember { Accounts.inUse(ui.books, a.id) }
    var name by remember { mutableStateOf(a.name) }
    var type by remember { mutableStateOf(a.type) }
    var currency by remember { mutableStateOf(a.currency) }
    var balance by remember { mutableStateOf(if (used) signed(before, a.currency) else "") }
    var rate by remember { mutableStateOf(Accounts.lastRate(ui.books, a.currency)) }
    val counted = if (balance.isBlank()) before else parseSigned(balance, currency)
    val known = if (currency == Currency.BASE) Rate.BASE else Keypad.number(rate)?.takeIf { it.signum() > 0 }?.let { Rate(currency, it) }
    val counts = counted != null && counted != before
    val opened = remember { Accounts.isOpened(ui.books, a.id) }
    val again = remember { Accounts.canStartOver(ui.books, a.id) }
    var over by remember { mutableStateOf(Accounts.startsWrong(ui.books, a.id)) }
    var interest by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    if (interest) return InterestSheet(a, onClose)
    if (checking) return CheckSheet(a, onClose)
    // A debt is typed as what is owed, with its terms.
    if (type == AccountType.LOAN) return LoanSheet(a.copy(name = name, type = type, currency = currency), onClose)
    Sheet(onClose, a.name.ifEmpty { w.newAccount }) {
        Input(name, { name = it }, w.name)
        Quiet(w.kind)
        Tiles(AccountType.entries.filter { !used || it != AccountType.LOAN }, 3) { t, m -> Choice(w.type(t), t == type, { type = t }, m) }
        Quiet(w.about(type))
        if (!used) {
            Quiet(w.currency)
            Tiles(Currency.entries, 4) { c, m ->
                Choice(if (c.sign == c.name) c.name else "${c.name} ${c.sign}", c == currency, {
                    currency = c
                    rate = Accounts.lastRate(ui.books, c)
                    if (c.isCoin) type = AccountType.CRYPTO
                    ui.model.rates.want(c)
                }, m)
            }
        }
        Input(balance, { balance = it }, w.balanceNow, number = true, suffix = currency.sign)
        Quiet(
            if (!used) {
                w.startHint
            } else if (opened) {
                if (counts && again && over) w.startWrongHint else w.balanceHint
            } else {
                w.openingHint
            },
        )
        if (counts && again) {
            Tiles(listOf(false to w.notRecorded, true to w.startWrong), 2) { (k, text), m -> Choice(text, k == over, { over = k }, m) }
        }
        if (currency != Currency.BASE && counts) {
            // A rate that has just come from the market fills an empty field.
            val came = Accounts.lastRate(ui.books, currency)
            LaunchedEffect(came) { if (rate.isEmpty()) rate = came }
            Input(rate, { rate = it }, w.rate, number = true, suffix = "₴")
            if (rate.isEmpty() && !ui.ratesOn) {
                Quiet(w.nbuText)
                SmallButton(w.nbuStart, {
                    ui.model.rates.on = true
                    ui.model.rates.want(currency)
                })
            }
        }
        BigButton(w.saveChange, {
            val saved = a.copy(name = name, type = type, currency = currency)
            ui.model.store.save(saved)
            val today = LocalDate.now().toString()
            if (counts && again && over) {
                Accounts.startOver(ui.model.store, saved, counted!!, known!!, today)
            } else if (counts) {
                Accounts.count(ui.model.store, saved, counted!!, known!!, today)
            }
            onClose()
        }, enabled = name.isNotBlank() && counted != null && (!counts || known != null))
        if (ui.model.check(a) != null || ui.bank.links.any { it.account == a.id }) SmallButton(w.check.compare, { checking = true })
        if (Interest.fits(a) && before > 0) SmallButton(w.planInterest, { interest = true })
        if (ui.books.account(a.id) != null) {
            SmallButton(if (a.closed) w.reopenAccount else w.closeAccount, {
                ui.model.store.save(a.copy(closed = !a.closed))
                onClose()
            })
        }
    }
}

// A card can be in debt, so unlike a purchase a balance may be below zero.
private fun signed(minor: Long, c: Currency) = Entry.typed(minor, c)

private fun parseSigned(text: String, c: Currency): Long? {
    val t = text.trim().replace('−', '-')
    if (Keypad.number(t.filterNot { it.isWhitespace() || it == '\u00A0' })?.signum() == 0) return 0
    return if (t.startsWith("-")) Amounts.parse(t.drop(1), c)?.let { -it } else Amounts.parse(t, c)
}
