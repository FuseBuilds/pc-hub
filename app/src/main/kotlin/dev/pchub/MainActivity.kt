package dev.pchub

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.security.keystore.UserNotAuthenticatedException
import android.util.Log
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import dev.pchub.ui.DesktopScreen
import dev.pchub.ui.HomeScreen
import dev.pchub.ui.LinkQuestion
import dev.pchub.ui.LockScreen
import dev.pchub.ui.PcHubTheme
import dev.pchub.ui.SignInQuestion
import java.io.File
import kotlin.math.max
import kotlin.math.min

class MainActivity : ComponentActivity() {
    private val model: HomeModel by viewModels()
    private val lock = Lock(this)

    private var comingBack = false

    /** The PC whose shortcut is being picked in Windows App. */
    private var linking: String? = null

    /** The PC whose Windows sign-in is being typed, and whether to open it afterwards. */
    private var signingIn by mutableStateOf<Pair<String, Boolean>?>(null)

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
                LaunchedEffect(toOpen) {
                    if (toOpen != null) {
                        model.opened()
                        open(toOpen.id)
                    }
                }
                val desktop = model.desktop
                DisposableEffect(desktop) {
                    fillScreen(desktop != null)
                    onDispose { fillScreen(false) }
                }
                if (desktop != null) {
                    DesktopScreen(
                        desktop,
                        onClose = model::closeDesktop,
                        onTryAgain = { open(desktop.pc.id) },
                        onChangeSignIn = {
                            model.closeDesktop()
                            signingIn = desktop.pc.id to true
                        },
                    )
                    return@PcHubTheme
                }
                HomeScreen(
                    pcs = model.pcs,
                    selected = model.selected,
                    onSelect = model::select,
                    onPress = model::press,
                    onShutDown = model::shutDown,
                    onAdd = ::scan,
                    onSignIn = { signingIn = it to false },
                    onLink = ::link,
                    onWindowsApp = ::openWindowsApp,
                    onRename = model::rename,
                    onRemove = model::remove,
                )
                signingIn?.let { (id, thenOpen) ->
                    val pc = model.pcs.find { it.id == id } ?: return@let
                    SignInQuestion(
                        pc,
                        onClose = { signingIn = null },
                        onSave = { signIn ->
                            signingIn = null
                            withProof {
                                model.saveSignIn(id, signIn)
                                if (thenOpen) open(id)
                            }
                        },
                        onWindowsApp = {
                            signingIn = null
                            openWindowsApp(id)
                        },
                    )
                }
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

    /** Opens the PC's desktop here, asking for the Windows sign-in the first time. */
    private fun open(id: String) = withProof {
        val pc = model.find(id) ?: return@withProof
        val signIn = model.signInFor(id)
        if (signIn == null) {
            signingIn = id to true
            return@withProof
        }
        // The desktop is as large as the phone held sideways, without the strip beside the camera.
        val screen = windowManager.maximumWindowMetrics
        val hole = screen.windowInsets.getInsets(WindowInsets.Type.displayCutout())
        val long = max(screen.bounds.width(), screen.bounds.height()) - maxOf(hole.left, hole.top, hole.right, hole.bottom)
        val short = min(screen.bounds.width(), screen.bounds.height())
        model.openDesktop(pc, signIn, long / 4 * 4, short / 4 * 4)
    }

    /** Runs something that needs a recent fingerprint, asking for one if the last was too long ago. */
    private fun withProof(action: () -> Unit) {
        try {
            action()
        } catch (_: UserNotAuthenticatedException) {
            lock.confirm(action)
        }
    }

    /** Gives the desktop the whole screen and lets it turn sideways. The rest of the app stays upright. */
    private fun fillScreen(fill: Boolean) {
        requestedOrientation = if (fill) ActivityInfo.SCREEN_ORIENTATION_SENSOR else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        window.insetsController?.run {
            systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fill) hide(WindowInsets.Type.systemBars()) else show(WindowInsets.Type.systemBars())
        }
    }

    private fun openWindowsApp(id: String) {
        val shortcut = model.find(id)?.shortcut
        if (shortcut == null) {
            link(id)
            return
        }
        try {
            startActivity(Intent.parseUri(shortcut, 0).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w("PcHub", "Shortcut failed", e)
            say("Windows App didn't open. Hold the PC's name to link it again.")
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
