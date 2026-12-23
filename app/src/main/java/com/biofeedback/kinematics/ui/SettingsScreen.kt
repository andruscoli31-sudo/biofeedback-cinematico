package com.biofeedback.kinematics.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biofeedback.kinematics.MainViewModel
import com.biofeedback.kinematics.FeedbackKind
import com.biofeedback.kinematics.config.BandScale
import com.biofeedback.kinematics.config.Comparator
import com.biofeedback.kinematics.config.DynamicsConfig
import com.biofeedback.kinematics.config.DynSource
import com.biofeedback.kinematics.config.EventRule
import com.biofeedback.kinematics.config.Metric
import com.biofeedback.kinematics.config.PEAK_SCALE
import com.biofeedback.kinematics.config.Param
import com.biofeedback.kinematics.config.Profile
import com.biofeedback.kinematics.config.Timbre
import com.biofeedback.kinematics.ui.theme.Pal
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val activeId by vm.activeId.collectAsStateWithLifecycle()
    val p = profiles.firstOrNull { it.id == activeId } ?: return
    val set = { np: Profile -> vm.updateProfile(np) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Panel("Profilo di configurazione") {
            DropdownField("Profilo attivo", profiles, p, { it.name }, { vm.selectProfile(it.id) })
            OutlinedTextField(p.name, { set(p.copy(name = it)) }, label = { Text("Nome") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            if (p.description.isNotBlank()) Note(p.description)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ vm.duplicateProfile() }, Modifier.weight(1f)) { Text("Duplica") }
                OutlinedButton({ vm.deleteProfile(p.id) }, Modifier.weight(1f), enabled = !p.builtIn) { Text("Elimina") }
                OutlinedButton({ vm.resetBuiltIns() }, Modifier.weight(1f)) { Text("Ripristina predef.") }
            }
            Note("Le modifiche sono salvate automaticamente e applicate subito.")
        }

        Panel("Suono e vibrazione") {
            Text("Timbro", color = Pal.text, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Timbre.values().forEach { t ->
                    FilterChip(p.general.timbre == t, { set(p.copy(general = p.general.copy(timbre = t))) }, label = { Text(t.label) })
                }
            }
            Note("Vale per accelerazione, decelerazione, velocità massima ed eventi. La quiete usa sempre la campanella.")
            StepChoice("Volume", PERCENT, if (p.general.volume.enabled) p.general.volume.value * 100 else 0f, ::percent) {
                set(p.copy(general = p.general.copy(volume = Param(it / 100, it > 0))))
            }
            StepChoice("Vibrazione", PERCENT, if (p.general.vibrationIntensity.enabled) p.general.vibrationIntensity.value * 100 else 0f, ::percent,
                hint = if (vm.hasVibrator) null else "Non disponibile su questo telefono") {
                set(p.copy(general = p.general.copy(vibrationIntensity = Param(it / 100, it > 0))))
            }
        }

        // ---------------- A. quiete
        val q = p.quiet
        val tol = q.tolerance.or(0f)
        Panel("Quiete", accent = Pal.quiet) {
            SwitchRow("Feedback attivo", q.enabled, { set(p.copy(quiet = q.copy(enabled = it))) })
            if (q.enabled) {
                Note("Squillo di campanella quando ci si ferma, poi suono continuo finché si resta fermi.")
                QuietThreshold("Accelerazione", "m/s²", q.accThreshold.or(0f), tol, QUIET_ACC) { set(p.copy(quiet = q.copy(accThreshold = Param(it, it > 0)))) }
                QuietThreshold("Velocità angolare", "°/s", q.gyroThreshold.or(0f), tol, QUIET_GYRO) { set(p.copy(quiet = q.copy(gyroThreshold = Param(it, it > 0)))) }
                Legend(Pal.inside to "quiete", Pal.tolerated to "tollerato", Pal.outside to "movimento")
                if (!q.accThreshold.enabled && !q.gyroThreshold.enabled)
                    Text("Con entrambe le soglie a zero la quiete non viene rilevata.", color = Pal.warn, fontSize = 13.sp)
                StepChoice("Tolleranza alle oscillazioni", listOf(0f, 15f, 30f, 50f, 75f, 100f), tol * 100, ::percent, Pal.quiet) {
                    set(p.copy(quiet = q.copy(tolerance = Param(it / 100, it > 0))))
                }
                StepChoice("Tempo per dire «fermo»", listOf(200f, 500f, 800f, 1000f, 1500f, 2000f, 3000f, 5000f, 10000f), q.minDurationMs.or(0f), ::millis, Pal.quiet) {
                    set(p.copy(quiet = q.copy(minDurationMs = Param(it))))
                }
                StepChoice("Durata del suono di quiete", listOf(0f, 3f, 5f, 10f, 15f, 20f, 30f, 60f), q.soundDurationS,
                    { if (it <= 0f) "sempre" else "${it.toInt()} s" }, Pal.quiet, "«sempre» = per tutta la quiete") { set(p.copy(quiet = q.copy(soundDurationS = it))) }
                StepChoice("Altezza della campanella", listOf(440f, 660f, 880f, 1050f, 1320f, 1760f), q.toneHz.or(880f), ::hertz, Pal.quiet) {
                    set(p.copy(quiet = q.copy(toneHz = Param(it))))
                }
                OutputsRow(q.out) { set(p.copy(quiet = q.copy(out = it))) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ vm.previewSound(FeedbackKind.QUIET) }, Modifier.weight(1f)) { Text("♪ Ascolta") }
                    OutlinedButton({ vm.applySuggestedQuiet() }, Modifier.weight(1f)) { Text("Da calibrazione") }
                }
            }
        }

        DynamicsPanel("Accelerazione (il tono sale)", p.accel, Pal.accel, { vm.previewSound(FeedbackKind.ACCEL) }) { set(p.copy(accel = it)) }
        DynamicsPanel("Decelerazione (il tono scende)", p.decel, Pal.decel, { vm.previewSound(FeedbackKind.DECEL) }) { set(p.copy(decel = it)) }

        // ---------------- D. velocità massima
        val pk = p.peak
        Panel("Punto di velocità massima", accent = Pal.peak) {
            SwitchRow("Feedback attivo", pk.enabled, { set(p.copy(peak = pk.copy(enabled = it))) })
            if (pk.enabled) {
                Note("Un segnale breve quando il movimento raggiunge la velocità massima e comincia a rallentare.")
                BandEditor("Velocità del picco", "°/s", pk.band, PEAK_SCALE) { set(p.copy(peak = pk.copy(band = it))) }
                StepChoice("Altezza del segnale", listOf(500f, 800f, 1000f, 1500f, 2000f), pk.toneHz, ::hertz, Pal.peak) { set(p.copy(peak = pk.copy(toneHz = it))) }
                OutputsRow(pk.out) { set(p.copy(peak = pk.copy(out = it))) }
                OutlinedButton({ vm.previewSound(FeedbackKind.PEAK) }, Modifier.fillMaxWidth()) { Text("♪ Ascolta") }
            }
        }

        Expandable("Sensori e sensibilità") {
            Text("Campionamento", color = Pal.text, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(50, 100, 200).forEach { hz ->
                    FilterChip(p.general.sampleRateHz == hz, { set(p.copy(general = p.general.copy(sampleRateHz = hz))) }, label = { Text("$hz Hz") })
                }
            }
            if (vm.maxRateHz > 0) Note("Questo telefono arriva a ${vm.maxRateHz} Hz. La frequenza reale è mostrata nel Monitor.")
            StepChoice("Sensibilità generale", listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f), p.general.sensitivity, { "× " + fmt(it.toDouble(), 2) },
                hint = "Più alta = bastano movimenti più piccoli") { set(p.copy(general = p.general.copy(sensitivity = it))) }
            StepChoice("Oscillazione minima contata", listOf(1f, 2f, 3f, 5f, 8f, 10f, 15f, 20f), p.general.oscMinAmplitudeDeg.or(3f), { "${it.toInt()}°" }) {
                set(p.copy(general = p.general.copy(oscMinAmplitudeDeg = Param(it))))
            }
        }

        // ---------------- eventi specifici
        Panel("Eventi specifici (movimenti desiderati / indesiderati)") {
            Note("Ogni regola confronta una grandezza con una soglia. Scegliere quali uscite attiva (suono, vibrazione, visivo, nessuna).")
            p.rules.forEachIndexed { idx, r ->
                RuleEditor(r, onChange = { nr -> set(p.copy(rules = p.rules.toMutableList().also { it[idx] = nr })) },
                    onDelete = { set(p.copy(rules = p.rules.filterIndexed { i, _ -> i != idx })) })
            }
            Button({ set(p.copy(rules = p.rules + EventRule())) }, Modifier.fillMaxWidth()) { Text("+ Aggiungi regola") }
        }
    }
}

