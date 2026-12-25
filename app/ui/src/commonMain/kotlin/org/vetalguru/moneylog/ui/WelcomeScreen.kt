package org.vetalguru.moneylog.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import org.vetalguru.moneylog.client.Settings
import org.vetalguru.moneylog.screens.Words

/** The first start: a name is enough. No sign-in, no server. */
@Composable
fun WelcomeScreen(modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val w = ui.words
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var share by remember { mutableStateOf("0") }
    var someone by remember { mutableStateOf("") }
    var connecting by remember { mutableStateOf(false) }
    Page(modifier) {
        // Before the start: the first categories and accounts are named in it.
        Segments(Words.languages, w.locale.language, { ui.model.language = it })
        Title(w.welcome)
        Quiet(w.welcomeText)
        Card {
            Input(name, { name = it }, w.yourName)
            Input(share, { share = it.filter(Char::isDigit).take(3) }, w.shareQuestion, number = true, suffix = "%")
            Quiet(w.shareHint)
            Input(someone, { someone = it }, w.someoneElse)
            Quiet(w.someoneHint)
        }
        val percent = share.ifEmpty { "0" }.toInt()
        BigButton(
            w.start,
            {
                ui.model.start(w, name, percent, someone)
            },
            color = p.mine,
            textColor = Color.White,
            enabled =
                name.isNotBlank() && percent <= Settings.MAX_SHARE,
        )
        SmallButton(w.haveCopy, { loadCopy(ui) })
        // Loads the newest copy from it and goes on copying there.
        SmallButton(w.haveFolder, { ui.host.pickFolder(ui.model::pickFolder) })
        if (ui.copy.folder != null) Quiet(w.folderEmpty)
        SmallButton(w.haveServer, { connecting = !connecting })
        if (connecting) Card { ConnectForm() }
    }
}
