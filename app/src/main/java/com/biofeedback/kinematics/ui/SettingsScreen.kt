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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.biofeedback.kinematics.MainViewModel
import com.biofeedback.kinematics.config.Comparator
import com.biofeedback.kinematics.config.DynamicsConfig
import com.biofeedback.kinematics.config.DynSource
import com.biofeedback.kinematics.config.EventRule
import com.biofeedback.kinematics.config.Metric
import com.biofeedback.kinematics.config.Param
import com.biofeedback.kinematics.config.Profile
import com.biofeedback.kinematics.ui.theme.Pal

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
            Note("Le modifiche sono salvate automaticamente e applicate subito. Ogni parametro ha un interruttore ON/OFF: se OFF la condizione/il parametro viene ignorato.")
        }

        Panel("Generale") {
            Text("Frequenza di campionamento", color = Pal.muted, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(50, 100, 200).forEach { hz ->
                    FilterChip(p.general.sampleRateHz == hz, { set(p.copy(general = p.general.copy(sampleRateHz = hz))) }, label = { Text("$hz Hz") })
                }
            }
            Note("Applicata al prossimo avvio dei sensori. ${vm.hubInfo}${if (vm.maxRateHz > 0) " · max ${vm.maxRateHz} Hz" else ""}")
            ValueSlider("Sensibilità generale", "×", p.general.sensitivity, 0.3f..3f, 0.1f,
                { set(p.copy(general = p.general.copy(sensitivity = it))) })
            Note("Moltiplica la sensibilità di tutte le soglie: valori > 1 fanno scattare i feedback più facilmente.")
            ParamSlider("Intensità sonora", "%", p.general.volume.copy(value = p.general.volume.value * 100), 0f..100f, 5f,
                { set(p.copy(general = p.general.copy(volume = it.copy(value = it.value / 100)))) }, 0, "OFF = audio disattivato")
            ParamSlider(
                "Intensità vibrazione", "%", p.general.vibrationIntensity.copy(value = p.general.vibrationIntensity.value * 100), 0f..100f, 5f,
                { set(p.copy(general = p.general.copy(vibrationIntensity = it.copy(value = it.value / 100)))) }, 0,
                if (vm.hasVibrator) "OFF = vibrazione disattivata" else "Vibrazione non disponibile su questo dispositivo"
            )
            ParamSlider("Soglia di oscillazione (ampiezza minima)", "°", p.general.oscMinAmplitudeDeg, 0.5f..20f, 0.5f,
                { set(p.copy(general = p.general.copy(oscMinAmplitudeDeg = it))) }, 1, "Ampiezza minima per contare un'oscillazione")
        }

        // ---------------- A. quiete
        val q = p.quiet
        Panel("A · Feedback di quiete") {
            SwitchRow("Attivo", q.enabled, { set(p.copy(quiet = q.copy(enabled = it))) })
            ParamSlider("Soglia massima di accelerazione", "m/s²", q.accThreshold, 0.05f..2f, 0.05f, { set(p.copy(quiet = q.copy(accThreshold = it))) }, 2)
            ParamSlider("Soglia massima di velocità angolare", "°/s", q.gyroThreshold, 0.5f..30f, 0.5f, { set(p.copy(quiet = q.copy(gyroThreshold = it))) })
            ParamSlider("Durata minima della quiete", "ms", q.minDurationMs, 100f..10000f, 100f, { set(p.copy(quiet = q.copy(minDurationMs = it))) }, 0)
            ParamSlider("Tolleranza alle piccole oscillazioni", "%", q.tolerance.copy(value = q.tolerance.value * 100), 0f..100f, 5f,
                { set(p.copy(quiet = q.copy(tolerance = it.copy(value = it.value / 100)))) }, 0, "Isteresi: la quiete termina solo oltre soglia × (1 + tolleranza)")
            ParamSlider("Ritardo di attivazione del feedback", "ms", q.delayMs, 0f..3000f, 50f, { set(p.copy(quiet = q.copy(delayMs = it))) }, 0)
            ParamSlider("Frequenza del suono", "Hz", q.toneHz, 200f..2500f, 10f, { set(p.copy(quiet = q.copy(toneHz = it))) }, 0)
            OutputsRow(q.out) { set(p.copy(quiet = q.copy(out = it))) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ vm.applySuggestedQuiet() }) { Text("Usa soglie dalla calibrazione") }
            }
        }

        DynamicsPanel("B · Feedback di accelerazione (tono ascendente)", p.accel, true) { set(p.copy(accel = it)) }
        DynamicsPanel("C · Feedback di decelerazione (tono discendente)", p.decel, false) { set(p.copy(decel = it)) }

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

@Composable
private fun DynamicsPanel(title: String, c: DynamicsConfig, accel: Boolean, onChange: (DynamicsConfig) -> Unit) {
    val lin = c.source == DynSource.LINEAR
    Panel(title) {
        SwitchRow("Attivo", c.enabled, { onChange(c.copy(enabled = it)) })
        DropdownField("Grandezza di riferimento", DynSource.values().toList(), c.source, { it.label }, {
            onChange(
                if (it == DynSource.LINEAR) c.copy(source = it, threshold = c.threshold.copy(value = 1f), fullScale = c.fullScale.copy(value = 4f))
                else c.copy(source = it, threshold = c.threshold.copy(value = 150f), fullScale = c.fullScale.copy(value = 600f))
            )
        })
        ParamSlider(if (accel) "Soglia di attivazione" else "Soglia di decelerazione", c.source.unit, c.threshold,
            if (lin) 0.1f..10f else 10f..1000f, if (lin) 0.1f else 5f, { onChange(c.copy(threshold = it)) }, if (lin) 1 else 0,
            "OFF = tono proporzionale continuo fin da valori minimi")
        ParamSlider("Intensità / entità della variazione (fondo scala)", c.source.unit, c.fullScale,
            if (lin) 0.5f..20f else 50f..3000f, if (lin) 0.5f else 25f, { onChange(c.copy(fullScale = it)) }, if (lin) 1 else 0,
            "Eccesso oltre soglia al quale il tono raggiunge l'estremo")
        ParamSlider("Durata minima dell'evento", "ms", c.minDurationMs, 0f..1000f, 10f, { onChange(c.copy(minDurationMs = it)) }, 0)
        ParamSlider("Ritardo di attivazione", "ms", c.delayMs, 0f..3000f, 50f, { onChange(c.copy(delayMs = it)) }, 0)
        ParamSlider("Frequenza sonora minima", "Hz", c.fMinHz, 100f..2000f, 10f, { onChange(c.copy(fMinHz = it)) }, 0)
        ParamSlider("Frequenza sonora massima", "Hz", c.fMaxHz, 200f..4000f, 10f, { onChange(c.copy(fMaxHz = it)) }, 0)
        ParamSlider("Velocità di variazione del tono", "Hz/s", c.slewHzPerS, 100f..10000f, 100f, { onChange(c.copy(slewHzPerS = it)) }, 0)
        OutputsRow(c.out) { onChange(c.copy(out = it)) }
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
