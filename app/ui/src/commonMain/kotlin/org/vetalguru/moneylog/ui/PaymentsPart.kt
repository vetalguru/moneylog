package org.vetalguru.moneylog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.Planned
import org.vetalguru.moneylog.screens.Forecast
import org.vetalguru.moneylog.screens.ForecastLine
import org.vetalguru.moneylog.screens.Mode
import org.vetalguru.moneylog.screens.Payment
import org.vetalguru.moneylog.screens.Words

/** Payments that wait for a word, over the list of operations. */
@Composable
fun PaymentsBanner() {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val due = remember(ui.books, LocalDate.now()) { ui.model.coming.due }
    if (due.isEmpty()) return
    Card(Modifier.clickable(role = Role.Button) { ui.goPayments() }, color = p.sharedSoft) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ui.words.due(due.size), Modifier.weight(1f), color = p.sharedText, fontWeight = FontWeight.SemiBold)
            LineIcon("forward", p.sharedText)
        }
    }
}

/** What is to come, and whether the money lasts. */
@Composable
internal fun PaymentsPart(shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val f = remember(ui.books, shared, LocalDate.now()) { ui.model.coming.forecast(shared) }
    if (f.lines.isNotEmpty() || f.perDay > 0) Lowest(f)
    val today = LocalDate.now()
    val (due, later) = f.lines.partition { it.payment.isDue(today) }
    if (due.isNotEmpty()) Card { for (l in due) DueRow(l) }
    if (later.isNotEmpty()) Card { for (l in later) PaymentRow(l) }
    if (f.lines.isEmpty()) {
        Card {
            Heading(w.noPayments)
            Quiet(w.noPaymentsText)
            BigButton(w.entry, { ui.go(Tab.ENTRY) })
        }
    }
}

@Composable
private fun Lowest(f: Forecast) {
    val w = LocalUi.current.words
    val (day, sum) = f.lowest
    val on = w.nearDay(day.toString())
    val short = sum < 0
    Title(
        if (short) w.forecastShort(on, w.money(-sum / WHOLE * WHOLE)) else w.forecastLow(on, w.money(sum / WHOLE * WHOLE)),
        color = if (short) LocalPalette.current.bad else LocalPalette.current.ink,
    )
    val perDay = f.perDay / WHOLE * WHOLE
    Quiet(if (perDay == 0L) w.forecastPlain(w.money(f.now)) else w.forecastFrom(w.money(f.now), w.money(perDay)))
}

private const val WHOLE = 100L

private fun title(x: Payment, ui: Ui) = ui.model.coming.title(x, ui.words)

private fun sum(x: Payment, ui: Ui): String {
    val e = ui.model.coming.payments.entry(x)
    val money = ui.words.money(x.planned.body.amount, e.currency(ui.books))
    return if (e.mode == Mode.INCOME) "+$money" else money
}

private fun details(l: ForecastLine, w: Words): String {
    val every = l.payment.planned.body.every
    return listOf(
        w.nearDay(l.payment.date.toString()),
        if (every == Every.ONCE) "" else w.every(every),
        if (l.change == null) w.sumUnknown else w.leftAfter(w.money(l.left / WHOLE * WHOLE)),
    ).filter { it.isNotEmpty() }.joinToString(", ")
}

@Composable
private fun PaymentRow(l: ForecastLine) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { ui.payment = l.payment }
            .padding(vertical = 4.dp),
    ) {
        Line(
            title(l.payment, ui),
            sum(l.payment, ui),
            below = details(l, ui.words),
            rightColor = if (l.left < 0) p.bad else p.ink,
        )
    }
}

/** One that waits: a tap opens it with its sum, to be confirmed or changed. */
@Composable
private fun DueRow(l: ForecastLine) {
    val ui = LocalUi.current
    val w = ui.words
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PaymentRow(l)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(w.payNow, {
                ui.payment = l.payment
                ui.paying = true
            }, Modifier.weight(1f), color = LocalPalette.current.ink, textColor = LocalPalette.current.onInk)
            SmallButton(w.notNeeded, { ui.took(w.setAside, ui.model.coming.skip(l.payment)) }, Modifier.weight(1f))
        }
    }
}

