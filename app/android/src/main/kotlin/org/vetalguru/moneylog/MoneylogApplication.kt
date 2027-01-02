package org.vetalguru.moneylog

import android.app.Application
import android.content.Context
import android.os.Build
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.screens.AppModel
import org.vetalguru.moneylog.screens.LockedPrefs
import org.vetalguru.moneylog.screens.Outside
import org.vetalguru.moneylog.screens.Prefs
import org.vetalguru.moneylog.ui.Ui
import org.vetalguru.offlinesync.android.AndroidDb

/** Keeps the books open while the process lives: a turned phone loses nothing typed. */
class MoneylogApplication : Application() {
    val worker: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    val host by lazy { AndroidHost(this) }

    val ui by lazy {
        val store = Store(AndroidDb.open(this, "moneylog.db"))
        val model = AppModel(
            store,
            LockedPrefs(AndroidPrefs(this), KeystoreVault()),
            worker,
            deviceName = Build.MODEL ?: "Android",
            folders = host,
            outside = Outside(later = { ms, f -> worker.schedule(f, ms, TimeUnit.MILLISECONDS) }),
        )
        Ui(model, host)
    }

    override fun onCreate() {
        super.onCreate()
        Reminder.schedule(this)
    }
}

/** In the app's private storage; not in any copy. */
class AndroidPrefs(context: Context) : Prefs {
    private val prefs = context.getSharedPreferences("moneylog", Context.MODE_PRIVATE)

    override fun get(key: String): String? = prefs.getString(key, null)
    override fun set(key: String, value: String?) = prefs.edit().putString(key, value).apply()
}