private val PERCENT = (0..10).map { it * 10f }
private val QUIET_ACC = BandScale(1.5f, 0.05f, 2)
private val QUIET_GYRO = BandScale(15f, 0.5f, 1)
private fun percent(v: Float) = if (v <= 0f) "no" else "${v.roundToInt()} %"
private fun millis(v: Float) = if (v <= 0f) "subito" else if (v < 1000f) "${v.roundToInt()} ms" else "${fmt(v / 1000.0, 1)} s"
private fun hertz(v: Float) = "${v.roundToInt()} Hz"

/** Sezione che si apre al tocco, per le regolazioni usate di rado. */
@Composable
private fun Expandable(title: String, content: @Composable () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Panel(title) {
        OutlinedButton({ open = !open }, Modifier.fillMaxWidth()) { Text(if (open) "Nascondi" else "Mostra") }
        if (open) content()
    }
}

@Composable
private fun DynamicsPanel(title: String, c: DynamicsConfig, color: Color, onPreview: () -> Unit, onChange: (DynamicsConfig) -> Unit) {
    var more by rememberSaveable(title) { mutableStateOf(false) }
    Panel(title, accent = color) {
        SwitchRow("Feedback attivo", c.enabled, { onChange(c.copy(enabled = it)) })
        if (!c.enabled) return@Panel
        BandEditor("Intervallo di feedback", c.source.unit, c.band, c.source.scale) { onChange(c.copy(band = it)) }
        FrequencyEditor(c.fMinHz.or(100f), c.fMaxHz.or(2000f), color) { lo, hi -> onChange(c.copy(fMinHz = Param(lo), fMaxHz = Param(hi))) }
        if (c.fMinHz.or(100f) < 300f) Note("Sotto i 300 Hz circa l'altoparlante del telefono si sente poco: meglio cuffie o cassa.")
        OutputsRow(c.out) { onChange(c.copy(out = it)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onPreview, Modifier.weight(1f)) { Text("♪ Ascolta") }
            OutlinedButton({ more = !more }, Modifier.weight(1f)) { Text(if (more) "Meno opzioni" else "Altre opzioni") }
        }
        if (more) {
            DropdownField("Movimento misurato", DynSource.values().toList(), c.source, { it.label }, { onChange(c.copy(source = it, band = it.defaultBand)) })
            StepChoice("Durata minima", listOf(0f, 30f, 60f, 100f, 200f, 300f, 500f), c.minDurationMs.or(0f), ::millis, color) { onChange(c.copy(minDurationMs = Param(it, it > 0))) }
            StepChoice("Ritardo del suono", listOf(0f, 100f, 250f, 500f, 1000f, 2000f), c.delayMs.or(0f), ::millis, color) { onChange(c.copy(delayMs = Param(it, it > 0))) }
            StepChoice("Rapidità del tono", listOf(500f, 1000f, 2500f, 5000f, 10000f), c.slewHzPerS.or(10000f), { "${fmt(it / 1000.0, 1)} kHz/s" }, color) { onChange(c.copy(slewHzPerS = Param(it))) }
        }
    }
}

