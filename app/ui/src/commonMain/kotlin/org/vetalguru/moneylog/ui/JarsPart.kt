package org.vetalguru.moneylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.MonoJar
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.screens.Accounts
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.ReadyAccount

/** As long as a name may be. */
private const val MOST_NAME = 64

/** The jars of monobank, each with the account that it is here. */
@Composable
internal fun JarRows() {
    val ui = LocalUi.current
    val w = ui.words
    var open: MonoJar? by remember { mutableStateOf(null) }
    Heading(w.jar.jars)
    Quiet(w.jar.about)
    for (j in ui.bank.jars) {
        val here = ui.bank.jarLinks.find { it.jar == j.id }?.let { ui.books.account(it.account) }?.name
        val sum = w.money(j.balance, j.currency ?: Currency.BASE)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Line(j.title, "", Modifier.weight(1f), below = if (here == null) w.jar.holds(sum) else w.jar.isHere(here, sum))
            SmallButton(if (here == null) w.pickAccount else w.change, { open = j })
        }
    }
    open?.let { j -> JarSheet(j) { open = null } }
}

@Composable
private fun JarSheet(j: MonoJar, close: () -> Unit) {
    val ui = LocalUi.current
    val w = ui.words
    val now = ui.bank.jarLinks.find { it.jar == j.id }?.account
    fun link(account: String?) {
        ui.model.bank.linkJar(j.id, account)
        close()
    }

    // The bank's sum is what the person sees in the jar, so it is the balance of the new account from now on.
    fun make(book: String) {
        val name = j.title.take(MOST_NAME).trim().ifEmpty { w.jar.jars }
        val a = ui.model.guide.make(ReadyAccount(name, AccountType.DEPOSIT, j.currency!!), book)
        ui.model.store.save(a)
        val rate = Accounts.lastRate(ui.books, a.currency).replace(',', '.').toBigDecimalOrNull()?.let { Rate(a.currency, it) }
        (if (a.currency == Currency.BASE) Rate.BASE else rate)?.let {
            Accounts.count(ui.model.store, a, j.balance, it, LocalDate.now().toString())
        }
        link(a.id)
    }
    // A card fills the jar, so the card itself is not it.
    val cards = ui.bank.links.map { it.account }
    val fit = Catalog.accounts(ui.books).filter { it.currency == j.currency && it.type != AccountType.LOAN && it.id !in cards }
    Sheet(close, j.title) {
        Quiet(w.whichAccountHere)
        AccountTiles(fit, now) { link(it) }
        if (now == null) {
            Quiet(w.jar.makeNew)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton(w.jar.ofMine, { make(ui.books.mine!!) }, Modifier.weight(1f))
                SmallButton(w.jar.ofFamily, { make(ui.books.family!!) }, Modifier.weight(1f))
            }
        } else {
            SmallButton(w.stopUsing, { link(null) })
        }
    }
}
