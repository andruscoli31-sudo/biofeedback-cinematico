package com.biofeedback.kinematics.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biofeedback.kinematics.MainViewModel
import com.biofeedback.kinematics.ui.theme.Pal

private val viewChannels = listOf(
    "Escursione angolare (°)" to "tilt_deg",
    "Angolo asse principale (°)" to "angolo_principale_deg",
    "Velocità angolare (°/s)" to "velocita_angolare_degs",
    "Accelerazione angolare (°/s²)" to "acc_angolare_degs2",
    "Accelerazione lineare (m/s²)" to "acc_lineare_ms2",
    "Spostamento stimato (m)" to "spostamento_m",
    "Distanza attendibile cumulata (m)" to "distanza_attendibile_m",
    "Oscillazioni (n)" to "oscillazioni",
    "Regolarità (%)" to "regolarita_pct",
    "Quiete (0/1)" to "quiete"
)

@Composable
fun RecordingsScreen(vm: MainViewModel) {
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val a by vm.viewerA.collectAsStateWithLifecycle()
    val b by vm.viewerB.collectAsStateWithLifecycle()
    var ch by remember { mutableStateOf(viewChannels[0]) }
    LaunchedEffect(Unit) { vm.refreshSessions() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (a != null) {
            Panel("Analisi della registrazione" + if (b != null) " (confronto)" else "") {
                DropdownField("Grandezza", viewChannels, ch, { it.first }, { ch = it })
                val sa = a!!
                val series = buildList {
                    add(ChartSeries("A · ${sa.meta.id}", Pal.seriesA, sa.series(ch.second), sa.t))
                    b?.let { add(ChartSeries("B · ${it.meta.id}", Pal.seriesB, it.series(ch.second), it.t)) }
                }
                LineChart(series, ch.first.substringAfter('(').substringBefore(')'), "s", Modifier.fillMaxWidth().height(230.dp))
                val sumA = sa.summary(); val sumB = b?.summary()
                sumA.forEachIndexed { i, (k, v) ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(k, color = Pal.muted, fontSize = 12.sp, modifier = Modifier.weight(1.6f))
                        Text(v, color = Pal.seriesA, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        if (sumB != null) Text(sumB[i].second, color = Pal.seriesB, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    }
                }
                Note("Il confronto allinea le registrazioni dall'istante di inizio (t = 0).")
                Button({ vm.closeViewer() }, Modifier.fillMaxWidth()) { Text("Chiudi analisi") }
            }
        }

        Panel("Registrazioni salvate (${sessions.size})") {
            if (sessions.isEmpty()) Note("Nessuna registrazione. Dalla scheda Monitor: Avvia → ● Registra.")
            sessions.forEach { m ->
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(m.id.replace('_', ' '), color = Pal.text, fontSize = 14.sp)
                    Text("${m.profileName} · ${fmt(m.durationS, 1)} s · ${m.device} · ${fmt(m.sampleRateHz, 0)} Hz", color = Pal.muted, fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton({ vm.openSession(m.id, 0) }, Modifier.weight(1f)) { Text("Apri (A)", fontSize = 12.sp) }
                        OutlinedButton({ vm.openSession(m.id, 1) }, Modifier.weight(1f), enabled = a != null) { Text("Confronta (B)", fontSize = 12.sp) }
                        OutlinedButton({ vm.shareSession(m.id) }, Modifier.weight(1f)) { Text("Esporta", fontSize = 12.sp) }
                        OutlinedButton({ vm.deleteSession(m.id) }, Modifier.weight(1f)) { Text("Elimina", fontSize = 12.sp) }
                    }
                }
            }
            Note("L'esportazione crea un archivio ZIP con raw.csv (dati grezzi), processed.csv (parametri elaborati), events.csv (eventi di feedback) e meta.json (data, durata, dispositivo, soglie, calibrazione). I CSV si aprono direttamente in Excel.")
        }
    }
}
