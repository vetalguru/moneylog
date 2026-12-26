package org.vetalguru.moneylog.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.NoTable
import org.vetalguru.moneylog.client.NoTableException
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Column
import org.vetalguru.moneylog.screens.Statement
import org.vetalguru.moneylog.screens.StatementLine
import org.vetalguru.moneylog.screens.Words

private const val SHOWN = 3

/** Settings: purchases from a file that a bank gives. */
@Composable
fun StatementCard() {
    val ui = LocalUi.current
    val w = ui.words
    var open: Statement? by remember { mutableStateOf(null) }
    var problem: NoTable? by remember { mutableStateOf(null) }
    Card {
        Heading(w.statement)
        Quiet(w.statementText)
        problem?.let { Quiet(if (it == NoTable.PDF) w.statementPdf else w.statementUnknown, color = LocalPalette.current.bad) }
        SmallButton(w.pickFile, {
            ui.host.openFile { file ->
                problem = null
                try {
                    open = Statement.of(file)
                } catch (e: NoTableException) {
                    problem = e.reason
                }
            }
        })
    }
    open?.let { s -> StatementSheet(s) { open = null } }
}

/** What was read, to be looked at before anything is taken from it. */
@Composable
private fun StatementSheet(first: Statement, close: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    var s by remember { mutableStateOf(first) }
    var pointing by remember { mutableStateOf(!first.isClear) }
    var foreign: List<StatementLine> by remember { mutableStateOf(emptyList()) }
    val accounts = remember { mutableStateMapOf<String, Account>() }
    if (foreign.isNotEmpty()) {
        Sheet(close, w.statement) {
            Quiet(w.foreignLeft)
            for (l in foreign) Line(l.text.ifEmpty { w.day(l.date.toString()) }, sum(l, w), below = w.day(l.date.toString()))
            BigButton(w.done, close)
        }
        return
    }
    Sheet(close, w.statement) {
        if (!s.isClear) Quiet(w.columnsUnknown)
        if (s.lines.isNotEmpty()) {
            Quiet(w.statementFound(s.lines.size, w.day(s.lines.minOf { it.date }.toString()), w.day(s.lines.maxOf { it.date }.toString())))
            for (l in s.lines.take(SHOWN)) Line(l.text.ifEmpty { "—" }, sum(l, w), below = time(l, w))
        } else if (s.isClear) {
            Quiet(w.statementEmpty, color = LocalPalette.current.bad)
        }
        if (s.unread > 0) Quiet(w.statementUnread(s.unread), color = LocalPalette.current.bad)
        if (s.noSigns) {
            Quiet(w.noSigns)
            Segments(listOf(false to w.expense, true to w.income), s.allCame, { s = s.copy(allCame = it) })
        }
        if (pointing) Columns(s) { s = it } else SmallButton(w.otherColumns, { pointing = true })
        if (s.lines.isNotEmpty()) {
            Cards(s, accounts)
            BigButton(w.takeStatement, {
                val taken = ui.model.statements.take(s, accounts.toMap())
                ui.took(w.statementTaken(taken.fresh, taken.known), taken.undo)
                foreign = taken.foreign
                if (foreign.isEmpty()) close()
                if (taken.fresh > 0) {
                    ui.go(Tab.OPERATIONS)
                    ui.sorting = true
                }
            }, enabled = s.cards.any { it in accounts })
        }
    }
}

private fun sum(l: StatementLine, w: Words): String {
    val c = l.currency ?: Currency.BASE
    val minor = l.amount.movePointRight(c.digits).toLong()
    return (if (minor > 0) "+" else "") + w.money(minor, c)
}

private fun time(l: StatementLine, w: Words) =
    listOfNotNull(w.day(l.date.toString()), l.time?.toString()?.take("00:00".length)).joinToString(", ")

/** Which account each card of the file is. A second tap leaves the card out. */
@Composable
private fun Cards(s: Statement, accounts: MutableMap<String, Account>) {
    val ui = LocalUi.current
    val w = ui.words
    for (card in s.cards) {
        remember(card) { ui.model.statements.account(card)?.let { accounts[card] = it } }
        val currency = s.lines.first { it.card == card }.currency
        val fits = Catalog.accounts(ui.books).filter { currency == null || it.currency == currency }
        Quiet(if (card.isEmpty()) w.whichAccountHere else "${w.whichAccountHere}: $card")
        AccountTiles(fits, accounts[card]?.id) { id ->
            if (accounts[card]?.id == id) accounts.remove(card) else accounts[card] = fits.first { it.id == id }
        }
    }
}

/** The person points at the columns by their names in the file. */
@Composable
private fun Columns(s: Statement, onChange: (Statement) -> Unit) {
    val w = LocalUi.current.words
    val split = Column.PAID in s.columns || Column.CAME in s.columns
    var two by remember { mutableStateOf(split) }
    val sums = if (two) listOf(Column.PAID to w.expense, Column.CAME to w.income) else listOf(Column.AMOUNT to w.amount)
    for ((column, name) in listOf(Column.DATE to w.date) + sums + (Column.TEXT to w.note)) {
        Quiet("$name:")
        Tiles(s.names, 2) { (i, title), m ->
            val on = s.columns[column] == i
            Choice(title, on, { onChange(s.with(column, i.takeIf { !on })) }, m)
        }
    }
    SmallButton(if (two) w.oneSum else w.twoSums, { two = !two }, Modifier.fillMaxWidth())
}
