package com.biofeedback.kinematics.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biofeedback.kinematics.FeedbackKind
import com.biofeedback.kinematics.LiveSnapshot
import com.biofeedback.kinematics.MainViewModel
import com.biofeedback.kinematics.RecState
import com.biofeedback.kinematics.config.Profile
import com.biofeedback.kinematics.core.Channel
import com.biofeedback.kinematics.core.EventType
import com.biofeedback.kinematics.core.KinematicState
import com.biofeedback.kinematics.dsp.DistanceReliability
import com.biofeedback.kinematics.feedback.FeedbackFrame
import com.biofeedback.kinematics.feedback.Status
import com.biofeedback.kinematics.ui.theme.Pal

private class TileSpec(val id: String, val title: String, val value: String, val unit: String, val color: Color, val sub: String? = null)

private fun relColor(r: DistanceReliability) = when (r) {
    DistanceReliability.RELIABLE -> Pal.ok
    DistanceReliability.HIGH_UNCERTAINTY -> Pal.warn
    DistanceReliability.UNAVAILABLE -> Pal.muted
}

private fun tileSpecs(s: KinematicState): List<TileSpec> {
    val rc = relColor(s.reliability)
    val relTxt = when (s.reliability) {
        DistanceReliability.RELIABLE -> "attendibile (±${fmt(s.sigma * 100, 0)} cm)"
        DistanceReliability.HIGH_UNCERTAINTY -> "incertezza elevata (±${fmt(s.sigma * 100, 0)} cm)"
        DistanceReliability.UNAVAILABLE -> "non disponibile"
    }
    return listOf(
        TileSpec("tilt", "Escursione angolare", fmt(s.tilt), "°", Pal.text),
        TileSpec("primary", "Angolo asse principale", fmt(s.primaryAngle), "°", Pal.text),
        TileSpec("angle", "Roll / Pitch / Yaw*", "${fmt(s.roll, 0)} / ${fmt(s.pitch, 0)} / ${fmt(s.yaw, 0)}", "°", Pal.text, "*yaw relativo, deriva nel tempo"),
        TileSpec("angvel", "Velocità angolare", fmt(s.angVel, 0), "°/s", Pal.text),
        TileSpec("angacc", "Accelerazione angolare", fmt(s.angAcc, 0), "°/s²", Pal.text),
        TileSpec("rate", "Accel./decel. angolare", fmt(s.angSpeedRate, 0), "°/s²", if (s.angSpeedRate >= 0) Pal.accel else Pal.decel),
        TileSpec("linacc", "Accelerazione lineare", fmt(s.linAcc, 2), "m/s²", Pal.text),
        TileSpec("jerk", "Jerk", fmt(s.jerk, 1), "m/s³", Pal.text),
        TileSpec("speed", "Velocità lineare stimata", fmt(s.speed, 2), "m/s", rc, relTxt),
        TileSpec("disp", "Spostamento stimato", fmt(s.displacement * 100, 0), "cm", rc, relTxt),
        TileSpec("dist", "Distanza cumulata stimata", fmt(s.distanceReliable, 2), "m", Pal.ok,
            "attendibile · +${fmt(s.distanceUncertain, 2)} m con incertezza elevata · ${s.segmentsUnavailable} non disp."),
        TileSpec("speeds", "Velocità media / max", "${fmt(s.meanSpeed, 2)} / ${fmt(s.peakSpeed, 2)}", "m/s", Pal.text, "solo segmenti con stima valida"),
        TileSpec("moves", "Spostamenti", "${s.segments}", "", Pal.text, "ultimo: ${fmt(s.lastSegmentDisplacement * 100, 0)} cm"),
        TileSpec("osc", "Oscillazioni", "${s.oscCount}", "", Pal.text, "ampiezza ${fmt(s.oscAmplitude, 1)}° · ${fmt(s.oscFrequency, 2)} Hz"),
        TileSpec("var", "Regolarità / variabilità", fmt(s.regularity, 0), "%", Pal.text,
            if (s.variability.isNaN()) "dati insufficienti" else "variabilità ${fmt(s.variability * 100, 0)} %"),
        TileSpec("quiet", "Quiete", fmt(s.quietTimeS, 1), "s", if (s.quiet) Pal.quiet else Pal.muted, if (s.quiet) "in quiete" else "in movimento")
    )
}

@Composable
fun MonitorScreen(vm: MainViewModel) {
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    val monitoring by vm.monitoring.collectAsStateWithLifecycle()
    val rec by vm.rec.collectAsStateWithLifecycle()
    val tiles by vm.tiles.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val activeId by vm.activeId.collectAsStateWithLifecycle()
    val calInfo by vm.calInfo.collectAsStateWithLifecycle()
    val profile = profiles.firstOrNull { it.id == activeId } ?: return
    MonitorContent(
        snap, monitoring, rec, tiles, profile, calInfo,
        MonitorActions(
            start = vm::startMonitoring, stop = vm::stopMonitoring, startRec = vm::startRecording, stopRec = vm::stopRecording,
            zero = vm::zeroAngles, reset = vm::resetCounters, toggleTile = vm::toggleTile, toggleFeedback = vm::toggleFeedback
        )
    )
}

