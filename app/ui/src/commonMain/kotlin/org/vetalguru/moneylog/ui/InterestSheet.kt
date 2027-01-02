package org.vetalguru.moneylog.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import java.math.BigDecimal
import java.time.LocalDate
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.screens.Interest
import org.vetalguru.moneylog.screens.Keypad

/** What a deposit or bonds bring becomes planned payments. */
@Composable
fun InterestSheet(a: Account, onClose: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    var percent by remember { mutableStateOf("") }
    var tax by remember { mutableStateOf(Interest.usualTax(a)) }
    var every by remember { mutableStateOf(Every.MONTH) }
    var start by remember { mutableStateOf(LocalDate.now()) }
    var end by remember { mutableStateOf(LocalDate.now().plusYears(1)) }
    val targets = remember { Interest.targets(ui.books, a) }
    var target by remember { mutableStateOf(targets.first().id) }
    var back by remember { mutableStateOf(true) }
    val interest =
        Interest(a, Keypad.number(percent) ?: BigDecimal.ZERO, Keypad.number(tax) ?: BigDecimal.ZERO, every, start, end, target, back)
    val payment = if (interest.isReady) interest.payment(ui.books) else 0
    Sheet(onClose, a.name) {
        Input(percent, { percent = it }, w.percentAYear, number = true, suffix = "%")
        Input(tax, { tax = it }, w.taxPercent, number = true, suffix = "%")
        Day(w.startDay, start) { start = it }
        Day(w.endDay, end) { end = it }
        Quiet(w.howOften)
        Tiles(listOf(Every.MONTH, Every.QUARTER, Every.HALF_YEAR, Every.YEAR, Every.ONCE), 2) { x, m ->
            Choice(if (x == Every.ONCE) w.atTheEnd else w.every(x).replaceFirstChar { it.uppercase() }, x == every, { every = x }, m)
        }
        Quiet(w.paidTo)
        Tiles(targets, 2) { t, m -> Choice(t.name, t.id == target, { target = t.id }, m) }
        if (target != a.id) Choice(w.returnMoney, back, { back = !back }, Modifier.fillMaxWidth())
        if (payment > 0) Heading(w.eachPayment(w.money(payment, a.currency)))
        BigButton(w.schedule, {
            ui.took(w.scheduled, ui.model.coming.plan(interest))
            ui.host.allowReminders()
            onClose()
        }, enabled = payment > 0)
    }
}

/** A day to be picked; none yet when [date] is null. [years] can be gone to at once; no day after [last]. */
@Composable
internal fun Day(name: String, date: LocalDate?, years: IntRange? = null, last: LocalDate? = null, onPick: (LocalDate) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Quiet(name)
        Spacer(Modifier.weight(1f))
        if (date == null) {
            SmallButton(LocalUi.current.words.count.pickDay, { picking = true })
        } else {
            DayButton(date.toString()) { picking = true }
        }
    }
    if (picking) {
        DayPicker((date ?: LocalDate.now()).toString(), { picking = false }, years = years, last = last) {
            onPick(LocalDate.parse(it))
            picking = false
        }
    }
}
