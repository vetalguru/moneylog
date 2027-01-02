package org.vetalguru.moneylog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import org.vetalguru.moneylog.screens.FolderState
import org.vetalguru.moneylog.screens.Scope
import org.vetalguru.moneylog.screens.SyncState
import org.vetalguru.moneylog.screens.Words

private val WIDE = 840.dp

/** A computer's window: everything is in the side bar. */
val LocalWide = staticCompositionLocalOf { false }
private const val NOTICE_MS = 6000L

/** The whole app: a phone's tabs in a narrow window, a computer's table in a wide one. */
@Composable
fun MoneylogApp(ui: Ui) {
    MoneylogTheme(ui.theme) {
        CompositionLocalProvider(LocalUi provides ui) {
            if (ui.locked) return@CompositionLocalProvider Locked()
            BoxWithConstraints(Modifier.fillMaxSize().background(LocalPalette.current.background).safeDrawingPadding()) {
                val wide = maxWidth >= WIDE
                val tabs = !wide && !ui.isNew && ui.guide == null
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            ui.isNew -> WelcomeScreen(Modifier.widthIn(max = 520.dp).align(Alignment.TopCenter))
                            ui.guide != null -> GuideScreen(ui.guide!!, Modifier.widthIn(max = 520.dp).align(Alignment.TopCenter))
                            wide -> CompositionLocalProvider(LocalWide provides true) { WideApp() }
                            else -> PhoneApp()
                        }
                    }
                    // In a row of its own: over the screen it would hide the buttons under it.
                    NoticeBar(Modifier.align(Alignment.CenterHorizontally))
                    if (tabs) TabBar()
                }
                ui.open?.let { OperationSheet(it) }
                ui.sortEntry?.let { SortSheet(it) }
                ui.payment?.let { PaymentSheet(it) }
                ui.counting?.let { CountSheet(it) }
            }
        }
    }
}

/** In place of everything, with no sum and no name. */
@Composable
private fun Locked() {
    val ui = LocalUi.current
    Column(
        Modifier.fillMaxSize().background(LocalPalette.current.background).safeDrawingPadding().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Title(ui.words.guard.closed)
        BigButton(ui.words.guard.open, ui::unlock, Modifier.widthIn(max = 320.dp))
    }
}

@Composable
private fun PhoneApp() {
    val ui = LocalUi.current
    when (ui.tab) {
        Tab.ENTRY -> EntryScreen(ui.entry, { ui.entry = it }, Modifier.fillMaxSize()) { ui.record(ui.entry) }
        Tab.OPERATIONS -> if (ui.sorting) InboxScreen(Modifier.fillMaxSize()) else OperationsScreen(Modifier.fillMaxSize())
        Tab.BUDGET -> BudgetScreen(Modifier.fillMaxSize())
        Tab.FAMILY -> FamilyScreen(Modifier.fillMaxSize())
        Tab.ACCOUNTS -> AccountsScreen(Modifier.fillMaxSize())
        Tab.SETTINGS -> SettingsScreen(Modifier.fillMaxSize())
    }
}

