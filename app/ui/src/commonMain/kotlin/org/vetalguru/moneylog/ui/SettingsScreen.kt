package org.vetalguru.moneylog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.vetalguru.moneylog.client.Category
import org.vetalguru.moneylog.client.Person
import org.vetalguru.moneylog.screens.Catalog
import org.vetalguru.moneylog.screens.Words

@Composable
fun SettingsScreen(modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    Page(modifier) {
        Title(w.settings)
        SyncCard()
        CopyCard()
        BankCard()
        StatementCard()
        FamilyCard()
        CategoriesCard()
        if (ui.host.isPhone) RemindersCard()
        ui.host.guard?.let { GuardCard(it) }
        Card {
            Heading(w.guide)
            Quiet(w.guideText)
            SmallButton(w.guideOpen, ui.model.guide::open)
        }
        Card {
            Heading(w.language)
            LanguagePick()
            Heading(w.theme)
            Segments(listOf(null to w.asInSystem, "light" to w.light, "dark" to w.dark), ui.theme, { ui.model.theme = it })
        }
        Quiet("moneylog, ${w.version.lowercase()} ${ui.host.version}")
    }
}

/** The system's language, or one of ours, each named in itself. */
@Composable
fun LanguagePick() {
    val ui = LocalUi.current
    Tiles(listOf<Pair<String?, String>>(null to ui.words.asInSystem) + Words.languages, 2) { (code, name), m ->
        Choice(name, code == ui.language, { ui.model.language = code }, m)
    }
}

/** The way the devices meet: the one that is connected, or a choice of one. */
@Composable
private fun SyncCard() {
    val ui = LocalUi.current
    when {
        ui.sync.server != null -> ServerCard()
        ui.folder.address != null -> FolderCard()
        else -> Card {
            Heading(ui.words.sameRecords)
            MeetForm()
        }
    }
}

@Composable
private fun ServerCard() {
    val ui = LocalUi.current
    val w = ui.words
    val s = ui.sync
    Card {
        Heading(w.server)
        Line(s.server.orEmpty(), "", below = s.login)
        Quiet(syncLine(s, w), color = if (s.problem == null) LocalPalette.current.mute else LocalPalette.current.bad)
        if (s.problem == org.vetalguru.moneylog.screens.SyncProblem.SIGN_IN_AGAIN) ConnectForm()
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(w.syncNow, { ui.model.syncNow() }, Modifier.weight(1f), enabled = !s.running)
            SmallButton(w.disconnect, { ui.model.disconnect() }, Modifier.weight(1f))
        }
        Quiet(w.disconnectText)
    }
}

/** The server's address and a sign-in. The password goes to the server and is not kept. */
@Composable
fun ConnectForm() {
    val ui = LocalUi.current
    val w = ui.words
    var address by remember { mutableStateOf(ui.sync.server.orEmpty()) }
    var login by remember { mutableStateOf(ui.sync.login.orEmpty()) }
    var password by remember { mutableStateOf("") }
    // It stays typed until the form closes: no network is no reason to type it again.
    val connect = { ui.model.connect(address, login, password) }
    Input(address, { address = it }, w.address)
    Input(login, { login = it }, w.login)
    Input(password, { password = it }, w.password, password = true, onDone = connect)
    ui.sync.problem?.let { Quiet(w.problem(it), color = LocalPalette.current.bad) }
    val ready = address.isNotBlank() && login.isNotBlank() && password.isNotEmpty() && !ui.sync.running
    BigButton(if (ui.sync.running) w.syncing else w.connect, connect, enabled = ready)
}

@Composable
private fun CopyCard() {
    val ui = LocalUi.current
    val w = ui.words
    val today = LocalDate.now()
    fun save(name: String, text: String) = ui.host.saveFile(name, text) { if (it) ui.notice = Notice(w.copySaved) }
    Card {
        Heading(w.copy)
        Quiet(w.copyText)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(w.saveCopy, { save("moneylog-$today.json", ui.model.copyText()) }, Modifier.weight(1f))
            SmallButton(w.loadCopy, { loadCopy(ui) }, Modifier.weight(1f))
        }
        SmallButton(w.exportTable, { save("moneylog-$today.csv", ui.model.table(w)) })
        AutoCopy()
    }
}

