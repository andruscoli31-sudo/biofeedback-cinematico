package com.biofeedback.kinematics

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biofeedback.kinematics.ui.CalibrationScreen
import com.biofeedback.kinematics.ui.MonitorScreen
import com.biofeedback.kinematics.ui.RecordingsScreen
import com.biofeedback.kinematics.ui.SettingsScreen
import com.biofeedback.kinematics.ui.theme.BiofeedbackTheme
import com.biofeedback.kinematics.ui.theme.Pal

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { BiofeedbackTheme { AppRoot(vm) } }
    }

    /** I sensori vengono fermati quando l'app esce dal primo piano (risparmio energetico, nessun audio in background). */
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) vm.stopMonitoring()
    }
}

@Composable
private fun AppRoot(vm: MainViewModel) {
    var tab by remember { mutableIntStateOf(0) }
    val notice by vm.notice.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    LaunchedEffect(notice) { notice?.let { host.showSnackbar(it); vm.dismissNotice() } }

    val items = listOf("Monitor" to "◉", "Calibrazione" to "⌖", "Profili" to "⚙", "Registrazioni" to "▤")
    Scaffold(
        containerColor = Pal.bg,
        snackbarHost = { SnackbarHost(host) },
        bottomBar = {
            NavigationBar(containerColor = Pal.surface) {
                items.forEachIndexed { i, (label, glyph) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Text(glyph) }, label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Pal.accent, selectedTextColor = Pal.accent,
                            indicatorColor = Pal.surface2, unselectedIconColor = Pal.muted, unselectedTextColor = Pal.muted
                        )
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            when (tab) {
                0 -> MonitorScreen(vm)
                1 -> CalibrationScreen(vm)
                2 -> SettingsScreen(vm)
                else -> RecordingsScreen(vm)
            }
        }
    }
}
