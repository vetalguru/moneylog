package org.vetalguru.moneylog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import org.vetalguru.moneylog.screens.Budget
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.FamilyView
import org.vetalguru.moneylog.screens.Mode
import org.vetalguru.moneylog.screens.OperationRow
import org.vetalguru.moneylog.screens.Operations
import org.vetalguru.moneylog.screens.Plan
import org.vetalguru.moneylog.screens.Source
import org.vetalguru.moneylog.screens.Whose

/** A computer's screen: a line to type into, and all operations of a month under it. */
@Composable
fun TableScreen(modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    var month by remember { mutableStateOf(LocalDate.now().toString().take(7)) }
    var query by remember { mutableStateOf("") }
    val rows = remember(ui.books, ui.scope, month, query) {
        // A search looks at the whole history.
        Operations.rows(ui.books, ui.scope, if (query.isBlank()) month else null, query)
    }
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MonthArrow("back", "‹") { month = java.time.YearMonth.parse(month).minusMonths(1).toString() }
            Title(w.spentIn(w.month(month), w.money(Operations.spent(ui.books, ui.scope, month))), Modifier.weight(1f))
            MonthArrow("forward", "›") { month = java.time.YearMonth.parse(month).plusMonths(1).toString() }
            Input(
                query,
                {
                    query = it
                },
                "",
                Modifier.width(220.dp).semantics {
                    contentDescription = w.search
                },
                background = LocalPalette.current.card,
                placeholder = w.search,
            )
        }
        EntryLine()
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Table(rows, Modifier.weight(1f).fillMaxHeight())
            Aside(Modifier.width(250.dp))
        }
    }
}

@Composable
private fun MonthArrow(icon: String, name: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.clip(
            RoundedCornerShape(12.dp),
        ).background(p.card).clickable(role = Role.Button, onClick = onClick).padding(9.dp).semantics {
            contentDescription =
                name
        },
    ) {
        LineIcon(icon, p.ink, size = 20.dp)
    }
}

/** A purchase in one line: Tab goes on, Enter records. Everything else opens the phone's screen. */
@Composable
private fun EntryLine() {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    var full by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val e = ui.entry
    val line = e.mode == Mode.EXPENSE && e.whose != Whose.SPLIT && !e.needsRate(ui.books)
    val plan = remember(e, ui.books) { ui.model.plan(e) }
    val record = { if (line) ui.record(e) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.ink).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Labelled(w.date, Modifier.width(104.dp)) {
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.card)
                    .clickable(role = Role.Button) { picking = true }.padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Text(w.nearDay(e.date), fontWeight = FontWeight.SemiBold, maxLines = 1) }
        }
        Labelled(w.amount, Modifier.width(110.dp)) {
            Input(e.amount, { ui.entry = e.copy(amount = it) }, "", number = true, background = p.card, onDone = { record() })
        }
        Labelled(w.category, Modifier.weight(1f)) {
            val list = Catalog.categories(ui.books, income = false)
            Pick(list.map { it.id to it.name }, e.category, w.category) { ui.entry = ui.model.pickCategory(e, it) }
        }
        Labelled(w.whose, Modifier.weight(1f)) {
            Pick(listOf(Whose.MINE to w.mine, Whose.SHARED to w.shared), e.whose, w.whose) { ui.entry = e.borneBy(it) }
        }
        Labelled(w.paidFrom, Modifier.weight(1.2f)) {
            val sources = Catalog.paying(ui.books).map { Source.From(it.id) to it.name } +
                ui.books.people.filter { it.id != ui.books.mine }.map { Source.Someone(it.id) to it.name }
            Pick(sources, e.source, w.paidFrom) { ui.entry = ui.model.pickSource(e, it) }
        }
        Labelled(w.note, Modifier.weight(1.4f)) {
            Input(e.party, { ui.entry = e.copy(party = it) }, "", background = p.card, onDone = { record() })
        }
        SmallButton(if (ui.model.isLater(e)) w.schedule else w.record, { record() }, color = p.card, enabled = plan is Plan.Ready && line)
        SmallButton("…", { full = true }, Modifier.semantics { contentDescription = "${w.income}, ${w.transfer}" }, color = p.card)
    }
    if (full || !line) {
        FullEntry {
            full = false
            ui.entry = ui.model.newEntry()
        }
    }
    if (picking) {
        DayPicker(e.date, { picking = false }, e.every, { ui.entry = e.copy(every = it) }, recent = true) {
            ui.entry = e.copy(date = it)
            picking = false
        }
    }
}

