package org.vetalguru.moneylog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.screens.GuideStep

/** The guide after the first start. Every step can be passed by, and Settings open it again. */
@Composable
fun GuideScreen(step: GuideStep, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val guide = ui.model.guide
    // Each step starts from its top, however far the last one was scrolled.
    val scroll = key(step) { rememberScrollState() }
    Page(modifier, scroll = scroll) {
        Quiet(w.stepOf(step.ordinal + 1, GuideStep.entries.size))
        when (step) {
            GuideStep.ABOUT -> {
                Title(w.guide)
                AboutAccounts()
            }

            GuideStep.ACCOUNTS -> AccountsStep()

            GuideStep.MORE -> MoreStep()
        }
        val last = step == GuideStep.entries.last()
        BigButton(if (last) w.startUsing else w.next, guide::next)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (step.ordinal > 0) SmallButton(w.goBack, { guide.back() }, Modifier.weight(1f))
            if (!last) SmallButton(w.skipAll, guide::close, Modifier.weight(1f))
        }
    }
}

/** What an account is and what it is for. Stands on the accounts screen too. */
@Composable
internal fun AboutAccounts() {
    val w = LocalUi.current.words
    for ((name, text) in listOf(
        w.whatIsAccount to w.whatIsAccountText,
        w.whyAccounts to w.whyAccountsText,
        w.mineAndShared to w.mineAndSharedText,
    )) {
        Card {
            Heading(name)
            Text(text)
        }
    }
}

@Composable
private fun AccountsStep() {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    var open: Account? by remember { mutableStateOf(null) }
    var shared by remember { mutableStateOf(false) }
    Title(w.yourAccounts)
    Text(w.yourAccountsText)
    Segments(listOf(false to w.mine, true to w.shared), shared, { shared = it }, color = { if (it) p.shared else p.mine })
    val book = (if (shared) ui.books.family else ui.books.mine) ?: return
    BookCard(book, if (shared) w.shared else w.mine, if (shared) p.sharedText else p.mineText, more = false) { open = it }
    Card {
        Heading(w.addAccount)
        Tiles(ui.model.guide.ready(w), 3) { x, m ->
            Choice(x.name.ifEmpty { w.ownAccount }, false, { open = ui.model.guide.make(x, book) }, m)
        }
        Quiet(w.addAccountText)
    }
    RatesCard()
    open?.let { AccountSheet(it) { open = null } }
}

/** What else there is, each with a way to it. */
@Composable
private fun MoreStep() {
    val ui = LocalUi.current
    val w = ui.words
    Title(w.whatElse)
    Quiet(w.whatElseText)
    Card {
        More("entry", w.entry, w.aboutEntry) { ui.go(Tab.ENTRY) }
        More("operations", w.operations, w.aboutOperations) { ui.go(Tab.OPERATIONS) }
        More("budget", w.limits, w.aboutLimits) { ui.goPart(BudgetPart.LIMITS) }
        More("budget", w.plan, w.aboutPlan) { ui.goPart(BudgetPart.PLAN) }
        More("bills", w.payments, w.aboutPayments) { ui.goPart(BudgetPart.PAYMENTS) }
        More("budget", w.charts, w.aboutCharts) { ui.goPart(BudgetPart.CHARTS) }
        More("budget", w.outlook, w.aboutOutlook) { ui.goPart(BudgetPart.OUTLOOK) }
        More("gifts", w.goals, w.aboutGoals) { ui.goPart(BudgetPart.GOALS) }
        More("family", w.family, w.aboutFamily) { ui.go(Tab.FAMILY) }
        More("accounts", w.monobank, w.aboutBank) { ui.go(Tab.SETTINGS) }
        More("settings", w.autoCopy, w.aboutCopies) { ui.go(Tab.SETTINGS) }
        More("settings", w.sameRecords, w.aboutDevices) { ui.go(Tab.SETTINGS) }
    }
    if (ui.host.isPhone) {
        Card {
            Heading(w.widget)
            Quiet(w.aboutWidget)
        }
    }
}

@Composable
private fun More(icon: String, name: String, text: String, go: () -> Unit) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) {
            ui.model.guide.close()
            go()
        }.padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LineIcon(icon, p.ink)
        Column(Modifier.weight(1f)) {
            Text(name, fontWeight = FontWeight.SemiBold)
            Quiet(text)
        }
        LineIcon("forward", p.mute)
    }
}
