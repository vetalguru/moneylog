package org.vetalguru.moneylog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.screens.Budget
import org.vetalguru.moneylog.screens.CellKind
import org.vetalguru.moneylog.screens.PlanLine
import org.vetalguru.moneylog.screens.Words
import org.vetalguru.moneylog.screens.YearMonthPlan
import org.vetalguru.moneylog.screens.YearPlan
import org.vetalguru.moneylog.screens.YearRow

private const val WHOLE = 100L

/** A year by months: a list on a phone, a table on a computer. */
@Composable
internal fun YearPart(shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val today = LocalDate.now()
    var year by remember { mutableStateOf(today.year) }
    val plan = remember(ui.books, shared, year, today) { ui.model.coming.year(shared, year) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Arrow("back", "‹") { year-- }
        Heading(year.toString(), Modifier.padding(horizontal = 8.dp))
        Arrow("forward", "›") { year++ }
    }
    val left = plan.totals.sumOf { it.left } / WHOLE * WHOLE
    Title(if (left >= 0) w.yearLeft(w.money(left)) else w.yearShort(w.money(-left)), color = if (left >= 0) p.ink else p.bad)
    plan.setAside?.let { Quiet(w.setAside(w.month(it.month), w.money(it.perMonth / WHOLE * WHOLE))) }
    if (LocalWide.current) Table(plan, shared) else Card { for (m in plan.totals.filter { it.month >= plan.first }) MonthRow(m) }
    Quiet(w.yearHint)
}

@Composable
private fun MonthRow(m: YearMonthPlan) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val ahead = m.month >= YearMonth.now().toString()
    val whole = { sum: Long -> w.money(sum / WHOLE * WHOLE) }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(enabled = ahead, role = Role.Button) { ui.planMonth = m.month }.padding(vertical = 4.dp),
    ) {
        Line(
            w.month(m.month),
            whole(m.left),
            below = w.inAndOut(whole(m.income), whole(m.spending)),
            rightColor = if (m.over) p.bad else p.ink,
        )
    }
}

@Composable
private fun Table(plan: YearPlan, shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    var typing: Pair<YearRow, Int>? by remember { mutableStateOf(null) }
    val now = YearMonth.now().toString()
    Card {
        Row {
            Name("", p.mute)
            for (m in plan.months) Number(shortMonth(m, w), p.mute)
            Number(w.total, p.mute)
        }
        for (r in plan.rows) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Name(r.category.name, p.ink)
                r.cells.forEachIndexed { i, c ->
                    val ahead = plan.months[i] >= now
                    val color = if (c.kind == CellKind.GUESS || c.sum == 0L) p.mute else p.ink
                    Number(short(c.sum, w), color, c.kind == CellKind.LIMIT, if (ahead) ({ typing = r to i }) else null)
                }
                Number(short(r.total, w), p.ink)
            }
        }
        val rows = listOf<Pair<String, (YearMonthPlan) -> Long>>(
            w.income to { it.income },
            w.total to { it.spending },
            w.leftWord to { it.left },
        )
        for ((name, sum) in rows) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Name(name, p.ink, bold = true)
                for (m in plan.totals) Number(short(sum(m), w), if (m.over) p.bad else p.ink, bold = true)
                Number(short(plan.totals.sumOf(sum), w), p.ink, bold = true)
            }
        }
    }
    typing?.let { (r, i) ->
        val month = plan.months[i]
        LimitSheet(PlanLine(r.category, r.cells[i].limit, 0), { typing = null }) {
            Budget.setOnly(ui.model.store, shared, r.category.id, month, it)
            typing = null
        }
    }
}

private fun short(sum: Long, w: Words): String = if (sum == 0L) "·" else w.number(Amounts.plain(sum / WHOLE * WHOLE, Currency.BASE))

internal fun shortMonth(month: String, w: Words): String =
    YearMonth.parse(month).month.getDisplayName(TextStyle.SHORT_STANDALONE, w.locale).trimEnd('.')

@Composable
private fun RowScope.Name(text: String, color: Color, bold: Boolean = false) {
    Text(
        text,
        Modifier.weight(1.7f),
        fontSize = 14.sp,
        color = color,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun RowScope.Number(text: String, color: Color, bold: Boolean = false, onClick: (() -> Unit)? = null) {
    Text(
        text,
        Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(enabled = onClick != null, role = Role.Button) { onClick?.invoke() }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        fontSize = 13.sp,
        color = color,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.End,
        maxLines = 1,
    )
}
