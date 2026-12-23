package com.biofeedback.kinematics.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.biofeedback.kinematics.config.OutputSel
import com.biofeedback.kinematics.config.Param
import com.biofeedback.kinematics.ui.theme.Pal
import java.util.Locale
import kotlin.math.roundToInt

fun fmt(v: Double, d: Int = 1): String = if (v.isNaN() || v.isInfinite()) "n/d" else String.format(Locale.US, "%.${d}f", v)

@Composable
fun Panel(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Pal.surface),
        border = BorderStroke(1.dp, Pal.line)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title.uppercase(), color = Pal.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
            content()
        }
    }
}

@Composable
fun Tile(label: String, value: String, unit: String, color: Color, modifier: Modifier = Modifier, sub: String? = null) {
    Card(
        modifier, colors = CardDefaults.cardColors(containerColor = Pal.surface2),
        border = BorderStroke(1.dp, Pal.line)
    ) {
        Column(Modifier.padding(10.dp)) {
            Text(label, color = Pal.muted, fontSize = 11.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, color = color, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                Text(" $unit", color = Pal.muted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 3.dp))
            }
            if (sub != null) Text(sub, color = color, fontSize = 10.sp)
        }
    }
}

/** Parametro numerico con interruttore ON/OFF indipendente e cursore. */
@Composable
fun ParamSlider(
    label: String, unit: String, p: Param, range: ClosedFloatingPointRange<Float>, step: Float,
    onChange: (Param) -> Unit, decimals: Int = 1, hint: String? = null
) {
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = p.enabled, onCheckedChange = { onChange(p.copy(enabled = it)) })
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Text(label, color = if (p.enabled) Pal.text else Pal.muted, fontSize = 14.sp)
                if (hint != null) Text(hint, color = Pal.muted, fontSize = 10.sp)
            }
            Text("${fmt(p.value.toDouble(), decimals)} $unit", color = if (p.enabled) Pal.accent else Pal.muted, fontSize = 14.sp)
        }
        Slider(
            value = p.value.coerceIn(range.start, range.endInclusive),
            onValueChange = { v -> onChange(p.copy(value = ((v / step).roundToInt() * step).coerceIn(range.start, range.endInclusive))) },
            valueRange = range, enabled = p.enabled
        )
    }
}

/** Valore semplice (senza ON/OFF). */
@Composable
fun ValueSlider(
    label: String, unit: String, value: Float, range: ClosedFloatingPointRange<Float>, step: Float,
    onChange: (Float) -> Unit, decimals: Int = 1
) {
    Column(Modifier.fillMaxWidth()) {
        Row {
            Text(label, color = Pal.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text("${fmt(value.toDouble(), decimals)} $unit", color = Pal.accent, fontSize = 14.sp)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { onChange(((it / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)) },
            valueRange = range
        )
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, hint: String? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Pal.text, fontSize = 14.sp)
            if (hint != null) Text(hint, color = Pal.muted, fontSize = 10.sp)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun <T> DropdownField(label: String, options: List<T>, selected: T, labelOf: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(label, color = Pal.muted, fontSize = 11.sp)
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                Text(labelOf(selected), maxLines = 1, modifier = Modifier.weight(1f))
                Text("▾")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach {
                    DropdownMenuItem(text = { Text(labelOf(it)) }, onClick = { open = false; onSelect(it) })
                }
            }
        }
    }
}

@Composable
fun OutputsRow(out: OutputSel, onChange: (OutputSel) -> Unit) {
    Column {
        Text("Uscite (nessuna selezionata = solo registrazione evento)", color = Pal.muted, fontSize = 11.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(out.sound, { onChange(out.copy(sound = it)) }); Text("Suono", fontSize = 13.sp)
            Checkbox(out.vibration, { onChange(out.copy(vibration = it)) }); Text("Vibrazione", fontSize = 13.sp)
            Checkbox(out.visual, { onChange(out.copy(visual = it)) }); Text("Visivo", fontSize = 13.sp)
        }
    }
}

@Composable
fun StatusChip(label: String, color: Color, active: Boolean, modifier: Modifier = Modifier, level: Float = 0f) {
    Card(
        modifier,
        colors = CardDefaults.cardColors(containerColor = if (active) color.copy(alpha = 0.25f) else Pal.surface2),
        border = BorderStroke(1.dp, if (active) color else Pal.line)
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(label, color = if (active) color else Pal.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            if (level > 0f) {
                LinearProgressIndicator(
                    progress = { level }, color = color, trackColor = Pal.line,
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
fun Note(text: String) = Text(text, color = Pal.muted, fontSize = 11.sp)
