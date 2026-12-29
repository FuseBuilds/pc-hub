package dev.pchub

import android.app.Activity
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keeps the app locked until your fingerprint, or the phone's PIN if the reader fails.
 * It locks every time the app leaves the screen, with no grace period.
 */
class Lock(private val activity: Activity) {
    var isOpen by mutableStateOf(false)
        private set

    private var asking: CancellationSignal? = null
    private var steppedOutAt: Long? = null

    /** Call just before opening the QR scanner or the Windows App picker. Coming straight back does not lock the app. */
    fun steppingOut() {
        if (isOpen) steppedOutAt = SystemClock.elapsedRealtime()
    }

    /** Call when the app comes back on screen. Asks for a fingerprint if it is locked. */
    fun returned() {
        val left = steppedOutAt
        steppedOutAt = null
        if (left != null && SystemClock.elapsedRealtime() - left > ERRAND_MS) isOpen = false
        if (!isOpen) ask()
    }

    /** Call when the app leaves the screen. */
    fun left() {
        if (steppedOutAt == null) isOpen = false
    }

    fun ask() = prompt("Unlock PC Hub") { isOpen = true }

    /** Asks for the fingerprint again, for a password that was saved or opened too long after the last one. */
    fun confirm(then: () -> Unit) = prompt("Use the saved Windows password", then)

    private fun prompt(title: String, then: () -> Unit) {
        if (asking != null) return
        val signal = CancellationSignal()
        asking = signal
        BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
            .authenticate(
                signal,
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        asking = null
                        then()
                    }

                    override fun onAuthenticationError(code: Int, message: CharSequence) {
                        asking = null
                    }
                },
            )
    }

    private companion object {
        /** Long enough to scan a code or pick a PC. */
        const val ERRAND_MS = 2 * 60 * 1000L
    }
}
