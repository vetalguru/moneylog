package org.vetalguru.moneylog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.screens.Came
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Effect
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.Guess
import org.vetalguru.moneylog.screens.InboxItem
import org.vetalguru.moneylog.screens.Mode
import org.vetalguru.moneylog.screens.OperationRow
import org.vetalguru.moneylog.screens.Plan
import org.vetalguru.moneylog.screens.Whose
import org.vetalguru.moneylog.screens.Words

/** Fewer than these are sorted in any order. */
private const val FEW = 10

/** What the bank knows and the books do not: each line is recorded, joined or set aside with a tap. */
@Composable
fun InboxScreen(modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val clear = remember(ui.inbox) { ui.model.clear(ui.inbox) }
    if (ui.clearing) return ClearScreen(clear, modifier)
    LazyColumn(modifier, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Title(w.sort) }
        if (ui.inbox.isEmpty()) item { Quiet(w.sortedAll) }
        if (ui.inbox.isNotEmpty() && ui.bank.links.any { it.isLoading }) item { Quiet(w.clear.later) }
        if (ui.inbox.size > FEW) {
            item { Segments(listOf(false to w.clear.newestFirst, true to w.clear.oldestFirst), ui.oldestFirst, ui::sortFrom) }
            if (!ui.oldestFirst) item { Quiet(w.clear.oldestText) }
        }
        if (clear.size > 1) {
            item {
                val p = LocalPalette.current
                Card(color = p.mineSoft) {
                    Heading(w.clear.count(clear.size), color = p.mineText)
                    Quiet(w.clear.about, color = p.ink)
                    BigButton(w.clear.show, { ui.clearing = true }, color = p.mine, textColor = Color.White)
                }
            }
        }
        items(ui.inbox, key = { it.line.id }) { InboxCard(it) }
    }
}

/** Over the list of operations: how much is waiting. */
@Composable
fun InboxBanner() {
    val ui = LocalUi.current
    if (ui.inbox.isEmpty()) return
    val p = LocalPalette.current
    Card(Modifier.clickable(role = Role.Button) { ui.sorting = true }, color = p.mineSoft) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ui.words.toSort(ui.inbox.size), Modifier.weight(1f), color = p.mineText, fontWeight = FontWeight.SemiBold)
            LineIcon("forward", p.mineText)
        }
    }
}

@Composable
private fun InboxCard(item: InboxItem) {
    val ui = LocalUi.current
    val w = ui.words
    val line = item.line
    val currency = ui.books.account(line.account)?.currency ?: Currency.BASE
    val sum = (if (line.amount > 0) "+" else "") + w.money(kotlin.math.abs(line.amount), currency)
    Card {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    line.description.ifEmpty { ui.books.account(line.account)?.name.orEmpty() },
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Quiet(listOf(w.nearDay(item.date), ui.books.account(line.account)?.name.orEmpty()).joinToString(", "))
            }
            Text(sum, fontWeight = FontWeight.Bold)
        }
        when (val g = item.guess) {
            is Guess.Recorded -> Known(item, listOf(g.operation), w.alreadyRecorded, g.other)
            is Guess.Similar -> Known(item, g.operations, w.whichOne)
            is Guess.Transfer -> Fresh(item, g.entry)
            is Guess.New -> Fresh(item, g.entry)
        }
    }
}

/** It looks like something recorded by hand. */
@Composable
private fun Known(item: InboxItem, operations: List<OperationRow>, question: String, other: BankLine? = null) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    Quiet(question)
    for (r in operations) {
        val text = listOf(w.nearDay(r.date), name(r, w), whose(r, w)).filter { it.isNotEmpty() }.joinToString(", ")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(sum(r, w), fontWeight = FontWeight.SemiBold)
                Quiet(text)
            }
            SmallButton(w.thisOne, { ui.took(w.joined, ui.model.join(item.line, r.id, other)) }, color = p.mine, textColor = Color.White)
        }
    }
    Others(item, ui.model.freshEntry(item), w.anotherOne)
}

/** Not in the books yet. */
@Composable
private fun Fresh(item: InboxItem, e: Entry) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val plan = ui.model.plan(e)
    if (plan is Plan.Ready) {
        val shared = (e.mode == Mode.EXPENSE || e.refund) && e.whose == Whose.SHARED
        // One tap records this too, so it says what goes to the family; another way opens the tick.
        (plan.effect as? Effect.Shared)?.let { Quiet(w.shareOf(e.share(ui.books), w.money(it.toFamily), w.money(it.left))) }
        if (e.mode == Mode.TRANSFER) passes(plan.effect, w).takeIf { it.isNotEmpty() }?.let { Quiet(it) }
        BigButton(guessText(e, w), { ui.recordFromBank(e) }, color = if (shared) p.shared else p.mine, textColor = Color.White)
        Others(item, e, w.otherwise)
    } else {
        BigButton(w.whatWasIt, { ui.sortEntry = e })
        Others(item, null, "")
    }
}

@Composable
private fun Others(item: InboxItem, e: Entry?, text: String) {
    val ui = LocalUi.current
    val w = ui.words
    Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (e != null) SmallButton(text, { ui.sortEntry = e }, Modifier.weight(1f))
        SmallButton(w.notNeeded, { ui.took(w.setAside, ui.model.skip(item.line)) }, Modifier.weight(1f))
    }
}

/** What one tap would record: "Groceries, shared" or "My card → Cash". */
@Composable
internal fun guessText(e: Entry, w: Words): String {
    val books = LocalUi.current.books
    val from = e.sourceAccount(books)?.name.orEmpty()
    return when (e.mode) {
        Mode.TRANSFER -> "$from → ${e.targetAccount(books)?.name.orEmpty()}"
        Mode.INCOME -> when (e.came) {
            Came.INCOME -> "${w.income}: ${Catalog.name(books, e.category!!)}"
            Came.REFUND -> w.refundOf(bought(e, books, w))
            Came.HANDED -> listOfNotNull(w.notIncome, e.target?.let(books::person)?.name).joinToString(": ")
        }
        Mode.EXPENSE -> bought(e, books, w)
    }
}

private fun bought(e: Entry, books: Books, w: Words) =
    "${Catalog.name(books, e.category!!)}, ${(if (e.whose == Whose.MINE) w.mine else w.shared).lowercase()}"
