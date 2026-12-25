package org.vetalguru.moneylog

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.io.IOException
import java.util.Locale
import org.vetalguru.moneylog.ui.Host

/** Files through the system's own dialogs. */
class DesktopHost : Host {
    var owner: Frame? = null

    override val version: String =
        DesktopHost::class.java.getResource("/moneylog-version.txt")?.readText()?.trim() ?: "dev"
    override val language: String get() = Locale.getDefault().language

    override fun saveFile(name: String, text: String, done: (Boolean) -> Unit) {
        val file = ask(FileDialog.SAVE, name) ?: return
        done(
            try {
                file.writeText(text)
                true
            } catch (_: IOException) {
                false
            },
        )
    }

    override fun openFile(done: (String) -> Unit) {
        val file = ask(FileDialog.LOAD, null) ?: return
        done(
            try {
                file.readText()
            } catch (_: IOException) {
                ""
            },
        )
    }

    private fun ask(mode: Int, name: String?): File? {
        val dialog = FileDialog(owner, "moneylog", mode)
        dialog.file = name
        dialog.isVisible = true
        return dialog.file?.let { File(dialog.directory, it) }
    }
}
