package com.biofeedback.kinematics

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.biofeedback.kinematics.config.Band
import com.biofeedback.kinematics.config.DefaultProfiles
import com.biofeedback.kinematics.config.DynSource
import com.biofeedback.kinematics.config.Param
import com.biofeedback.kinematics.core.Channel
import com.biofeedback.kinematics.core.KinematicState
import com.biofeedback.kinematics.feedback.FeedbackFrame
import com.biofeedback.kinematics.feedback.Status
import com.biofeedback.kinematics.ui.BandEditor
import com.biofeedback.kinematics.ui.MonitorActions
import com.biofeedback.kinematics.ui.MonitorContent
import com.biofeedback.kinematics.ui.MonitorScreen
import com.biofeedback.kinematics.ui.SettingsScreen
import com.biofeedback.kinematics.ui.theme.BiofeedbackTheme
import com.biofeedback.kinematics.ui.theme.Pal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Prove d'uso delle schermate; le immagini finiscono in app/build/schermate. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h3000dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun show(c: @Composable () -> Unit) = rule.setContent { BiofeedbackTheme { Box(Modifier.fillMaxSize().background(Pal.bg)) { c() } } }

    private fun shot(name: String) {
        rule.waitForIdle()
        rule.runOnUiThread {
            val v: View = rule.activity.window.decorView
            val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(b))
            val dir = File("build/schermate").also { it.mkdirs() }
            File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private val demo = DefaultProfiles.all().first()
    private val wave = FloatArray(250) { (abs(sin(PI * it / 40)) * (150 + it / 4)).toFloat() }

    @Test fun monitorActive() {
        val fb = FeedbackFrame(quiet = Status.IDLE, accel = Status.ACTIVE, decel = Status.IDLE, accelLevel = 0.6f,
            peak = Status.IDLE, accelValue = 510.0, decelValue = 0.0, lastPeak = 187.0, maxPeak = 212.0)
        val st = KinematicState(quiet = false, tilt = 32.0, angVel = 143.0, linAcc = 1.8, roll = 12.0, pitch = 30.0, sampleRateHz = 199.6, oscCount = 7)
        show { MonitorContent(LiveSnapshot(st, fb, mapOf(Channel.ANGVEL to listOf(wave))), true, RecState(true, 12.0), setOf("tilt", "angvel", "linacc", "osc"), demo, "Calibrata", MonitorActions()) }
        shot("monitor-attivo")
    }

    @Test fun monitorQuiet() {
        val fb = FeedbackFrame(quiet = Status.ACTIVE, accel = Status.IDLE, decel = Status.IDLE, peak = Status.IDLE)
        show { MonitorContent(LiveSnapshot(KinematicState(quietTimeS = 4.2, sampleRateHz = 200.0), fb), true, RecState(), setOf("tilt"), demo, null, MonitorActions()) }
        shot("monitor-quiete")
    }

    @Test fun quickTogglesChangeTheActiveProfile() {
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        show { MonitorScreen(vm) }
        val names = listOf("Quiete", "Accelerazione", "Decelerazione", "Velocità massima")
        fun state() = vm.activeProfile.let { listOf(it.quiet.enabled, it.accel.enabled, it.decel.enabled, it.peak.enabled) }
        assertEquals(List(4) { true }, state())
        names.forEachIndexed { i, n ->
            rule.onNode(androidx.compose.ui.test.hasText(n) and androidx.compose.ui.test.isToggleable()).assertIsOn().performClick().assertIsOff()
            assertFalse(state()[i])
        }
        shot("monitor-spento")
        rule.onNode(androidx.compose.ui.test.hasText("Quiete") and androidx.compose.ui.test.isToggleable()).performClick()
        assertEquals(listOf(true, false, false, false), state())
    }

    @Config(qualifiers = "w400dp-h4200dp-xhdpi")
    @Test fun settings() {
        val vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>())
        show { SettingsScreen(vm) }
        shot("profili")
        rule.onNodeWithText("Organo").performClick()
        assertEquals("ORGAN", vm.activeProfile.general.timbre.name)
        // tolleranza a zero: resta spenta, non torna al valore precedente
        rule.runOnIdle { vm.updateProfile(vm.activeProfile.copy(quiet = vm.activeProfile.quiet.copy(tolerance = Param(0f, false)))) }
        shot("profili-organo")
    }

    @Test fun bandCursorsMoveByStepsAndNeverCross() {
        var b by mutableStateOf(Band(150f, 750f))
        show { BandEditor("Prova", "°/s²", b, DynSource.ANGULAR.scale) { b = it } }
        rule.onNodeWithContentDescription("Tolleranza minima: aumenta").performClick()
        assertEquals(Band(200f, 750f), b)
        rule.onNodeWithContentDescription("Tolleranza massima: diminuisci").performClick()
        assertEquals(Band(200f, 700f), b)
        val bar = rule.onNodeWithContentDescription("Prova", substring = true)
        // trascina il cursore minimo oltre il massimo: si ferma un gradino prima
        bar.performTouchInput { swipe(Offset(width * 0.22f, height * 0.8f), Offset(width * 0.97f, height * 0.8f), 400) }
        assertEquals(Band(650f, 700f), b)
        bar.performTouchInput { swipe(Offset(width * 0.72f, height * 0.8f), Offset(width.toFloat() - 1, height * 0.8f), 400) }
        assertEquals(1000f, b.hi, 0f)
        rule.onNodeWithText("nessun limite").assertExists()
    }
}
