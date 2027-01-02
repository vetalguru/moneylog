package org.vetalguru.moneylog

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import org.vetalguru.moneylog.ui.Guard

/** Android's own question: the app sees only the answer, never a fingerprint or a PIN. */
class PhoneGuard(private val context: Context) : Guard {
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private var activity: ComponentActivity? = null
    private var confirm: ActivityResultLauncher<Intent>? = null
    private var onAnswer: ((Boolean) -> Unit)? = null

    /** The question is on the screen. */
    val asking: Boolean get() = onAnswer != null

    override val ready: Boolean get() = keyguard.isDeviceSecure

    /** Before the activity starts. */
    fun attach(activity: ComponentActivity) {
        this.activity = activity
        // A question of an activity that is gone has no answer.
        onAnswer = null
        confirm = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            answer(it.resultCode == Activity.RESULT_OK)
        }
    }

    override fun ask(title: String, done: (Boolean) -> Unit) {
        if (asking || !ready) return
        onAnswer = done
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) prompt(title) else screen(title)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun prompt(title: String) {
        val on = activity ?: return answer(false)
        BiometricPrompt.Builder(on).setTitle(title)
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            .build()
            .authenticate(
                CancellationSignal(),
                context.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = answer(true)

                    // Closed by the person too. A finger that was not known is no end: the system asks on.
                    override fun onAuthenticationError(code: Int, words: CharSequence) = answer(false)
                },
            )
    }

    // Before Android 11 a prompt of the system takes no PIN, and this screen takes both.
    @Suppress("DEPRECATION")
    private fun screen(title: String) {
        val intent = keyguard.createConfirmDeviceCredentialIntent(title, null)
        if (intent == null) answer(false) else confirm?.launch(intent)
    }

    private fun answer(yes: Boolean) {
        val done = onAnswer
        onAnswer = null
        done?.invoke(yes)
    }
}
