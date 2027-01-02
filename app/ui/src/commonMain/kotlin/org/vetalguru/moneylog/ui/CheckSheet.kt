package org.vetalguru.moneylog.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.abs
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.screens.BankCheck
import org.vetalguru.moneylog.screens.Difference
import org.vetalguru.moneylog.screens.Why

private const val SHOWN = 8

/** An account here and the same one at the bank: whether they agree, and if not, what it comes from. It changes nothing. */
@Composable
internal fun CheckSheet(a: Account, onClose: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val c = w.check
    val check = remember(ui.books, ui.bank) { ui.model.check(a) }
    Sheet(onClose, a.name) {
        if (check == null) {
            Quiet(c.noBalance)
            return@Sheet
        }
        Line(c.here, w.money(check.books, a.currency))
        Line(c.there(w.day(check.day.toString())), w.money(check.bank, a.currency))
        if (check.by == 0L) {
            Heading(c.agrees, color = LocalPalette.current.mineText)
        } else {
            Heading(c.by(w.money(abs(check.by), a.currency), more = check.by > 0))
            check.since?.let { Quiet(c.since(w.day(it.toString()))) }
        }
        if (check.limit > 0) Quiet(c.lent(w.money(check.limit, a.currency)))
        for (why in Why.entries) Reasons(a, check, why)
        if (check.held > 0) Quiet(c.held(check.held))
        check.from?.let { Quiet(c.from(w.day(it.toString()))) }
        if (check.of(Why.WAITING).isNotEmpty()) {
            BigButton(c.sort, {
                onClose()
                ui.go(Tab.OPERATIONS)
                ui.sorting = true
            })
        }
    }
}

@Composable
private fun Reasons(a: Account, check: BankCheck, why: Why) {
    val ui = LocalUi.current
    val w = ui.words
    val all = check.of(why)
    if (all.isEmpty()) return
    val sum = all.sumOf { it.sum }
    Line(w.check.why(why), (if (sum > 0) "+" else "") + w.money(sum, a.currency), below = w.check.hint(why))
    for (d in all.asReversed().take(SHOWN)) Reason(a, d)
    if (all.size > SHOWN) Quiet(w.check.andMore(all.size - SHOWN))
}

/** One line of the bank's or one operation, with its own sum. */
@Composable
private fun Reason(a: Account, d: Difference) {
    val w = LocalUi.current.words
    val line = d.line
    val own = line?.amount ?: d.sum
    val day = w.day(d.date.toString())
    fun money(sum: Long) = w.money(sum, a.currency)
    val text = when {
        d.why == Why.SUM && line != null -> "$day, ${w.check.other(money(line.amount), money(line.amount + d.sum))}"

        d.why == Why.START || d.why == Why.JAR || d.why == Why.GAP -> day

        else -> listOf(day, d.operation?.let { name(it, w) } ?: line?.description.orEmpty(), money(own))
            .filter { it.isNotEmpty() }.joinToString(", ")
    }
    Quiet(text)
}