/** Copies that make themselves, into a folder that outlives the app. */
@Composable
private fun AutoCopy() {
    val ui = LocalUi.current
    val w = ui.words
    val c = ui.copy
    Heading(w.autoCopy)
    if (c.folder == null) {
        Quiet(w.autoCopyText)
        SmallButton(w.pickFolder, { ui.host.pickFolder(ui.model::pickFolder) })
        return
    }
    Text(c.folder!!, fontWeight = FontWeight.SemiBold)
    if (c.failed) Quiet(w.copyFailed, color = LocalPalette.current.bad) else c.last?.let { Quiet(w.lastCopy(clock(it, w))) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton(w.pickFolder, { ui.host.pickFolder(ui.model::pickFolder) }, Modifier.weight(1f))
        SmallButton(w.stopCopies, { ui.model.pickFolder(null) }, Modifier.weight(1f))
    }
}

/** Asks for a file and takes it in. */
internal fun loadCopy(ui: Ui) = ui.host.openFile { file ->
    val n = ui.model.loadCopy(file)
    ui.notice = Notice(if (n == null) ui.words.notACopy else ui.words.loaded(n))
}

@Composable
private fun FamilyCard() {
    val ui = LocalUi.current
    val w = ui.words
    var share by remember(ui.books.sharePercent) { mutableStateOf(ui.books.sharePercent.toString()) }
    var open: Person? by remember { mutableStateOf(null) }
    Card {
        Heading(w.people)
        for (person in ui.books.people) {
            Line(
                person.name,
                "",
                Modifier.clickable(role = Role.Button) {
                    open = person
                }.padding(vertical = 6.dp),
            )
        }
        SmallButton(w.newPerson, { open = Person(ui.model.store.newOperationId(), "") })
        Input(share, { share = it.filter(Char::isDigit).take(3) }, w.shareQuestion, number = true, suffix = "%")
        val percent = share.toIntOrNull()
        if (percent != null && percent != ui.books.sharePercent) SmallButton(w.saveChange, { ui.model.sharePercent = percent })
    }
    open?.let { person ->
        NameSheet(person.name, w.newPerson, { open = null }) { ui.model.store.save(person.copy(name = it)) }
    }
}

@Composable
private fun GuardCard(guard: Guard) {
    val ui = LocalUi.current
    val w = ui.words.guard
    Card {
        Heading(w.title)
        Quiet(w.about)
        if (guard.ready) SmallButton(if (ui.guarded) w.off else w.on, { ui.guard(!ui.guarded) }) else Quiet(w.noLock)
    }
}

@Composable
private fun RemindersCard() {
    val ui = LocalUi.current
    val w = ui.words
    var sum by remember { mutableStateOf(ui.model.coming.sumInReminder) }
    Card {
        Heading(w.reminders)
        Quiet(w.remindersText)
        SmallButton(if (sum) w.hideSum else w.showSum, {
            sum = !sum
            ui.model.coming.sumInReminder = sum
        })
    }
}

@Composable
private fun CategoriesCard() {
    val ui = LocalUi.current
    val w = ui.words
    var open: Category? by remember { mutableStateOf(null) }
    Card {
        for (income in listOf(false, true)) {
            Heading("${w.categories}: " + if (income) w.income.lowercase() else w.expense.lowercase())
            Tiles(Catalog.categories(ui.books, income, hidden = true), 4) { c, m ->
                Choice(c.name, false, {
                    open = c
                }, m, icon = c.icon ?: "other", below = if (c.hidden) w.hide.lowercase() else null, minHeight = 62.dp)
            }
            SmallButton(w.newCategory, { open = Category(ui.model.store.newOperationId(), "", "", income) })
        }
    }
    open?.let { c ->
        NameSheet(c.name, w.newCategory, { open = null }, extra = {
            if (c.name.isNotEmpty()) {
                SmallButton(if (c.hidden) w.show else w.hide, {
                    Catalog.save(ui.model.store, c.id, c.name, c.income, c.icon, !c.hidden)
                    open = null
                })
            }
        }) { Catalog.save(ui.model.store, c.id, it, c.income, c.icon, c.hidden) }
    }
}

@Composable
private fun NameSheet(before: String, title: String, onClose: () -> Unit, extra: @Composable () -> Unit = {}, onSave: (String) -> Unit) {
    val ui = LocalUi.current
    var name by remember { mutableStateOf(before) }
    val save = {
        if (name.isNotBlank()) {
            onSave(name.trim())
            onClose()
        }
    }
    Sheet(onClose, before.ifEmpty { title }) {
        Input(name, { name = it }, ui.words.name, onDone = save)
        BigButton(ui.words.saveChange, save, enabled = name.isNotBlank())
        extra()
    }
}
