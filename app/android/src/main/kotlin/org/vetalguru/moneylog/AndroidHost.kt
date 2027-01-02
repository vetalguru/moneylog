package org.vetalguru.moneylog

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import org.vetalguru.moneylog.client.BackupFolder
import org.vetalguru.moneylog.ui.Host

/** Files through the system's own chooser: the app needs no access to storage. */
class AndroidHost(private val context: Context) : Host {
    override val isPhone = true
    override val version: String = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    override val language: String get() = context.resources.configuration.locales[0].language

    override val guard = PhoneGuard(context)

    /** A chooser of files or a camera that the app itself opened is over it. */
    var isChoosing = false

    private var create: ActivityResultLauncher<String>? = null
    private var open: ActivityResultLauncher<Array<String>>? = null
    private var pick: ActivityResultLauncher<Uri?>? = null
    private var allow: ActivityResultLauncher<String>? = null
    private var gallery: ActivityResultLauncher<PickVisualMediaRequest>? = null
    private var camera: ActivityResultLauncher<Uri>? = null
    private var onPicture: ((ByteArray?) -> Unit)? = null
    private var onPicked: ((String) -> Unit)? = null
    private var toSave: Pair<String, (Boolean) -> Unit>? = null
    private var onOpened: ((ByteArray) -> Unit)? = null

    /** Before the activity starts. */
    fun attach(activity: ComponentActivity) {
        guard.attach(activity)
        create = activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val (text, done) = toSave ?: return@registerForActivityResult
            toSave = null
            if (uri != null) done(write(uri, text))
        }
        open = activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val done = onOpened
            onOpened = null
            // An unreadable file is an empty one: the app says that it is not what it asked for.
            if (uri != null) done?.invoke(read(uri))
        }
        gallery = activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) took(uri) }
        camera = activity.registerForActivityResult(ActivityResultContracts.TakePicture()) { done -> if (done) took(photo()) }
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
        isChoosing = true
        create?.launch(name)
    }

    override fun openFile(done: (ByteArray) -> Unit) {
        onOpened = done
        isChoosing = true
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

    override fun pickPicture(camera: Boolean, done: (ByteArray?) -> Unit) {
        onPicture = done
        isChoosing = true
        try {
            if (camera) {
                this.camera?.launch(
                    photo(),
                )
            } else {
                gallery?.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        } catch (_: ActivityNotFoundException) {
            // A tablet with no camera app.
            done(null)
        }
    }

    // One place for all photos: the next one replaces the last.
    private fun photo(): Uri {
        val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.camera", file)
    }

    private fun took(uri: Uri) {
        val done = onPicture ?: return
        onPicture = null
        val photo = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (_: IOException) {
            null
        }
        File(context.cacheDir, "camera/photo.jpg").delete()
        done(photo?.let(Pictures::small))
    }

    override fun picture(jpeg: ByteArray): ImageBitmap? = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)?.asImageBitmap()

    override fun pickFolder(done: (String) -> Unit) {
        onPicked = done
        isChoosing = true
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

    private fun read(uri: Uri): ByteArray = try {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
    } catch (_: IOException) {
        ByteArray(0)
    }
}
