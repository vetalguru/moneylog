package org.vetalguru.moneylog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import org.vetalguru.moneylog.core.TxType
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.OperationRow
import org.vetalguru.moneylog.screens.Operations
import org.vetalguru.moneylog.screens.Scope
import org.vetalguru.moneylog.screens.Whose
import org.vetalguru.moneylog.screens.Words

@Composable
fun OperationsScreen(modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val query = ui.query
    val only = ui.queryMonth
    val rows = remember(ui.books, ui.scope, query, only) { Operations.rows(ui.books, ui.scope, month = only, query = query) }
    val month = LocalDate.now().toString().take(7)
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        item {
            Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ScreenTitle(w.spentIn(w.month(month), w.money(Operations.spent(ui.books, ui.scope, month))))
                Segments(listOf(Scope.ALL to w.all, Scope.MINE to w.mine, Scope.SHARED to w.shared), ui.scope, { ui.scope = it }, color = {
                    when (it) {
                        Scope.ALL -> null
                        Scope.MINE -> p.mine
                        Scope.SHARED -> p.shared
                    }
                })
                PaymentsBanner()
                InboxBanner()
                Input(query, { ui.query = it }, "", placeholder = w.search, background = p.card, onDone = {})
                if (only != null) SmallButton("${w.month(only)}  ×", { ui.queryMonth = null })
            }
        }
        if (rows.isEmpty()) item { Quiet(if (query.isEmpty()) w.nothingYet else w.nothingFound, Modifier.padding(8.dp)) }
        for ((day, list) in rows.groupBy { it.date }) {
            item(key = day) { Quiet(w.nearDay(day), Modifier.padding(top = 12.dp, start = 2.dp)) }
            items(list, key = { it.id }) { r -> OperationLine(r) { ui.open = r } }
        }
    }
}

@Composable
private fun OperationLine(r: OperationRow, onClick: () -> Unit) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    val shared = r.whose != Whose.MINE && r.whose != null
    val (tone, soft) = when {
        r.whose == null -> p.ink to p.line
        shared -> p.sharedText to p.sharedSoft
        else -> p.mineText to p.mineSoft
    }
    Row(
        Modifier.fillMaxWidth().clip(
            RoundedCornerShape(14.dp),
        ).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 2.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(soft), contentAlignment = Alignment.Center) {
            LineIcon(r.icon ?: if (r.whose == null) "transfer" else "other", tone, size = 22.dp)
        }
        Column(Modifier.weight(1f)) {
            Text(name(r, ui.words), fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val returns = returns(r, ui.scope, ui.words)
            Quiet(details(r, ui.words, whose = returns.isEmpty()))
            if (returns.isNotEmpty()) Quiet(returns, color = p.sharedText)
        }
        Text(sum(r, ui.words), fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

internal fun sum(r: OperationRow, w: Words) = (if (r.income) "+" else "") + w.money(r.amount, r.currency)
internal fun name(r: OperationRow, w: Words) = r.title.ifEmpty { kind(r, w) }

// Money that was handed over is kept as a transfer with one account, and two debts set off against each other move none.
internal fun kind(r: OperationRow, w: Words) = when {
    r.type == TxType.TRANSFER && r.income -> w.notIncome
    r.type == TxType.GIVE_BACK && r.account.isEmpty() && r.someone.isEmpty() -> w.between.setOffName
    else -> w.type(r.type)
}

internal fun whose(r: OperationRow, w: Words) = when (r.whose) {
    Whose.MINE -> w.mine
    Whose.SHARED -> w.shared
    Whose.SPLIT -> w.both
    null -> ""
}

/** In my own list: that the family gives the money back, or gave it already. */
internal fun returns(r: OperationRow, scope: Scope, w: Words): String = when {
    scope != Scope.MINE || r.back == 0L -> ""
    r.returned -> w.hasReturned
    // Of a split receipt only my part stands in the line.
    r.whose == Whose.SPLIT -> w.willReturn(w.money(r.back))
    else -> w.willReturn
}

internal fun payer(r: OperationRow) = listOf(r.someone, if (r.target.isEmpty()) r.account else "${r.account} → ${r.target}").filter {
    it.isNotEmpty()
}.joinToString(", ")

private fun details(r: OperationRow, w: Words, whose: Boolean = true) = listOf(
    if (r.type == TxType.EXPENSE || r.title.isEmpty()) "" else kind(r, w),
    r.category.takeIf { it != r.title }.orEmpty(),
    if (whose || r.whose == Whose.SPLIT) whose(r, w) else "",
    payer(r),
    r.note,
).filter { it.isNotEmpty() }.joinToString(", ")

/** An operation over the list: change it, or delete it. */
@Composable
fun OperationSheet(r: OperationRow) {
    val ui = LocalUi.current
    val w = ui.words
    val close = { ui.open = null }
    val halves = remember(r.id) { ui.books.operation(r.id) }
    var entry by remember(r.id) { mutableStateOf(Entry.of(halves, ui.books)) }
    val e = entry
    if (e == null) {
        var picking by remember { mutableStateOf(false) }
        Sheet(close, name(r, w)) {
            Line(sum(r, w), "", below = details(r, w))
            // A compensation or a share is counted from debts, so its sum is not typed over: delete it and settle again.
            DayButton(r.date) { picking = true }
            DeleteAndClose(r, close)
        }
        if (picking) {
            DayPicker(r.date, { picking = false }, recent = true) { day ->
                ui.model.store.save(halves.map { it.copy(date = day) })
                close()
            }
        }
        return
    }
    EntryDialog(e, { entry = it }, { if (ui.record(e)) close() }, close) { DeleteAndClose(r, close) }
}

/** The entry screen over a list, with [below] under it. */
@Composable
internal fun EntryDialog(
    e: Entry,
    onChange: (Entry) -> Unit,
    onRecord: () -> Unit,
    close: () -> Unit,
    button: String? = null,
    below: @Composable () -> Unit,
) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 460.dp).heightIn(max = 900.dp).padding(8.dp).clip(RoundedCornerShape(24.dp)).background(p.background),
        ) {
            EntryScreen(e, onChange, Modifier.weight(1f, fill = false), button, onRecord)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) { below() }
        }
    }
}

/** A line of the bank's, filled in by hand. */
@Composable
fun SortSheet(e: Entry) {
    val ui = LocalUi.current
    val close = { ui.sortEntry = null }
    EntryDialog(e, { ui.sortEntry = it }, { if (ui.recordFromBank(e)) close() }, close) {
        SmallButton(ui.words.close, close, Modifier.fillMaxWidth())
    }
}

@Composable
private fun DeleteAndClose(r: OperationRow, close: () -> Unit) {
    val ui = LocalUi.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton(ui.words.delete, {
            ui.delete(r.id)
            close()
        }, Modifier.weight(1f), textColor = LocalPalette.current.bad)
        SmallButton(ui.words.close, close, Modifier.weight(1f))
    }
}
