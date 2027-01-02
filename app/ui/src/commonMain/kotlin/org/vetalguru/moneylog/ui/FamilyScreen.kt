package org.vetalguru.moneylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.screens.Debt
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.FamilyView
import org.vetalguru.moneylog.screens.Settling
import org.vetalguru.moneylog.screens.Words

/** Who owes what. Each debt is a card of its own: none is taken off another. */
@Composable
fun FamilyScreen(modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val view = remember(ui.books) { FamilyView(ui.books) }
    var settling: Debt? by remember { mutableStateOf(null) }
    Page(modifier) {
        ScreenTitle(w.family)
        if (view.debts.isEmpty()) {
            Card {
                Heading(w.nobodyOwes)
                Quiet(w.nobodyOwesText)
            }
        }
        for (d in view.debts) DebtCard(d, view) { settling = d }
        if (view.toSetOff > 0) {
            Card {
                Quiet(w.between.setOffText)
                SmallButton(w.between.setOff(w.money(view.toSetOff)), { ui.model.setOff()?.let { ui.took(w.between.setOffDone, it) } })
            }
        }
        if (view.earlyGifts.isNotEmpty()) EarlyGifts(view.earlyGifts)
        if (view.given.isNotEmpty()) {
            Card {
                Heading(w.contributions)
                for ((person, sum) in view.given) Line(person.name, w.money(sum))
            }
        }
    }
    settling?.let { SettleSheet(it) { settling = null } }
}

private fun title(d: Debt, w: Words) = when (d.kind) {
    Claim.BACK -> w.familyOwes(d.person.name)
    Claim.PLEDGE -> w.pledged(d.person.name)
    Claim.BORROW -> w.borrowed(d.person.name)
}

private fun action(d: Debt, w: Words) = when (d.kind) {
    Claim.BACK -> w.settle
    Claim.PLEDGE -> w.passOn
    Claim.BORROW -> w.giveBack
}

@Composable
private fun DebtCard(d: Debt, view: FamilyView, onSettle: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    // Orange: the family is to pay. Blue: a person is.
    val family = d.kind == Claim.BACK
    Card(color = if (family) p.sharedSoft else p.mineSoft) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title(d, w), fontWeight = FontWeight.SemiBold, color = if (family) p.sharedText else p.mineText)
                Text(w.money(d.amount), fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold)
            }
            if (d.amount > 0 && (d.mine || d.kind != Claim.BORROW)) {
                SmallButton(action(d, w), onSettle, color = if (family) p.shared else p.mine, textColor = Color.White)
            }
        }
        if (d.kind == Claim.PLEDGE) {
            for (s in view.openShares(d.person.id)) Line(s.name.ifEmpty { w.income }, w.money(s.left), below = w.nearDay(s.date))
        }
    }
}

/** Sorted from the newest back, a transfer to the family comes before the income that it is the share of. */
@Composable
private fun EarlyGifts(gifts: List<Tx>) {
    val ui = LocalUi.current
    val w = ui.words
    Card {
        Quiet(w.between.earlyGifts)
        for (t in gifts.take(FEW)) {
            val sum = t.lines.filter { it.acc.isAccount }.sumOf { -it.value }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Line(w.money(sum), "", Modifier.weight(1f), below = w.nearDay(t.date))
                SmallButton(w.between.isShare, { ui.took(w.between.countedAsShare, ui.model.asShare(t)) })
            }
        }
    }
}

private const val FEW = 5

@Composable
private fun SettleSheet(d: Debt, onClose: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    val accounts = hryvnias(ui.books)
    val mine = accounts.filter { it.book == ui.books.mine }
    val common = accounts.filter { it.book == ui.books.family }
    var text by remember { mutableStateOf(Entry.typed(d.amount, Currency.BASE)) }
    var own by remember { mutableStateOf(mine.firstOrNull()?.id) }
    var shared by remember { mutableStateOf(common.firstOrNull()?.id) }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    var picking by remember { mutableStateOf(false) }
    val amount = Amounts.parse(text)
    val plan = remember(text, own, shared, date, ui.books) {
        val to = shared?.let(ui.books::account)?.ref
        if (amount == null || to == null) {
            null
        } else {
            val facts = Facts(ui.model.store.newOperationId(), date)
            Settling.settle(
                ui.books,
                ui.model.store.rules(),
                d,
                facts,
                own?.let(ui.books::account)?.ref,
                to,
                amount,
                ui.model.store::newOperationId,
            )
        }
    }
    Sheet(onClose, title(d, w)) {
        Input(text, { text = it }, w.amount, number = true, suffix = "₴")
        if (amount != null && amount > d.amount) Quiet(w.settleTooMuch, color = p.bad)
        if (d.mine) {
            Quiet(w.myAccount)
            AccountTiles(mine, own) { own = it }
        }
        Quiet(w.commonAccount)
        AccountTiles(common, shared) { shared = it }
        SmallButton(w.nearDay(date), { picking = true })
        BigButton(action(d, w), {
            plan?.let(ui.model.store::saveAll)
            onClose()
        }, enabled = plan != null)
    }
    if (picking) {
        DayPicker(date, { picking = false }, recent = true) {
            date = it
            picking = false
        }
    }
}
