package org.vetalguru.moneylog

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import java.io.IOException
import org.vetalguru.moneylog.client.Backup
import org.vetalguru.moneylog.client.BackupFolder
import org.vetalguru.moneylog.ui.Host

/** Files through the system's own chooser: the app needs no access to storage. */
class AndroidHost(private val context: Context) : Host {
    override val isPhone = true
    override val version: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    override val language: String get() = context.resources.configuration.locales[0].language

    private var create: ActivityResultLauncher<String>? = null
    private var open: ActivityResultLauncher<Array<String>>? = null
    private var pick: ActivityResultLauncher<Uri?>? = null
    private var allow: ActivityResultLauncher<String>? = null
    private var onPicked: ((String) -> Unit)? = null
    private var toSave: Pair<String, (Boolean) -> Unit>? = null
    private var onOpened: ((String) -> Unit)? = null

    /** Before the activity starts. */
    fun attach(activity: ComponentActivity) {
        create = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val (text, done) = toSave ?: return@registerForActivityResult
            toSave = null
            if (uri != null) done(write(uri, text))
        }
        open = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val done = onOpened
            onOpened = null
            // An unreadable file is an empty one: the app says that it is not a copy.
            if (uri != null) done?.invoke(read(uri))
        }
        // A no is fine: the payments still wait in the app.
        allow = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
        pick = activity.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            val done = onPicked
            onPicked = null
            if (uri != null) {
                // For good, not only until the phone restarts.
                val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, both)
                done?.invoke(uri.toString())
            }
        }
    }

    override fun saveFile(name: String, text: String, done: (Boolean) -> Unit) {
        toSave = text to done
        create?.launch(name)
    }

    override fun openFile(done: (String) -> Unit) {
        onOpened = done
        open?.launch(arrayOf("*/*"))
    }

    override fun copySecret(text: String) {
        val clip = ClipData.newPlainText("moneylog", text)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    override fun allowReminders() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) allow?.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun pickFolder(done: (String) -> Unit) {
        onPicked = done
        pick?.launch(null)
    }

    override fun open(id: String): BackupFolder = SafFolder(context.contentResolver, Uri.parse(id))

    /** `Documents/moneylog` from `.../tree/primary:Documents/moneylog`. */
    override fun label(id: String): String {
        val doc = Uri.decode(id.substringAfterLast("/tree/", id))
        return doc.substringAfter(':').ifEmpty { doc.substringBefore(':') }
    }

    private fun write(uri: Uri, text: String): Boolean = try {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
    } catch (_: IOException) {
        false
    }

    private fun read(uri: Uri): String = try {
        context.contentResolver.openInputStream(uri)?.use { Backup.text(it.readBytes()) }.orEmpty()
    } catch (_: IOException) {
        ""
    }
}
