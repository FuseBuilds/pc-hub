package dev.pchub

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Lets adb check the Remote Desktop engine and its error messages with a made-up sign-in. Debug builds only. */
class DesktopTestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pc = SavedPc("000000000000", "Test", "Test", intent.getStringExtra("address")!!, "", certificate = intent.getStringExtra("certificate"))
        val desktop = Desktop(context.applicationContext, pc, SignIn("pchub-no-such-user", "made-up"), 1280, 720) {}
        desktop.start()
        MainScope().launch {
            var last: Desktop.State? = null
            withTimeoutOrNull(25.seconds) {
                while (last !is Desktop.State.Ended) {
                    if (desktop.state != last) Log.i("PcHubTest", "${desktop.state}".also { last = desktop.state })
                    if (last == Desktop.State.NewCertificate) desktop.answerCertificate(false)
                    delay(50.milliseconds)
                }
            } ?: Log.i("PcHubTest", "Gave up waiting")
            desktop.close()
            delay(2.seconds)
            Log.i("PcHubTest", "Freed without a crash")
        }
    }
}
