package org.vetalguru.moneylog

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import javax.imageio.ImageIO
import javax.swing.JFileChooser
import org.vetalguru.moneylog.client.Backup
import org.vetalguru.moneylog.client.BackupFolder
import org.vetalguru.moneylog.ui.Host

/** Files through the system's own dialogs. */
class DesktopHost : Host {
    override val isPhone = false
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
                Backup.text(file.readBytes())
            } catch (_: IOException) {
                ""
            },
        )
    }

    override fun copySecret(text: String) = Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)

    // On a computer they wait in the side bar.
    override fun allowReminders() = Unit

    override fun pickPicture(camera: Boolean, done: (ByteArray?) -> Unit) {
        val file = ask(FileDialog.LOAD, null) ?: return
        done(
            try {
                Pictures.small(file.readBytes())
            } catch (_: IOException) {
                null
            },
        )
    }

    override fun picture(jpeg: ByteArray): ImageBitmap? = try {
        ImageIO.read(jpeg.inputStream())?.toComposeImageBitmap()
    } catch (_: IOException) {
        null
    }

    override fun pickFolder(done: (String) -> Unit) {
        val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
        if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) done(chooser.selectedFile.path)
    }

    override fun open(id: String): BackupFolder = DiskFolder(File(id))
    override fun label(id: String): String = id

    private fun ask(mode: Int, name: String?): File? {
        val dialog = FileDialog(owner, "moneylog", mode)
        dialog.file = name
        dialog.isVisible = true
        return dialog.file?.let { File(dialog.directory, it) }
    }
}

/** A folder on a disk of this computer, or on a share that looks like one. */
class DiskFolder(private val dir: File) : BackupFolder {
    override fun list(): List<BackupFolder.Entry> {
        val files = dir.listFiles() ?: throw IOException("the folder can't be read")
        return files.filter { it.isFile }.map { BackupFolder.Entry(it.name, it.lastModified()) }
    }

    override fun read(name: String): ByteArray = File(dir, name).readBytes()

    override fun write(name: String, bytes: ByteArray) {
        // Whole or not at all.
        val part = File(dir, "$name.part")
        part.writeBytes(bytes)
        Files.move(part.toPath(), File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    override fun delete(name: String) {
        Files.deleteIfExists(File(dir, name).toPath())
    }
}
