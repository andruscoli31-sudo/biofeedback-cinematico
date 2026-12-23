package com.biofeedback.kinematics.ui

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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biofeedback.kinematics.MainViewModel
import com.biofeedback.kinematics.core.Channel
import com.biofeedback.kinematics.core.EventType
import com.biofeedback.kinematics.core.KinematicState
import com.biofeedback.kinematics.dsp.DistanceReliability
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
        TileSpec("rate", "Accel./decel. angolare", fmt(s.angSpeedRate, 0), "°/s²", if (s.angSpeedRate >= 0) Pal.ok else Pal.warn),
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
    var channel by remember { mutableStateOf(Channel.ANGLE) }
    var pick by remember { mutableStateOf(false) }

    val s = snap.state
    val fb = snap.feedback
    val (bandColor, bandText) = when {
        !monitoring -> Pal.muted to "FERMO"
        fb.anyExceeded -> Pal.warn to "SOGLIA SUPERATA"
        s.quiet -> Pal.quiet to "QUIETE"
        else -> Pal.ok to "MOVIMENTO NEI PARAMETRI"
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // stato
        Box(Modifier.fillMaxWidth().background(bandColor.copy(alpha = 0.22f), RoundedCornerShape(8.dp)).padding(14.dp)) {
            Column {
                Text(bandText, color = bandColor, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    (profiles.firstOrNull { it.id == activeId }?.name ?: "") + "  ·  " +
                        (if (monitoring) "${fmt(s.sampleRateHz, 0)} Hz" else "sensori fermi") +
                        (if (rec.active) "  ·  ● REC ${fmt(rec.elapsedS, 0)} s" else ""),
                    color = Pal.muted, fontSize = 12.sp
                )
            }
        }
        // comandi
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!monitoring) Button(onClick = { vm.startMonitoring() }, Modifier.weight(1f)) { Text("Avvia") }
            else Button(onClick = { vm.stopMonitoring() }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Pal.surface2, contentColor = Pal.text)) { Text("Arresta") }
            if (!rec.active) OutlinedButton(onClick = { vm.startRecording() }, Modifier.weight(1f), enabled = monitoring) { Text("● Registra") }
            else Button(onClick = { vm.stopRecording() }, Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Pal.bad)) { Text("■ Stop reg.") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.zeroAngles() }, Modifier.weight(1f), enabled = monitoring) { Text("Azzera angoli") }
            OutlinedButton(onClick = { vm.resetCounters() }, Modifier.weight(1f), enabled = monitoring) { Text("Azzera conteggi") }
            OutlinedButton(onClick = { pick = true }, Modifier.weight(1f)) { Text("Parametri") }
        }
        if (calInfo == null) Note("⚠ Nessuna calibrazione: eseguire la procedura guidata (scheda Calibrazione) per angoli e quiete affidabili.")

        // stato feedback
        Panel("Stato dei feedback") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip("Quiete", Pal.quiet, fb.quiet == Status.ACTIVE, Modifier.weight(1f))
                StatusChip("Accelerazione ↑", Pal.ok, fb.accel == Status.ACTIVE, Modifier.weight(1f), fb.accelLevel)
                StatusChip("Decelerazione ↓", Pal.warn, fb.decel == Status.ACTIVE, Modifier.weight(1f), fb.decelLevel)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("OFF: " + listOf(
                    "quiete" to fb.quiet, "accel." to fb.accel, "decel." to fb.decel
                ).filter { it.second == Status.OFF }.joinToString { it.first }.ifEmpty { "–" },
                    color = Pal.muted, fontSize = 11.sp)
            }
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
        val specs = tileSpecs(s).filter { it.id in tiles }
        specs.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { Tile(it.title, it.value, it.unit, it.color, Modifier.weight(1f), it.sub) }
                if (row.size == 1) Box(Modifier.weight(1f))
            }
        }

        // grafici
        Panel("Grafico in tempo reale (ultimi 10 s)") {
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
                unit = channel.unit, xUnit = "s", modifier = Modifier.fillMaxWidth().height(190.dp)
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
                            Checkbox(t.id in tiles, { vm.toggleTile(t.id) }); Text(t.title, fontSize = 14.sp)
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