@Composable
private fun TabBar() {
    val ui = LocalUi.current
    val p = LocalPalette.current
    Column(Modifier.background(p.card)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            for (t in Tab.entries.filter { it != Tab.SETTINGS }) {
                val on = ui.tab == t
                Column(
                    Modifier.weight(1f).clickable(role = Role.Tab) { ui.go(t) }.semantics { selected = on }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    val pill = if (on) p.line else Color.Transparent
                    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(pill).padding(horizontal = 16.dp, vertical = 3.dp)) {
                        LineIcon(t.icon, if (on) p.ink else p.mute)
                    }
                    Fitted(
                        t.name(ui.words),
                        if (on) p.ink else p.mute,
                        12.sp,
                        if (on) FontWeight.SemiBold else FontWeight.Normal,
                        Modifier.padding(horizontal = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WideApp() {
    val ui = LocalUi.current
    Row(Modifier.fillMaxSize()) {
        SideBar(Modifier.width(210.dp).fillMaxHeight())
        val body = Modifier.weight(1f).fillMaxHeight()
        when (ui.tab) {
            // The entry line stands over the table here, so there is no screen of its own.
            Tab.ENTRY, Tab.OPERATIONS ->
                if (ui.sorting) Column(body) { InboxScreen(Modifier.widthIn(max = 560.dp)) } else TableScreen(body)

            Tab.BUDGET -> Column(body) { BudgetScreen(Modifier.widthIn(max = if (ui.yearOpen) 1200.dp else 720.dp)) }

            Tab.FAMILY -> Column(body) { FamilyScreen(Modifier.widthIn(max = 720.dp)) }

            Tab.ACCOUNTS -> Column(body) { AccountsScreen(Modifier.widthIn(max = 720.dp)) }

            Tab.SETTINGS -> Column(body) { SettingsScreen(Modifier.widthIn(max = 720.dp)) }
        }
    }
}

@Composable
private fun SideBar(modifier: Modifier) {
    val ui = LocalUi.current
    val due = remember(ui.books) { ui.model.coming.due.size }
    val w = ui.words
    val p = LocalPalette.current
    Column(modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (t in Tab.entries.filter { it != Tab.ENTRY }) {
            val on = (ui.tab == t || (t == Tab.OPERATIONS && ui.tab == Tab.ENTRY)) && !(t == Tab.OPERATIONS && ui.sorting)
            SideItem(t.name(w), on, if (on) p.onInk else p.ink, if (on) p.ink else Color.Transparent) { ui.go(t) }
            if (t == Tab.BUDGET && due > 0) {
                SideItem(w.due(due), false, p.sharedText, p.sharedSoft) {
                    ui.goPayments()
                }
            }
            if (t == Tab.OPERATIONS && ui.inbox.isNotEmpty()) {
                val sorting = ui.sorting && (ui.tab == t || ui.tab == Tab.ENTRY)
                SideItem("${w.sort}: ${ui.inbox.size}", sorting, if (sorting) p.onInk else p.mineText, if (sorting) p.ink else p.mineSoft) {
                    ui.go(t)
                    ui.sorting = true
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        for ((s, name) in listOf(Scope.ALL to w.all, Scope.MINE to w.mine, Scope.SHARED to w.shared)) {
            val tone = when (s) {
                Scope.ALL -> p.ink
                Scope.MINE -> p.mineText
                Scope.SHARED -> p.sharedText
            }
            SideItem(name, ui.scope == s, tone, if (ui.scope == s) p.card else Color.Transparent) {
                ui.scope = s
                ui.go(Tab.OPERATIONS)
            }
        }
        Spacer(Modifier.weight(1f))
        Quiet(if (ui.folder.address != null) folderLine(ui.folder, w) else syncLine(ui.sync, w), Modifier.padding(12.dp))
    }
}

@Composable
private fun SideItem(text: String, on: Boolean, color: Color, background: Color, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(background)
            .clickable(role = Role.Tab, onClick = onClick).semantics { selected = on }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart,
    ) { Text(text, color = color, fontWeight = FontWeight.SemiBold) }
}

/** How the server is doing, in one line. */
fun syncLine(s: SyncState, w: Words): String = when {
    s.running -> w.syncing
    s.problem != null -> w.problem(s.problem!!)
    s.server == null -> w.notConnected
    s.waiting > 0 -> w.waiting(s.waiting)
    else -> s.last?.let { w.lastSync(clock(it, w)) }.orEmpty()
}

/** How the folder on a NAS is doing, in one line. */
fun folderLine(s: FolderState, w: Words): String = when {
    s.running -> w.syncing
    s.problem != null -> w.problem(s.problem!!)
    s.waiting > 0 -> w.waiting(s.waiting)
    else -> s.last?.let { w.lastSync(clock(it, w)) }.orEmpty()
}

internal fun clock(ms: Long, w: Words): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(w.clock, w.locale))

@Composable
private fun NoticeBar(modifier: Modifier) {
    val ui = LocalUi.current
    val n = ui.notice ?: return
    val p = LocalPalette.current
    LaunchedEffect(n) {
        delay(NOTICE_MS)
        if (ui.notice === n) ui.notice = null
    }
    Row(
        modifier.padding(horizontal = 16.dp, vertical = 8.dp).clip(RoundedCornerShape(16.dp)).background(p.ink)
            .padding(start = 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(n.text, color = p.onInk, modifier = Modifier.padding(vertical = 14.dp, horizontal = 0.dp).padding(end = 12.dp))
        n.action?.let { a ->
            SmallButton(a, {
                n.act()
                ui.notice = null
            }, color = Color.Transparent, textColor = p.onInk)
        }
    }
}
