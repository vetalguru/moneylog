package org.vetalguru.moneylog

import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import org.vetalguru.moneylog.ui.MoneylogApp

class MainActivity : ComponentActivity() {
    private val app get() = application as MoneylogApplication
    private val handler = Handler(Looper.getMainLooper())
    private var leftAt = 0L
    private var toAsk = false

    // While the app is on the screen it asks the server now and then.
    private val sync = object : Runnable {
        override fun run() {
            app.ui.model.everyMinute()
            handler.postDelayed(this, SYNC_EVERY_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        app.host.attach(this)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (app.ui.locked || !app.ui.back()) moveTaskToBack(true)
                }
            },
        )
        if (savedInstanceState == null) follow(intent)
        setContent {
            LeaveFieldWithKeyboard()
            // The list of recent apps shows no sums either.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                LaunchedEffect(app.ui.guarded) { setRecentsScreenshotEnabled(!app.ui.guarded) }
            }
            MoneylogApp(app.ui)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun follow(intent: Intent) {
        when (intent.action) {
            Reminder.OPEN -> {
                val operation = intent.data?.schemeSpecificPart
                if (operation == null) app.ui.goPayments() else app.ui.confirm(operation)
                // A button of a notice does not close it.
                getSystemService(NotificationManager::class.java).cancel(operation, Reminder.ID)
            }

            Widget.ENTRY -> app.ui.goEntry(intent.getStringExtra(Widget.ENTRY))
        }
    }

    override fun onStart() {
        super.onStart()
        val away = SystemClock.elapsedRealtime() - leftAt
        if (leftAt > 0 && away > if (app.host.isChoosing) CHOOSING_MS else AWAY_MS) app.ui.lock()
        app.host.isChoosing = false
        // Coming back from the question itself is no reason to ask again.
        toAsk = !app.host.guard.asking
        handler.post(sync)
    }

    override fun onResume() {
        super.onResume()
        if (toAsk && app.ui.locked) app.ui.unlock()
        toAsk = false
    }

    override fun onStop() {
        leftAt = SystemClock.elapsedRealtime()
        Widget.update(this)
        handler.removeCallbacks(sync)
        // The process may not live until the copy's minute is over.
        app.worker.execute { app.ui.model.copyNow() }
        super.onStop()
    }

    private companion object {
        const val SYNC_EVERY_MS = 60_000L

        /** How long the app may be out of sight before it asks again; longer when a picture is being looked for. */
        const val AWAY_MS = 60_000L
        const val CHOOSING_MS = 600_000L
    }
}

/**
 * A field whose keyboard was closed is left: no cursor blinks in it. The
 * focus goes to an empty spot, because Android 9 gives a cleared one back
 * to the first field, and the keyboard with it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeaveFieldWithKeyboard() {
    val nowhere = remember { FocusRequester() }
    val shown = WindowInsets.isImeVisible
    Box(Modifier.size(1.dp).focusRequester(nowhere).focusable())
    LaunchedEffect(shown) { if (!shown) nowhere.requestFocus() }
}
