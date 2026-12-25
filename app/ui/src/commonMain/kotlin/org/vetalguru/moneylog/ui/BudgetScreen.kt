package org.vetalguru.moneylog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.screens.Budget
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.LimitLine
import org.vetalguru.moneylog.screens.Pace
import org.vetalguru.moneylog.screens.PlanLine

/** Limits of this month, the plan where they are set, payments to come, and what was. */
@Composable
fun BudgetScreen(modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    var shared by remember { mutableStateOf(false) }
    val part = ui.budgetPart
    Page(modifier) {
        ScreenTitle(w.budget)
        Segments(listOf(false to w.mine, true to w.shared), shared, { shared = it }, color = { if (it) p.shared else p.mine })
        val parts = listOf(
            BudgetPart.LIMITS to w.limits,
            BudgetPart.PLAN to w.plan,
            BudgetPart.PAYMENTS to w.payments,
            BudgetPart.CHARTS to w.charts,
            BudgetPart.OUTLOOK to w.outlook,
            BudgetPart.GOALS to w.goals,
        )
        Tiles(parts, if (LocalWide.current) parts.size else 3) { (x, name), m -> Choice(name, x == part, { ui.budgetPart = x }, m) }
        when (part) {
            BudgetPart.LIMITS -> LimitsPart(shared) { ui.budgetPart = BudgetPart.PLAN }
            BudgetPart.PLAN -> PlanPart(shared)
            BudgetPart.PAYMENTS -> PaymentsPart(shared)
            BudgetPart.CHARTS -> ChartsPart(shared)
            BudgetPart.OUTLOOK -> OutlookPart(shared)
            BudgetPart.GOALS -> GoalsPart(shared)
        }
    }
}

@Composable
private fun LimitsPart(shared: Boolean, onPlan: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val month = YearMonth.now().toString()
    val b = remember(ui.books, shared, month) { Budget(ui.books, shared, month) }
    if (b.lines.isEmpty()) {
        Card {
            Heading(w.noLimits)
            Quiet(w.noLimitsText)
            BigButton(w.setLimits, onPlan)
        }
    } else {
        Title(if (b.left >= 0) w.leftOver(w.money(b.left)) else w.overspent(w.money(-b.left)))
        val perDay = b.perDay?.let { ", " + w.perDay(w.money(it / WHOLE * WHOLE)) }.orEmpty()
        Quiet(w.ofLimits(w.money(b.limits), w.monthInside(month)) + perDay)
        Card { for (l in b.lines) LimitBar(l, b.passed, shared) }
        Quiet(w.barHint)
    }
    if (b.free.isNotEmpty()) {
        Card {
            Heading(w.withoutLimit)
            for ((c, sum) in b.free) Line(Catalog.name(ui.books, c), w.money(sum))
        }
    }
}

@Composable
private fun LimitBar(l: LimitLine, passed: Double, shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val over = l.pace == Pace.OVER
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Text(Catalog.name(ui.books, l.category), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text(
                if (over) w.overspent(w.money(-l.left)) else w.more(w.money(l.left)),
                fontWeight = FontWeight.Bold,
                color = if (over) p.bad else p.ink,
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
            val bar = Modifier.height(8.dp).clip(RoundedCornerShape(4.dp))
            Box(bar.fillMaxWidth().background(p.line))
            val part = (l.spent.toDouble() / maxOf(l.limit, 1)).coerceIn(0.0, 1.0).toFloat()
            val tone = when {
                over -> p.bad
                shared -> p.shared
                else -> p.mine
            }
            Box(bar.width(maxWidth * part).background(tone))
            // Today.
            Box(Modifier.offset(x = (maxWidth - 2.dp) * passed.toFloat()).width(2.dp).height(14.dp).background(p.ink))
        }
        Row {
            val carried = if (l.carried == 0L) "" else ", " + w.carried(w.money(l.carried))
            Quiet(w.spentOf(w.money(l.spent), w.money(l.limit)) + carried, Modifier.weight(1f))
            Quiet(
                when (l.pace) {
                    Pace.OVER -> w.overPlan
                    Pace.FAST -> w.fasterThanPlan
                    Pace.FINE -> w.withinPlan
                },
            )
        }
    }
}

@Composable
private fun PlanPart(shared: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    val near = listOf(YearMonth.now(), YearMonth.now().plusMonths(1)).map { it.toString() }
    val month = ui.planMonth
    Segments(near.map { it to w.month(it) } + (null to w.year), if (month in near) month else null, { ui.planMonth = it })
    when (month) {
        null -> YearPart(shared)
        in near -> MonthPlan(shared, month, false)
        else -> {
            // From the year: one month is changed there, not all that follow.
            var alone by remember(month) { mutableStateOf(true) }
            Heading(w.month(month))
            Segments(listOf(true to w.onlyThisMonth, false to w.fromThisMonth), alone, { alone = it })
            MonthPlan(shared, month, alone)
        }
    }
}