/** Everything that can be done with a planned payment. */
@Composable
fun PaymentSheet(x: Payment) {
    val ui = LocalUi.current
    val w = ui.words
    val close = {
        ui.payment = null
        ui.paying = false
    }
    var entry by remember(x) { mutableStateOf(ui.model.coming.entry(x)) }
    var changing by remember(x) { mutableStateOf(false) }
    when {
        // The planned sum is filled in; the first digit starts another one.
        ui.paying -> EntryDialog(entry, { entry = it }, { if (ui.pay(x, entry)) close() }, close) {
            Recorded(x, close)
            SmallButton(w.close, close, Modifier.fillMaxWidth())
        }

        changing -> EntryDialog(entry, { entry = it }, { if (ui.model.coming.replan(x.planned, entry)) close() }, close, w.saveChange) {
            SmallButton(w.close, close, Modifier.fillMaxWidth())
        }

        else -> Sheet(close, title(x, ui)) {
            val every = x.planned.body.every
            val repeat = if (every == Every.ONCE) "" else ", " + w.every(every)
            Line(sum(x, ui), "", below = w.nearDay(x.date.toString()) + repeat)
            BigButton(w.payNow, { ui.paying = true })
            Recorded(x, close)
            SmallButton(w.skipOnce, {
                ui.took(w.setAside, ui.model.coming.skip(x))
                close()
            }, Modifier.fillMaxWidth())
            SmallButton(w.changePlan, {
                entry = ui.model.coming.payments.template(x.planned)
                changing = true
            }, Modifier.fillMaxWidth())
            if (every != Every.ONCE) LastTime(x.planned, close)
            if (ui.host.isPhone) RemindBefore(x.planned)
            SmallButton(w.deletePlan, {
                ui.model.store.delete(x.planned)
                ui.took(w.deleted) { ui.model.store.save(x.planned) }
                close()
            }, Modifier.fillMaxWidth(), textColor = LocalPalette.current.bad)
        }
    }
}

/** It may be recorded already, from a bank's statement: then it is not recorded again. */
@Composable
private fun Recorded(x: Payment, close: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val found = remember(ui.books, x) { ui.model.coming.recorded(x) }
    if (found.isEmpty()) return
    Quiet(w.maybeRecorded)
    for (r in found) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("${name(r, w)}, ${sum(r, w)}", fontWeight = FontWeight.SemiBold)
                Quiet(w.nearDay(r.date))
            }
            SmallButton(w.thisOne, {
                ui.took(w.joined, ui.model.coming.skip(x))
                close()
            })
        }
    }
}

/** How many days before it the phone reminds. */
@Composable
private fun RemindBefore(p: Planned) {
    val ui = LocalUi.current
    val w = ui.words
    // The sheet holds the payment as it was opened.
    var days by remember { mutableStateOf(p.body.remind) }
    Quiet(w.remindBefore)
    Tiles(BEFORE, 4) { n, m ->
        Choice(if (n == 0) w.onTheDay else w.daysBefore(n), n == days, {
            days = n
            ui.model.coming.remind(ui.books.planned.first { it.id == p.id }, n)
            ui.payment = ui.model.coming.payments.next.find { it.planned.id == p.id }
        }, m)
    }
}

private val BEFORE = listOf(0, 1, 3, 7)

/** The day after which a repeating payment comes no more. */
@Composable
private fun LastTime(x: Planned, close: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    var picking by remember { mutableStateOf(false) }
    val last = x.body.last
    SmallButton(w.lastTime(last?.let { w.day(it) } ?: w.noEnd.lowercase()), { picking = true }, Modifier.fillMaxWidth())
    if (picking) {
        DayPicker(last ?: LocalDate.now().plusYears(1).toString(), { picking = false }) {
            ui.model.coming.until(x, it)
            close()
        }
    }
}
