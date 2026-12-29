package dev.pchub

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.pchub.ui.HomeScreen
import dev.pchub.ui.LinkQuestion
import dev.pchub.ui.LockScreen
import dev.pchub.ui.PcHubTheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val model: HomeModel by viewModels()
    private val lock = Lock(this)

    private var comingBack = false

    /** The PC whose shortcut is being picked in Windows App. */
    private var linking: String? = null

    /** What Windows App returned, waiting for you to confirm it is the right PC. */
    private var picked by mutableStateOf<Picked?>(null)

    private class Picked(val id: String, val shortcutName: String, val shortcut: String)

    private val askForNetwork = registerForActivityResult(RequestPermission()) { granted ->
        if (!granted) say("PC Hub can't see your PCs without local network access")
    }

    private val pickShortcut = registerForActivityResult(StartActivityForResult()) { result ->
        val id = linking ?: return@registerForActivityResult
        val shortcut = result.data?.getParcelableExtra(EXTRA_INTENT, Intent::class.java) ?: return@registerForActivityResult
        if (shortcut.component?.packageName != WINDOWS_APP) return@registerForActivityResult
        picked = Picked(id, result.data?.getStringExtra(EXTRA_NAME) ?: "an unnamed PC", shortcut.toUri(0))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        linking = savedInstanceState?.getString("linking")
        // The public half is not a secret. It is copied from here into phone.pub for the PC setup script.
        getExternalFilesDir(null)?.let { File(it, "phone.pub").writeText(PhoneKey.publicLine() + "\n") }
        // Keeps the list of PCs out of the recent apps screen.
        setRecentsScreenshotEnabled(false)
        val dark = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        setContent {
            PcHubTheme {
                if (!lock.isOpen) {
                    LockScreen(onUnlock = lock::ask)
                    return@PcHubTheme
                }
                LaunchedEffect(Unit) { askForNetworkOnce() }
                val toOpen = model.toOpen
                LaunchedEffect(toOpen) { if (toOpen != null) open(toOpen) }
                HomeScreen(
                    pcs = model.pcs,
                    selected = model.selected,
                    onSelect = model::select,
                    onPress = model::press,
                    onShutDown = model::shutDown,
                    onAdd = ::scan,
                    onLink = ::link,
                    onRename = model::rename,
                    onRemove = model::remove,
                )
                picked?.let { answer ->
                    LinkQuestion(
                        pcName = model.find(answer.id)?.name.orEmpty(),
                        shortcutName = answer.shortcutName,
                        onYes = {
                            model.link(answer.id, answer.shortcut)
                            picked = null
                        },
                        onNo = {
                            picked = null
                            link(answer.id)
                        },
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        comingBack = true
        model.clearNotes()
        model.startWatching()
    }

    override fun onResume() {
        super.onResume()
        // Only after a real return, so cancelling the fingerprint prompt does not bring it straight back.
        if (comingBack) lock.returned()
        comingBack = false
    }

    private fun askForNetworkOnce() {
        if (checkSelfPermission(LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED) askForNetwork.launch(LOCAL_NETWORK)
    }

    override fun onStop() {
        lock.left()
        model.stopWatching()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("linking", linking)
    }

    private fun scan() {
        val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
        lock.steppingOut()
        GmsBarcodeScanning.getClient(this, options).startScan()
            .addOnSuccessListener { code ->
                val pc = code.rawValue?.let(SavedPc::fromQr)
                if (pc == null) {
                    say("That isn't a PC Hub code")
                } else {
                    model.add(pc)
                    if (model.find(pc.id)?.shortcut == null) link(pc.id)
                }
            }
            .addOnFailureListener { e ->
                Log.w("PcHub", "Scan failed", e)
                say("The scanner didn't open. Try again in a moment.")
            }
    }

    /** Asks Windows App for a shortcut to one of its saved PCs. */
    private fun link(id: String) {
        linking = id
        try {
            say("Choose ${model.find(id)?.name} in Windows App")
            lock.steppingOut()
            pickShortcut.launch(Intent(Intent.ACTION_CREATE_SHORTCUT).setClassName(WINDOWS_APP, "com.microsoft.windowsapp.ui.ShortcutLauncherActivity"))
        } catch (e: ActivityNotFoundException) {
            Log.w("PcHub", "No shortcut picker", e)
            say("Windows App is missing or has changed")
        }
    }

    private fun open(pc: SavedPc) {
        val shortcut = pc.shortcut
        if (shortcut == null) {
            model.opened()
            link(pc.id)
            return
        }
        try {
            startActivity(Intent.parseUri(shortcut, 0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            model.opened()
        } catch (e: ActivityNotFoundException) {
            Log.w("PcHub", "Shortcut failed", e)
            model.opened("Windows App didn't open. Hold the PC's name to link it again.")
        }
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private companion object {
        const val WINDOWS_APP = "com.microsoft.rdc.androidx"
        const val LOCAL_NETWORK = Manifest.permission.ACCESS_LOCAL_NETWORK
        // Android's names for these are deprecated, but Windows App still answers with them.
        const val EXTRA_INTENT = "android.intent.extra.shortcut.INTENT"
        const val EXTRA_NAME = "android.intent.extra.shortcut.NAME"
    }
}
