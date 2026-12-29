package dev.pchub

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking

/** Lets adb try the shutdown sign-in against a test server that runs a harmless command. Debug builds only. */
class SshTestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        thread {
            val result = runCatching {
                runBlocking {
                    Network.shutDown("127.0.0.1", intent.getStringExtra("hostKey")!!, intent.getIntExtra("port", 2222), intent.getStringExtra("user")!!)
                }
            }
            Log.i("PcHubTest", result.fold({ "OK: ${it.trim()}" }, { "REFUSED: $it" }))
            pending.finish()
        }
    }
}
