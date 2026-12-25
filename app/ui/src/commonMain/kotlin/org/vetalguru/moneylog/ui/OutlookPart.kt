package org.vetalguru.moneylog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.Outlook
import org.vetalguru.moneylog.screens.OutlookPoint
import org.vetalguru.moneylog.screens.Trust
import org.vetalguru.moneylog.screens.WealthPoint

private const val WHOLE = 100L
private const val YEAR = 12
private const val HALF = 6
private const val PAST = 6
private const val TOP = 6

/** What there will be if nothing changes, why, and what a change would do. */
@Composable
internal fun OutlookPart(shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val today = LocalDate.now()
    val o = remember(ui.books, shared, today) { ui.model.coming.outlook(shared) }
    if (o.trust == Trust.NONE && o.movers.isEmpty() && o.income == 0L) {
        Card {
            Heading(w.outlook)
            Quiet(w.outlookNone)
        }
        return
    }
    Ahead(o, shared)
    WhereFrom(o)
    WhatIfLess(o, shared)
}

private fun org.vetalguru.moneylog.screens.Words.whole(sum: Long) = money(sum / WHOLE * WHOLE)

@Composable
private fun Ahead(o: Outlook, shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val tone = if (shared) p.sharedText else p.mineText
    var months by remember { mutableStateOf(YEAR) }
    val at = o.after(months)
    Card {
        Quiet(w.asItGoes)
        Text(w.willBe(w.day(at.day.toString()), w.whole(at.sum)), fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
        Quiet(w.between(w.whole(at.low), w.whole(at.high)))
        Tiles(listOf(1 to w.oneMonth, HALF to w.halfYear, YEAR to w.year), 3) { (n, name), m ->
            Choice(name, n == months, { months = n }, m)
        }
        val past = remember(o) { ui.model.coming.charts(shared).wealth.dropLast(1).takeLast(PAST) }
        AheadChart(past, o, months, tone)
        if (o.byLimits != null) {
            Quiet("${w.withLimits}: ${w.whole(o.byLimits!![months].sum)}")
        }
        when (o.trust) {
            Trust.NONE, Trust.ROUGH -> Quiet(w.outlookRough, color = p.bad)
            Trust.FAIR -> Quiet(w.outlookFair)
            Trust.GOOD -> Unit
        }
        o.runsOut?.let { Text(w.runsOut(w.day(it.day.toString())), color = p.bad, fontWeight = FontWeight.SemiBold) }
    }
}

/** What was is one line, what is likely is dashes in a band, and the limits are a thinner line. */
@Composable
private fun AheadChart(past: List<WealthPoint>, o: Outlook, months: Int, tone: Color) {
    val p = LocalPalette.current
    val w = LocalUi.current.words
    val ahead = o.line.take(months + 1)
    val limits = o.byLimits?.take(months + 1)
    val all = past.map { it.sum } + ahead.flatMap { listOf(it.low, it.high) } + limits.orEmpty().map { it.sum }
    val max = maxOf(all.max(), 1)
    val min = minOf(all.min(), 0)
    val last = past.size + ahead.size - 1
    Canvas(Modifier.fillMaxWidth().height(150.dp).padding(vertical = 6.dp)) {
        fun at(i: Int, sum: Long) = Offset(size.width * i / last, size.height * (1 - (sum - min).toFloat() / (max - min)))
        drawLine(p.line, at(0, 0), at(last, 0), 1.dp.toPx())
        val band = Path().apply {
            ahead.forEachIndexed { i, x -> at(past.size + i, x.high).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } }
            for (i in ahead.indices.reversed()) at(past.size + i, ahead[i].low).let { lineTo(it.x, it.y) }
            close()
        }
        drawPath(band, tone.copy(alpha = 0.14f))
        val before = past.mapIndexed { i, x -> at(i, x.sum) } + at(past.size, ahead.first().sum)
        for ((a, b) in before.zipWithNext()) drawLine(tone, a, b, 2.dp.toPx())
        val dashes = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
        fun dashed(points: List<OutlookPoint>, color: Color, wide: Float) {
            for ((i, x) in points.zipWithNext().withIndex()) {
                drawLine(color, at(past.size + i, x.first.sum), at(past.size + i + 1, x.second.sum), wide, pathEffect = dashes)
            }
        }
        limits?.let { dashed(it, p.mute, 1.5.dp.toPx()) }
        dashed(ahead, tone, 2.dp.toPx())
        drawCircle(p.card, 6.dp.toPx(), at(past.size, ahead.first().sum))
        drawCircle(tone, 4.dp.toPx(), at(past.size, ahead.first().sum))
    }
    Row {
        Quiet(past.firstOrNull()?.let { w.month(it.month) } ?: w.today, Modifier.weight(1f))
        Quiet(w.day(ahead.last().day.toString()))
    }
}

