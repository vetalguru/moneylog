package org.vetalguru.moneylog

import android.app.Application
import android.content.Context
import android.os.Build
import java.util.concurrent.Executors
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.screens.AppModel
import org.vetalguru.moneylog.screens.Prefs
import org.vetalguru.moneylog.ui.Ui

/** Keeps the books open while the process lives: a turned phone loses nothing typed. */
class MoneylogApplication : Application() {
    val host by lazy { AndroidHost(this) }

    val ui by lazy {
        val store = Store(AndroidDb.open(this, "moneylog.db"))
        val model = AppModel(store, AndroidPrefs(this), Executors.newSingleThreadExecutor(), deviceName = Build.MODEL ?: "Android")
        Ui(model, host)
    }
}

/** In the app's private storage; not in any copy. */
class AndroidPrefs(context: Context) : Prefs {
    private val prefs = context.getSharedPreferences("moneylog", Context.MODE_PRIVATE)

    override fun get(key: String): String? = prefs.getString(key, null)
    override fun set(key: String, value: String?) = prefs.edit().putString(key, value).apply()
}
