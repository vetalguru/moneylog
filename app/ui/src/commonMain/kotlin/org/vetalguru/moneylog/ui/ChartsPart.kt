package org.vetalguru.moneylog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.CategoryBar
import org.vetalguru.moneylog.screens.MonthBar
import org.vetalguru.moneylog.screens.PaceLine
import org.vetalguru.moneylog.screens.Period
import org.vetalguru.moneylog.screens.WealthPoint
import org.vetalguru.moneylog.screens.Words

private const val WHOLE = 100L

private fun Words.period(p: Period, month: String) = when (p) {
    Period.MONTH -> shortMonth(month, this)
    Period.QUARTER -> quarter
    Period.YEAR -> year
    Period.ALL -> allTime
}

/** What was: a month is picked in the first chart, and the others tell about it. */
@Composable
internal fun ChartsPart(shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val today = LocalDate.now()
    var back by remember(shared) { mutableStateOf(0) }
    var month by remember(shared) { mutableStateOf(YearMonth.from(today).toString()) }
    var period by remember { mutableStateOf(Period.MONTH) }
    val c = remember(ui.books, shared, today, back) { ui.model.coming.charts(shared, back) }
    val turn = { by: Int ->
        back += by
        month = YearMonth.from(today).minusYears(back.toLong()).toString()
    }
    val tone = if (shared) p.sharedText else p.mineText
    val whole = { sum: Long -> w.money(sum / WHOLE * WHOLE) }
    val chosen = c.bars.first { it.month == month }
    Card {
        Heading("${w.byMonths}: ${w.monthInside(month)}")
        Quiet(w.inAndOut(whole(chosen.income), whole(chosen.spending)))
        MonthBars(c.bars, month, tone) { month = it }
        Quiet(w.byMonthsHint)
        if (c.hasOlder || back > 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton(w.yearBefore, { turn(1) }, Modifier.weight(1f), enabled = c.hasOlder)
                SmallButton(w.yearAfter, { turn(-1) }, Modifier.weight(1f), enabled = back > 0)
            }
        }
    }
    val pace = remember(c, month) { c.pace(month) }
    Card {
        Heading(w.pace)
        val plan = pace.plan
        Quiet(if (plan == null) whole(pace.byDay.last()) else w.spentOf(whole(pace.byDay.last()), whole(plan)))
        Pace(pace, tone)
        if (plan != null) Quiet(w.paceHint)
    }
    val categories = remember(c, month, period) { c.categories(month, period) }
    Card {
        Heading(w.byCategories)
        Tiles(Period.entries, 4) { x, m -> Choice(w.period(x, month), x == period, { period = x }, m) }
        if (categories.isEmpty()) Quiet(w.nothingSpent)
        val max = categories.maxOfOrNull { maxOf(it.sum, it.usual) } ?: 1
        for (x in categories) {
            CategoryRow(
                x,
                max,
                tone,
                Modifier.clickable(role = Role.Button) {
                    ui.goCategory(Catalog.name(ui.books, x.category), shared, month.takeIf { period == Period.MONTH })
                },
            )
        }
        if (categories.isNotEmpty()) Quiet(w.tapCategory)
        if (categories.any { it.usual > 0 }) Quiet(w.byCategoriesHint)
    }
    Card {
        Heading(w.wealth)
        val at = c.wealth.first { it.month == month }
        Text(whole(at.sum), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        if (c.wealth.size > 1) Wealth(c.wealth, month, tone)
        if (at.byKind.size > 1) {
            Heading(w.byKind)
            val most = at.byKind.values.maxOf { it }.coerceAtLeast(1)
            for ((kind, sum) in at.byKind) BarRow(w.type(kind), whole(sum), sum.coerceAtLeast(0).toFloat() / most, tone)
        }
        Quiet(w.wealthHint)
    }
}