class MonitorActions(
    val start: () -> Unit = {}, val stop: () -> Unit = {}, val startRec: () -> Unit = {}, val stopRec: () -> Unit = {},
    val zero: () -> Unit = {}, val reset: () -> Unit = {}, val toggleTile: (String) -> Unit = {},
    val toggleFeedback: (FeedbackKind) -> Unit = {}
)

/** Scheda di un feedback: un tocco lo accende o lo spegne, si illumina quando sta suonando. */
@Composable
private fun FeedbackCard(
    title: String, glyph: String, color: Color, enabled: Boolean, active: Boolean, detail: String,
    level: Float, modifier: Modifier, onToggle: () -> Unit
) {
    val fill by animateColorAsState(if (active) color else if (enabled) color.copy(alpha = 0.16f) else Pal.surface, label = "fill")
    val ink = if (active) Pal.bg else if (enabled) Pal.text else Pal.muted
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(fill)
            .border(1.5.dp, if (enabled) color else Pal.line, RoundedCornerShape(16.dp))
            .toggleable(enabled, role = Role.Switch) { onToggle() }.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(glyph, color = if (active) Pal.bg else if (enabled) color else Pal.muted, fontSize = 22.sp, modifier = Modifier.weight(1f))
            Switch(
                enabled, onCheckedChange = null,
                colors = SwitchDefaults.colors(checkedTrackColor = if (active) Pal.bg else color, checkedThumbColor = if (active) color else Pal.bg)
            )
        }
        Text(title, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(if (enabled) detail else "Spento", color = ink, fontSize = 12.sp)
        Box(Modifier.fillMaxWidth().height(5.dp).background(if (active) Pal.bg.copy(alpha = 0.25f) else Pal.line, RoundedCornerShape(3.dp))) {
            if (active) Box(Modifier.fillMaxWidth(level.coerceIn(0f, 1f)).height(5.dp).background(Pal.bg, RoundedCornerShape(3.dp)))
        }
    }
}

