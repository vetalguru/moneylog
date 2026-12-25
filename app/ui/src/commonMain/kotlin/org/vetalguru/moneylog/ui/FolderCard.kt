package org.vetalguru.moneylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A folder on a NAS or a server: how the devices are to meet. */
@Composable
fun MeetForm() {
    val w = LocalUi.current.words
    var server by remember { mutableStateOf(false) }
    Segments(listOf(false to w.folder, true to w.server), server, { server = it })
    Quiet(if (server) w.serverText else w.folderText)
    if (server) ConnectForm() else FolderForm()
}

/** The folder's address and a sign-in; the code only where the folder has records already. */
@Composable
private fun FolderForm() {
    val ui = LocalUi.current
    val w = ui.words
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val ready = address.isNotBlank() && !ui.folder.running && (!ui.isNew || code.isNotBlank())
    val connect = { if (ready) ui.model.folder.connect(address, user, password, code) }
    Input(address, { address = it }, w.folderAddress)
    Quiet(w.folderAddressHint)
    Input(user, { user = it }, w.folderUser)
    Input(password, { password = it }, w.password, password = true)
    Input(code, { code = it }, w.folderCode, onDone = connect)
    if (!ui.isNew) Quiet(w.folderCodeHint)
    ui.folder.problem?.let { Quiet(w.problem(it), color = LocalPalette.current.bad) }
    BigButton(if (ui.folder.running) w.syncing else w.connect, connect, enabled = ready)
}

/** The connected folder. */
@Composable
fun FolderCard() {
    val ui = LocalUi.current
    val w = ui.words
    val s = ui.folder
    Card {
        Heading(w.folder)
        Line(s.address.orEmpty(), "", below = s.user)
        Quiet(folderLine(s, w), color = if (s.problem == null) LocalPalette.current.mute else LocalPalette.current.bad)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(w.syncNow, { ui.model.folder.syncNow() }, Modifier.weight(1f), enabled = !s.running)
            SmallButton(w.disconnect, { ui.model.folder.disconnect() }, Modifier.weight(1f))
        }
        Quiet(w.folderDisconnectText)
        Code(s.code, s.fresh)
    }
}

@Composable
private fun Code(code: String, fresh: Boolean) {
    val ui = LocalUi.current
    val w = ui.words
    var asked by remember { mutableStateOf(false) }
    if (!fresh && !asked) return SmallButton(w.showCode, { asked = true })
    Heading(w.codeForOthers)
    // Two lines of the same length: it is easier to check against a paper.
    Text(
        code.split('-').chunked(CODE_GROUPS).joinToString("\n") { it.joinToString("-") },
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 26.sp,
    )
    Quiet(w.codeText)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SmallButton(w.copyCode, {
            ui.host.copySecret(code)
            ui.notice = Notice(w.codeCopied)
        }, Modifier.weight(1f))
        SmallButton(w.done, {
            asked = false
            ui.model.folder.codeSeen()
        }, Modifier.weight(1f))
    }
}

private const val CODE_GROUPS = 4
