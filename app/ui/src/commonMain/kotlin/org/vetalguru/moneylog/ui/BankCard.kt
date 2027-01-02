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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.vetalguru.moneylog.client.MonoAccount
import org.vetalguru.moneylog.client.MonoLink
import org.vetalguru.moneylog.screens.Accounts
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
            val link = b.links.find { it.mono == a.id }
            val here = link?.let { ui.books.account(it.account) }?.name
            val since = link?.let { w.day(dayOf(it.since).toString()) }.orEmpty()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Line(monoName(a), "", Modifier.weight(1f), below = here?.let { "$it, ${w.sinceDay(since)}" } ?: w.notUsed)
                SmallButton(if (here == null) w.pickAccount else w.change, { open = a })
            }
            if (here != null && link.isLoading) {
                Quiet(w.bankLoading(w.day(dayOf(link.have).toString()), since, link.requests))
            }
        }
        if (b.jars.isNotEmpty()) JarRows()
        if (b.problem == BankProblem.BAD_TOKEN) TokenForm()
        SmallButton(w.disconnect, { ui.model.bank.disconnect() })
    }
    open?.let { a -> LinkSheet(a) { open = null } }
}

private fun dayOf(seconds: Long): LocalDate = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).toLocalDate()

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
    val link = ui.bank.links.find { it.mono == a.id }
    // As it is now: opening this and tapping Done changes nothing.
    var since by remember { mutableStateOf(link?.let { dayOf(it.since) } ?: today.withDayOfMonth(1)) }
    var account by remember { mutableStateOf(link?.account) }
    val first = since.atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
    val next = account?.let { to ->
        val now = System.currentTimeMillis() / MS
        if (link?.account == to) link.startingAt(first, now) else MonoLink.from(a.id, to, first, now)
    }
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
        Day(w.startFrom, since, years = yearsBack(), last = today) { since = it }
        if (link != null && link.account == account && since != dayOf(link.since)) {
            Quiet(if (next!!.isLoading) w.sinceEarlier else w.sinceLater)
            if (next.isLoading && Accounts.holds(ui.books, link.account, link.have * MS)) Quiet(w.olderAndBalance)
        }
        if (next != null && next.requests > 1) Quiet(w.bankTakes(next.requests))
        BigButton(w.done, {
            ui.model.bank.link(a.id, account, first)
            close()
        }, enabled = account != null)
        if (link != null) {
            SmallButton(w.stopUsing, {
                ui.model.bank.link(a.id, null, 0)
                close()
            })
        }
    }
}

private const val THREE = 3L
private const val MS = 1000L