@Composable
private fun MonthPlan(shared: Boolean, month: String, alone: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    var typing: PlanLine? by remember { mutableStateOf(null) }
    val b = remember(ui.books, shared, month) { Budget(ui.books, shared, month) }
    val set = { c: String, sum: Long? ->
        if (alone) Budget.setOnly(ui.model.store, shared, c, month, sum) else Budget.set(ui.model.store, shared, c, month, sum)
    }
    if (b.usualIncome > 0) {
        Title(if (b.unplanned >= 0) w.unplanned(w.money(b.unplanned)) else w.overIncome(w.money(-b.unplanned)))
        Quiet(w.planFrom(w.money(b.usualIncome), w.money(b.planned)))
    } else {
        Title(w.limitsAre(w.money(b.planned)))
    }
    if (b.obligations.isNotEmpty()) {
        Card {
            Heading(w.obligations)
            for (x in b.obligations) Line(x.name, w.money(x.sum))
        }
    }
    Card {
        for (l in b.plan) PlanRow(l, { typing = l }) { set(l.category.id, it) }
        val draft = b.plan.filter { it.limit == null && it.usual > 0 }
        if (draft.isNotEmpty()) SmallButton(w.takeUsual, { for (l in draft) set(l.category.id, rounded(l.usual)) })
    }
    if (!alone) Quiet(w.planHint)
    typing?.let { l ->
        val carry = { on: Boolean -> Budget.carry(ui.model.store, shared, l.category.id, month.takeIf { on }) }
        LimitSheet(l, { typing = null }, carry.takeIf { !alone }) {
            set(l.category.id, it)
            typing = null
        }
    }
}

/** One hryvnia. */
private const val WHOLE = 100L
private const val HUNDRED = 100 * WHOLE
private const val FIRST = 10 * HUNDRED
private const val LARGE = 50 * HUNDRED

private const val WIDE_STEP = 5 * HUNDRED

private fun step(sum: Long) = if (sum >= LARGE) WIDE_STEP else HUNDRED

/** Up to a whole hundred. */
private fun rounded(sum: Long) = (sum + HUNDRED - 1) / HUNDRED * HUNDRED

@Composable
private fun PlanRow(l: PlanLine, onType: () -> Unit, onSet: (Long?) -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val sum = l.limit ?: 0
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            Text(l.category.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (l.usual > 0) Quiet(w.usually(w.money(l.usual / WHOLE * WHOLE)))
        }
        Step("−", "${l.category.name} −", sum > 0) { onSet((sum - step(sum - 1)).takeIf { it > 0 }) }
        Box(
            Modifier.width(92.dp).clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onType).padding(vertical = 10.dp),
        ) {
            Text(
                l.limit?.let { w.money(it) } ?: w.noLimit,
                Modifier.fillMaxWidth(),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                color = if (l.limit == null) p.mute else p.ink,
            )
        }
        Step("+", "${l.category.name} +", true) { onSet(if (sum == 0L) rounded(l.usual).coerceAtLeast(FIRST) else sum + step(sum)) }
    }
}

@Composable
private fun Step(sign: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(p.background)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) { Text(sign, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (enabled) p.ink else p.mute) }
}

@Composable
internal fun LimitSheet(l: PlanLine, onClose: () -> Unit, onCarry: ((Boolean) -> Unit)? = null, onSet: (Long?) -> Unit) {
    val w = LocalUi.current.words
    var sum by remember { mutableStateOf(l.limit?.let { Entry.typed(it, Currency.BASE) }.orEmpty()) }
    val parsed = Amounts.parse(sum, Currency.BASE)
    val empty = sum.isBlank() || sum.trim() == "0"
    var carries by remember { mutableStateOf(l.carries) }
    val save = {
        if (parsed != null || empty) {
            if (carries != l.carries) onCarry?.invoke(carries)
            onSet(parsed)
        }
    }
    Sheet(onClose, l.category.name) {
        Input(sum, { sum = it }, w.limitForMonth, number = true, suffix = "₴", onDone = save)
        if (onCarry != null) Choice(w.carryRest, carries, { carries = !carries }, Modifier.fillMaxWidth())
        BigButton(w.done, save, enabled = parsed != null || empty)
    }
}