@Composable
fun MonitorContent(
    snap: LiveSnapshot, monitoring: Boolean, rec: RecState, tiles: Set<String>, profile: Profile, calInfo: String?, act: MonitorActions
) {
    var channel by remember { mutableStateOf(Channel.ANGVEL) }
    var pick by remember { mutableStateOf(false) }
    val s = snap.state
    val fb = if (monitoring) snap.feedback else FeedbackFrame()
    val (bandColor, bandText) = when {
        !monitoring -> Pal.muted to "Pronto"
        fb.anyExceeded -> Pal.warn to "Evento segnalato"
        fb.quiet == Status.ACTIVE || s.quiet -> Pal.quiet to "In quiete"
        else -> Pal.ok to "In movimento"
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // stato e comandi
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(Brush.linearGradient(listOf(bandColor.copy(alpha = 0.42f), Pal.surface))).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(bandText, color = Pal.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(profile.name, color = Pal.text, fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(if (monitoring) "${fmt(s.sampleRateHz, 0)} Hz" else "${profile.general.sampleRateHz} Hz", color = Pal.text, fontSize = 14.sp)
                    if (rec.active) Text("● ${fmt(rec.elapsedS, 0)} s", color = Pal.bad, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!monitoring) Button(act.start, Modifier.weight(1f).height(52.dp)) { Text("Avvia", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                else Button(act.stop, Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Pal.text, contentColor = Pal.bg)) { Text("Arresta", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                if (!rec.active) OutlinedButton(act.startRec, Modifier.weight(1f).height(52.dp), enabled = monitoring) { Text("Registra", fontSize = 16.sp) }
                else Button(act.stopRec, Modifier.weight(1f).height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Pal.bad, contentColor = Color.White)) { Text("Fine reg.", fontSize = 16.sp) }
            }
        }

        // selezione rapida dei feedback
        val peakTxt = if (monitoring && !fb.lastPeak.isNaN()) "ultimo ${fmt(fb.lastPeak, 0)} · max ${fmt(fb.maxPeak, 0)} °/s" else "In ascolto"
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeedbackCard("Quiete", "◉", Pal.quiet, profile.quiet.enabled, fb.quiet == Status.ACTIVE,
                if (monitoring && s.quiet) "fermo da ${fmt(s.quietTimeS, 1)} s" else "In ascolto", 1f, Modifier.weight(1f)) { act.toggleFeedback(FeedbackKind.QUIET) }
            FeedbackCard("Velocità massima", "▲", Pal.peak, profile.peak.enabled, fb.peak == Status.ACTIVE,
                peakTxt, 1f, Modifier.weight(1f)) { act.toggleFeedback(FeedbackKind.PEAK) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FeedbackCard("Accelerazione", "↗", Pal.accel, profile.accel.enabled, fb.accel == Status.ACTIVE,
                if (fb.accel == Status.ACTIVE) "Tono in salita" else "In ascolto", fb.accelLevel, Modifier.weight(1f)) { act.toggleFeedback(FeedbackKind.ACCEL) }
            FeedbackCard("Decelerazione", "↘", Pal.decel, profile.decel.enabled, fb.decel == Status.ACTIVE,
                if (fb.decel == Status.ACTIVE) "Tono in discesa" else "In ascolto", fb.decelLevel, Modifier.weight(1f)) { act.toggleFeedback(FeedbackKind.DECEL) }
        }

        if (profile.accel.enabled || profile.decel.enabled) Panel("Intervallo di feedback") {
            if (profile.accel.enabled) BandGauge("Accelerazione", profile.accel.source.unit, profile.accel.band, profile.accel.source.scale,
                if (monitoring) fb.accelValue else null, fb.accel == Status.ACTIVE)
            if (profile.decel.enabled) BandGauge("Decelerazione", profile.decel.source.unit, profile.decel.band, profile.decel.source.scale,
                if (monitoring) fb.decelValue else null, fb.decel == Status.ACTIVE)
            Legend(Pal.inside to "suona", Pal.outside to "escluso")
            Note(if (monitoring) "La linea bianca è il movimento di adesso. L'intervallo si regola in Profili." else "L'intervallo si regola in Profili.")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(act.zero, Modifier.weight(1f), enabled = monitoring) { Text("Azzera angoli") }
            OutlinedButton(act.reset, Modifier.weight(1f), enabled = monitoring) { Text("Azzera conteggi") }
        }
        if (calInfo == null) Note("⚠ Nessuna calibrazione: eseguire la procedura guidata (scheda Calibrazione) per angoli e quiete affidabili.")

        if (fb.rules.isNotEmpty()) Panel("Eventi del profilo") {
            fb.rules.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { r ->
                        StatusChip(r.name, if (r.status == Status.ACTIVE || r.flash) Pal.warn else Pal.muted,
                            r.status == Status.ACTIVE || r.flash, Modifier.weight(1f))
                    }
                    if (row.size == 1) Box(Modifier.weight(1f))
                }
            }
        }

        // metriche
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Misure", color = Pal.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton({ pick = true }) { Text("Scegli misure") }
        }
        val specs = tileSpecs(s).filter { it.id in tiles }
        specs.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { Tile(it.title, it.value, it.unit, it.color, Modifier.weight(1f), it.sub) }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }

        // grafici
        Panel("Grafico degli ultimi 10 s") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScrollCompat()) {
                Channel.values().forEach { ch ->
                    FilterChip(selected = channel == ch, onClick = { channel = ch }, label = { Text(ch.label, fontSize = 12.sp) })
                }
            }
            val data = snap.charts[channel].orEmpty()
            val colors = listOf(Pal.seriesA, Pal.seriesB, Pal.seriesC)
            val n = data.firstOrNull()?.size ?: 0
            val x = FloatArray(n) { (it - (n - 1)) * 0.04f }
            LineChart(
                series = data.mapIndexed { i, y -> ChartSeries(channel.seriesNames[i], colors[i % 3], y, x) },
                unit = channel.unit, xUnit = "s", modifier = Modifier.fillMaxWidth().height(200.dp), markMax = channel == Channel.ANGVEL
            )
            if (channel == Channel.DISP) Note("Lo spostamento è una STIMA per doppia integrazione: i tratti non attendibili sono omessi dal grafico.")
        }

        // eventi
        Panel("Ultimi eventi di feedback") {
            if (snap.events.isEmpty()) Note("Nessun evento")
            snap.events.reversed().forEach {
                Text("${fmt(it.tS, 1)} s  ·  ${it.source}  ·  ${if (it.type == EventType.START) "inizio" else "fine"}  (${fmt(it.value, 1)})  → ${it.outputs}",
                    color = Pal.text, fontSize = 12.sp)
            }
        }
        calInfo?.let { Note(it) }
    }

    if (pick) {
        val all = tileSpecs(KinematicState())
        AlertDialog(
            onDismissRequest = { pick = false },
            confirmButton = { TextButton(onClick = { pick = false }) { Text("Chiudi") } },
            title = { Text("Parametri visualizzati") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    all.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(t.id in tiles, { act.toggleTile(t.id) }); Text(t.title, fontSize = 14.sp)
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun Modifier.horizontalScrollCompat(): Modifier =
    this.then(Modifier.horizontalScroll(rememberScrollState()))
