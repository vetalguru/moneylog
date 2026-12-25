package org.vetalguru.moneylog

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalFocusManager
import org.vetalguru.moneylog.ui.MoneylogApp

class MainActivity : ComponentActivity() {
    private val app get() = application as MoneylogApplication
    private val handler = Handler(Looper.getMainLooper())

    // While the app is on the screen it asks the server now and then.
    private val sync = object : Runnable {
        override fun run() {
            app.ui.model.syncNow()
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
                    if (!app.ui.back()) moveTaskToBack(true)
                }
            },
        )
        setContent {
            LeaveFieldWithKeyboard()
            MoneylogApp(app.ui)
        }
    }

    override fun onStart() {
        super.onStart()
        handler.post(sync)
    }

    override fun onStop() {
        handler.removeCallbacks(sync)
        // The process may not live until the copy's minute is over.
        app.worker.execute { app.ui.model.copyNow() }
        super.onStop()
    }

    private companion object {
        const val SYNC_EVERY_MS = 60_000L
    }
}

/** A field whose keyboard was closed is left: no cursor blinks in it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeaveFieldWithKeyboard() {
    val focus = LocalFocusManager.current
    val shown = WindowInsets.isImeVisible
    LaunchedEffect(shown) { if (!shown) focus.clearFocus() }
}