@Composable
private fun FullEntry(onClose: () -> Unit) {
    val ui = LocalUi.current
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(
                max = 460.dp,
            ).heightIn(max = 860.dp).clip(RoundedCornerShape(24.dp)).background(LocalPalette.current.background),
        ) {
            EntryScreen(ui.entry, { ui.entry = it }, Modifier.weight(1f, fill = false)) { if (ui.record(ui.entry)) onClose() }
        }
    }
}

@Composable
private fun Labelled(label: String, modifier: Modifier, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, fontSize = 13.sp, color = p.onInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
        content()
    }
}

/** One of a list that drops down. */
@Composable
private fun <T> Pick(items: List<Pair<T, String>>, chosen: T?, label: String, onPick: (T) -> Unit) {
    val p = LocalPalette.current
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(p.card)
                .clickable(role = Role.DropdownList) { open = true }.semantics { contentDescription = label }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val name = items.find { it.first == chosen }?.second
            Text(name ?: "—", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("▾", color = p.mute)
        }
        DropdownMenu(open, { open = false }) {
            for ((value, name) in items) {
                DropdownMenuItem(text = { Text(name) }, onClick = {
                    onPick(value)
                    open = false
                })
            }
        }
    }
}

@Composable
private fun Table(rows: List<OperationRow>, modifier: Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(p.card).padding(horizontal = 18.dp, vertical = 8.dp)) {
        TableRow(Modifier.padding(vertical = 10.dp)) {
            Cell(w.date, 0.9f, p.mute)
            Cell(w.note, 2f, p.mute)
            Cell(w.category, 1.4f, p.mute)
            Cell(w.whose, 1.2f, p.mute)
            Cell(w.paid, 1.6f, p.mute)
            Cell(w.amount, 1.2f, p.mute, end = true)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        if (rows.isEmpty()) Quiet(w.nothingYet, Modifier.padding(vertical = 16.dp))
        LazyColumn {
            items(rows, key = { it.id }) { r ->
                val returns = returns(r, ui.scope, w)
                TableRow(Modifier.clickable(role = Role.Button) { ui.open = r }.padding(vertical = 11.dp)) {
                    Cell(w.day(r.date), 0.9f)
                    Cell(name(r, w), 2f, bold = true)
                    Cell(r.category.ifEmpty { kind(r, w) }, 1.4f)
                    Cell(
                        returns.ifEmpty { whose(r, w) },
                        1.2f,
                        if (r.whose == Whose.MINE) p.mineText else p.sharedText,
                        bold = true,
                        lines = 3,
                    )
                    Cell(payer(r), 1.6f)
                    Cell(sum(r, w), 1.2f, bold = true, end = true)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            }
        }
    }
}

@Composable
private fun TableRow(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}

@Composable
private fun RowScope.Cell(
    text: String,
    weight: Float,
    color: Color = LocalPalette.current.ink,
    bold: Boolean = false,
    end: Boolean = false,
    lines: Int = 1,
) {
    Text(
        text,
        Modifier.weight(weight),
        color = color,
        fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        textAlign = if (end) TextAlign.End else TextAlign.Start,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** What each part of the family owes, next to the table. */
@Composable
private fun Aside(modifier: Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val view = remember(ui.books) { FamilyView(ui.books) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LimitsAside()
        Card {
            Heading(w.family)
            if (view.debts.isEmpty()) Quiet(w.nobodyOwes)
            for (d in view.debts) {
                val title = when (d.kind) {
                    org.vetalguru.moneylog.core.Claim.BACK -> w.familyOwes(d.person.name)
                    org.vetalguru.moneylog.core.Claim.PLEDGE -> w.pledged(d.person.name)
                    org.vetalguru.moneylog.core.Claim.BORROW -> w.borrowed(d.person.name)
                }
                Line(title, w.money(d.amount))
            }
        }
        Card {
            Heading(w.accounts)
            for (a in Catalog.accounts(ui.books)) Line(a.name, w.money(ui.books.balance(a), a.currency))
        }
    }
}

/** What is left of the limits, nearest to its end first; whose follows the line being typed. */
@Composable
private fun LimitsAside() {
    val ui = LocalUi.current
    val w = ui.words
    val shared = ui.entry.whose != Whose.MINE
    val b = remember(ui.books, shared) { Budget(ui.books, shared, LocalDate.now().toString().take(7)) }
    if (b.lines.isEmpty()) return
    Card(Modifier.clickable(role = Role.Button) { ui.go(Tab.BUDGET) }) {
        Heading("${w.leftWord}: ${(if (shared) w.shared else w.mine).lowercase()}")
        for (l in b.lines.take(LIMITS_ASIDE)) {
            val tone = if (l.left < 0) LocalPalette.current.bad else LocalPalette.current.ink
            Line(Catalog.name(ui.books, l.category), w.money(l.left), rightColor = tone)
        }
    }
}

private const val LIMITS_ASIDE = 5