@Composable
private fun WhereFrom(o: Outlook) {
    val ui = LocalUi.current
    val w = ui.words
    Card {
        Heading(w.whereFrom)
        val unknown = o.withoutRate.joinToString(", ") { it.sign }
        val loans = if (o.loans > 0) w.minusLoans(w.whole(o.loans)) else null
        val notes = listOfNotNull(loans, if (unknown.isEmpty()) null else w.withoutRate(unknown))
        Line(w.haveNow, w.whole(o.now), below = notes.joinToString(", "))
        if (o.settling != 0L) Line(w.toSettle, (if (o.settling > 0) "+" else "") + w.whole(o.settling))
        Line(w.usualMonthIn, "+" + w.whole(o.income))
        Line(w.usualMonthOut, w.whole(-o.spending))
        for ((step, v) in o.purchases) {
            Line(v.goal.body.name, w.money(-v.goal.body.price, v.goal.body.currency), below = w.nearDay(o.line[step].day.toString()))
        }
        Quiet(w.outlookHow)
    }
}

/** The largest first; a tap asks what less of it would give. */
@Composable
private fun WhatIfLess(o: Outlook, shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val tone = if (shared) p.sharedText else p.mineText
    val top = o.movers.take(TOP)
    if (top.isEmpty()) return
    var chosen by remember(shared) { mutableStateOf(top.first().category) }
    val mover = o.movers.find { it.category == chosen } ?: top.first()
    var typed by remember(mover.category) { mutableStateOf(Entry.typed(round(mover.perMonth / 5), Currency.BASE)) }
    Card {
        Heading(w.mostGoes)
        val most = top.first().perMonth
        for (x in top) {
            BarRow(
                Catalog.name(ui.books, x.category),
                w.yearly(w.whole(x.perMonth * YEAR)),
                x.perMonth.toFloat() / most,
                if (x == mover) tone else tone.copy(alpha = 0.45f),
                Modifier.clickable(role = Role.Button) { chosen = x.category },
            )
        }
    }
    Card {
        Heading("${w.whatIfLess}: ${Catalog.name(ui.books, mover.category)}")
        Quiet(w.pickCategoryLess)
        Input(typed, { typed = it }, w.lessPerMonth, number = true, suffix = "₴")
        val less = Amounts.parse(typed)
        if (less != null) {
            val other = remember(ui.books, shared, mover.category, less) { ui.model.coming.outlook(shared, mapOf(mover.category to less)) }
            val half = other.after(HALF).sum - o.after(HALF).sum
            val year = other.after(YEAR).sum - o.after(YEAR).sum
            Text(w.lessGives(w.whole(half), w.whole(year)), fontWeight = FontWeight.SemiBold)
        }
    }
}

// To a hundred: an offer to start from, not a sum counted to the kopeck.
private fun round(sum: Long): Long = maxOf(HUNDRED, (sum + HUNDRED / 2) / HUNDRED * HUNDRED)

private const val HUNDRED = 100_00L