@Composable
private fun MonthBars(bars: List<MonthBar>, chosen: String, tone: Color, onPick: (String) -> Unit) {
    val w = LocalUi.current.words
    val p = LocalPalette.current
    val max = bars.maxOf { maxOf(it.spending, it.income) }.coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (b in bars) {
            val on = b.month == chosen
            val said = "${w.month(b.month)}, ${w.inAndOut(w.money(b.income), w.money(b.spending))}"
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { onPick(b.month) }
                    .semantics { contentDescription = said },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BoxWithConstraints(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.BottomCenter) {
                    val tall = maxHeight
                    fun of(sum: Long) = tall * (sum.coerceAtLeast(0).toFloat() / max)
                    Box(
                        Modifier.widthIn(max = 28.dp).fillMaxWidth().height(of(b.spending))
                            .clip(
                                RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                            ).background(if (on) tone else tone.copy(alpha = 0.45f)),
                    )
                    if (b.income > 0) {
                        Box(Modifier.widthIn(max = 28.dp).fillMaxWidth().offset(y = -of(b.income) + 1.dp).height(2.dp).background(p.ink))
                    }
                }
                // Twelve of them on a phone: three letters are enough.
                Fitted(shortMonth(b.month, w).take(3), if (on) p.ink else p.mute, 10.sp, if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun CategoryRow(x: CategoryBar, max: Long, tone: Color, modifier: Modifier) {
    val ui = LocalUi.current
    val sum = ui.words.money(x.sum / WHOLE * WHOLE)
    val usual = if (x.usual > 0) x.usual.toFloat() / max else null
    BarRow(Catalog.name(ui.books, x.category), sum, x.sum.toFloat() / max, tone, modifier, usual)
}

/** A name, a sum and a bar as long as its [part] of the longest; a dash where [mark] is. */
@Composable
internal fun BarRow(name: String, sum: String, part: Float, tone: Color, modifier: Modifier = Modifier, mark: Float? = null) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(name, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text(sum, fontWeight = FontWeight.SemiBold)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
            val wide = maxWidth
            Box(Modifier.height(8.dp).width(wide * part).clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(tone))
            if (mark != null) {
                val at = (wide * mark - 2.dp).coerceAtLeast(0.dp)
                Box(Modifier.offset(x = at).width(2.dp).fillMaxHeight().background(LocalPalette.current.ink))
            }
        }
    }
}

@Composable
private fun Pace(x: PaceLine, tone: Color) {
    val p = LocalPalette.current
    val w = LocalUi.current.words
    val max = maxOf(x.byDay.maxOf { it }, x.plan ?: 0, 1)
    Canvas(Modifier.fillMaxWidth().height(110.dp).padding(vertical = 4.dp)) {
        fun at(day: Int, sum: Long) = Offset(size.width * day / x.days, size.height * (1 - sum.coerceAtLeast(0).toFloat() / max))
        drawLine(p.line, at(0, 0), at(x.days, 0), 1.dp.toPx())
        x.plan?.let {
            drawLine(
                p.mute,
                at(0, 0),
                at(x.days, it),
                1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())),
            )
        }
        line(listOf(at(0, 0)) + x.byDay.mapIndexed { i, sum -> at(i + 1, sum) }, tone)
        dot(at(x.byDay.size, x.byDay.last()), tone, p.card)
    }
    Row {
        Quiet(w.day("${x.month}-01"), Modifier.weight(1f))
        Quiet(w.day("${x.month}-${x.days}"))
    }
}

@Composable
private fun Wealth(points: List<WealthPoint>, chosen: String, tone: Color) {
    val p = LocalPalette.current
    val w = LocalUi.current.words
    val max = points.maxOf { it.sum }.coerceAtLeast(1)
    val min = minOf(0, points.minOf { it.sum })
    Canvas(Modifier.fillMaxWidth().height(110.dp).padding(vertical = 4.dp)) {
        val inset = 6.dp.toPx()
        fun at(i: Int, sum: Long) =
            Offset(inset + (size.width - 2 * inset) * i / (points.size - 1), size.height * (1 - (sum - min).toFloat() / (max - min)))
        drawLine(p.line, at(0, 0), at(points.size - 1, 0), 1.dp.toPx())
        line(points.mapIndexed { i, x -> at(i, x.sum) }, tone)
        val i = points.indexOfFirst { it.month == chosen }
        dot(at(i, points[i].sum), tone, p.card)
    }
    Row {
        Quiet(w.month(points.first().month), Modifier.weight(1f))
        Quiet(w.month(points.last().month))
    }
}

private fun DrawScope.line(points: List<Offset>, color: Color) {
    val path = Path()
    points.forEachIndexed { i, x -> if (i == 0) path.moveTo(x.x, x.y) else path.lineTo(x.x, x.y) }
    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.dot(at: Offset, color: Color, around: Color) {
    drawCircle(around, 6.dp.toPx(), at)
    drawCircle(color, 4.dp.toPx(), at)
}