@Composable
private fun RuleEditor(r: EventRule, onChange: (EventRule) -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Panel(if (r.enabled) r.name else "${r.name} (OFF)") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ open = !open }, Modifier.weight(1f)) { Text(if (open) "Chiudi" else "Modifica") }
            OutlinedButton(onDelete, Modifier.weight(1f)) { Text("Elimina") }
        }
        SwitchRow("Regola attiva", r.enabled, { onChange(r.copy(enabled = it)) })
        Note("${r.metric.label} ${r.comparator.label} ${fmt(r.threshold.toDouble(), 1)} ${r.metric.unit} → ${r.out.describe()}")
        if (!open) return@Panel
        OutlinedTextField(r.name, { onChange(r.copy(name = it)) }, label = { Text("Nome") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        DropdownField("Grandezza", Metric.values().toList(), r.metric, { "${it.label} [${it.unit}]" }, {
            onChange(r.copy(metric = it, threshold = r.threshold.coerceAtMost(it.max)))
        })
        DropdownField("Condizione", Comparator.values().toList(), r.comparator, { it.label }, { onChange(r.copy(comparator = it)) })
        ValueSlider("Soglia", r.metric.unit, r.threshold, 0f..r.metric.max, r.metric.step, { onChange(r.copy(threshold = it)) }, 2)
        if (r.metric.signed) ParamSlider("Soglia diversa per valori negativi", r.metric.unit, r.negThreshold, 0f..r.metric.max, r.metric.step,
            { onChange(r.copy(negThreshold = it)) }, 1, "es. flessione (+) e estensione (−) con limiti diversi")
        ParamSlider("Durata minima dell'evento", "ms", r.minDurationMs, 0f..5000f, 10f, { onChange(r.copy(minDurationMs = it)) }, 0)
        ParamSlider("Ritardo di attivazione del feedback", "ms", r.delayMs, 0f..5000f, 50f, { onChange(r.copy(delayMs = it)) }, 0)
        ParamSlider("Intervallo minimo fra due feedback", "ms", r.cooldownMs, 0f..10000f, 100f, { onChange(r.copy(cooldownMs = it)) }, 0)
        ParamSlider("Ripeti il feedback finché persiste", "ms", r.repeatMs, 200f..5000f, 100f, { onChange(r.copy(repeatMs = it)) }, 0)
        SwitchRow("Valuta solo durante il movimento", r.onlyWhileMoving, { onChange(r.copy(onlyWhileMoving = it)) },
            "Utile per \"troppo lento\": evita segnalazioni a riposo")
        ValueSlider("Frequenza del suono", "Hz", r.toneHz, 200f..3000f, 10f, { onChange(r.copy(toneHz = it)) }, 0)
        ValueSlider("Durata del suono", "ms", r.beepMs, 50f..1000f, 10f, { onChange(r.copy(beepMs = it)) }, 0)
        OutputsRow(r.out) { onChange(r.copy(out = it)) }
        if (r.metric == Metric.DISPLACEMENT) Note("Lo spostamento scatta solo se la stima non è 'non disponibile'.")
    }
}
