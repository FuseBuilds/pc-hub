package dev.pchub

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.pchub.ui.HomeScreen
import dev.pchub.ui.PcHubTheme

class MainActivity : ComponentActivity() {
    private val model: HomeModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        setContent {
            PcHubTheme {
                HomeScreen(
                    pcs = model.pcs,
                    selected = model.selected,
                    onSelect = model::select,
                    onConnect = model::connect,
                    onShutDown = model::shutDown,
                )
            }
        }
    }
}
