package org.vetalguru.moneylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import org.vetalguru.moneylog.client.MonoAccount
import org.vetalguru.moneylog.screens.BankProblem
import org.vetalguru.moneylog.screens.Catalog

private const val TOKEN_PAGE = "https://api.monobank.ua/"

/** Settings: purchases from monobank. */
@Composable
fun BankCard() {
    val ui = LocalUi.current
    val w = ui.words
    val b = ui.bank
    var open: MonoAccount? by remember { mutableStateOf(null) }
    Card {
        Heading(w.monobank)
        b.problem?.let { Quiet(if (it == BankProblem.BAD_TOKEN) w.badToken else w.bankUnreachable, color = LocalPalette.current.bad) }
        if (!b.connected) {
            TokenForm()
            return@Card
        }
        Quiet(if (b.behind && b.links.isNotEmpty()) w.bankCatchingUp else w.bankPick)
        for (a in b.accounts) {
            val here = b.links.find { it.mono == a.id }?.let { ui.books.account(it.account) }?.name
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Line(monoName(a), "", Modifier.weight(1f), below = here ?: w.notUsed)
                SmallButton(if (here == null) w.pickAccount else w.change, { open = a })
            }
        }
        if (b.problem == BankProblem.BAD_TOKEN) TokenForm()
        SmallButton(w.disconnect, { ui.model.bank.disconnect() })
    }
    open?.let { a -> LinkSheet(a) { open = null } }
}

private fun monoName(a: MonoAccount) = listOf(a.type, a.currency?.sign.orEmpty(), if (a.card.isEmpty()) "" else "•• ${a.card}").filter {
    it.isNotEmpty()
}.joinToString(" ")

@Composable
private fun TokenForm() {
    val ui = LocalUi.current
    val w = ui.words
    val uri = LocalUriHandler.current
    var token by remember { mutableStateOf("") }
    val connect = {
        ui.model.bank.connect(token)
        token = ""
    }
    Quiet(w.tokenText)
    SmallButton(w.getToken, { uri.openUri(TOKEN_PAGE) })
    Input(token, { token = it }, w.token, password = true, onDone = connect)
    BigButton(if (ui.bank.running) w.syncing else w.connect, connect, enabled = token.isNotBlank() && !ui.bank.running)
}

/** Which account here it is, and from which day to take its purchases. */
@Composable
private fun LinkSheet(a: MonoAccount, close: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val today = LocalDate.now()
    var since by remember { mutableStateOf(today.withDayOfMonth(1)) }
    var account by remember { mutableStateOf(ui.bank.links.find { it.mono == a.id }?.account) }
    Sheet(close, monoName(a)) {
        Quiet(w.whichAccountHere)
        AccountTiles(Catalog.accounts(ui.books).filter { it.currency == a.currency }, account) { account = it }
        Quiet(w.sinceWhen)
        Segments(
            listOf(today to w.today, today.withDayOfMonth(1) to w.monthStart, today.minusMonths(THREE) to w.threeMonths).distinctBy {
                it.first
            },
            since,
            { since = it },
        )
        BigButton(w.done, {
            ui.model.bank.link(a.id, account, since.atStartOfDay(ZoneId.systemDefault()).toEpochSecond())
            close()
        }, enabled = account != null)
        if (ui.bank.links.any { it.mono == a.id }) {
            SmallButton(w.stopUsing, {
                ui.model.bank.link(a.id, null, 0)
                close()
            })
        }
    }
}

private const val THREE = 3L
