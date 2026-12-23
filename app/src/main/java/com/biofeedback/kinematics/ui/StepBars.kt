package com.biofeedback.kinematics.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biofeedback.kinematics.config.Band
import com.biofeedback.kinematics.config.BandScale
import com.biofeedback.kinematics.ui.theme.Pal
import kotlin.math.abs
import kotlin.math.roundToInt

private val HANDLE_MARGIN = 12.dp

/**
 * Barra a gradini. Ogni colonna è un gradino della scala, colorata da [colorOf].
 * [handles] sono le posizioni (0..steps) dei cursori trascinabili; [marker] è il valore istantaneo in gradini.
 */
@Composable
private fun StairBar(
    steps: Int, colorOf: (Int) -> Color, handles: List<Int>, description: String,
    modifier: Modifier = Modifier, marker: Float? = null, onMove: ((handle: Int, step: Int) -> Unit)? = null
) {
    val curHandles by rememberUpdatedState(handles)
    val curMove by rememberUpdatedState(onMove)
    var dragged by remember { mutableIntStateOf(0) }
    val hasHandles = onMove != null
    val input = if (!hasHandles) Modifier else Modifier
        .pointerInput(steps) {
            val m = HANDLE_MARGIN.toPx()
            detectTapGestures { o ->
                val st = ((o.x - m) / (size.width - 2 * m) * steps).roundToInt().coerceIn(0, steps)
                val h = curHandles.indices.minByOrNull { abs(curHandles[it] - st) } ?: 0
                curMove?.invoke(h, st)
            }
        }
        .pointerInput(steps) {
            val m = HANDLE_MARGIN.toPx()
            fun pos(x: Float) = (x - m) / (size.width - 2 * m) * steps
            detectHorizontalDragGestures(
                onDragStart = { o -> dragged = curHandles.indices.minByOrNull { abs(curHandles[it] - pos(o.x)) } ?: 0 }
            ) { ch, _ ->
                ch.consume()
                val st = pos(ch.position.x).roundToInt().coerceIn(0, steps)
                if (curHandles[dragged] != st) curMove?.invoke(dragged, st)
            }
        }
    Canvas(
        modifier.fillMaxWidth().height(if (hasHandles) 76.dp else 34.dp).then(input)
            .semantics { contentDescription = description }
    ) {
        val m = HANDLE_MARGIN.toPx()
        val w = size.width - 2 * m
        val colW = w / steps
        val gap = minOf(2.dp.toPx(), colW * 0.25f)
        val base = if (hasHandles) size.height - 26.dp.toPx() else size.height
        for (i in 0 until steps) {
            val hh = base * (0.30f + 0.70f * (i + 1) / steps)
            drawRoundRect(colorOf(i), Offset(m + i * colW + gap / 2, base - hh), Size(colW - gap, hh), CornerRadius(2.dp.toPx()))
        }
        marker?.let {
            val x = m + it.coerceIn(0f, steps.toFloat()) * colW
            drawLine(Pal.bg, Offset(x, 0f), Offset(x, base), 7.dp.toPx())
            drawLine(Color.White, Offset(x, 0f), Offset(x, base), 3.dp.toPx())
        }
        if (hasHandles) for (h in handles) {
            val x = m + h * colW
            drawLine(Color.White, Offset(x, 0f), Offset(x, base + 10.dp.toPx()), 2.dp.toPx())
            drawCircle(Color.White, 11.dp.toPx(), Offset(x, base + 13.dp.toPx()))
            drawCircle(Pal.bg, 5.dp.toPx(), Offset(x, base + 13.dp.toPx()))
        }
    }
}

@Composable
private fun StepButton(sign: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick, enabled = enabled, modifier = Modifier.size(48.dp).semantics { contentDescription = description },
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = Pal.surface2, contentColor = Pal.text,
            disabledContainerColor = Pal.surface2.copy(alpha = 0.4f), disabledContentColor = Pal.muted.copy(alpha = 0.4f)
        )
    ) { Text(sign, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
}

/** Valore fra i pulsanti − e +. */
@Composable
private fun Stepper(label: String, value: String, canDown: Boolean, canUp: Boolean, modifier: Modifier = Modifier, onStep: (Int) -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Pal.muted, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepButton("−", "$label: diminuisci", canDown) { onStep(-1) }
            Text(value, color = Pal.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            StepButton("+", "$label: aumenta", canUp) { onStep(1) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Legend(vararg items: Pair<Color, String>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        items.forEach { (c, t) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(10.dp).background(c, CircleShape)); Text(t, color = Pal.muted, fontSize = 12.sp)
            }
        }
    }
}

private fun bandColor(b: Band, sc: BandScale): (Int) -> Color = { i ->
    val mid = (i + 0.5f) * sc.step
    if (mid > b.lo && (mid < b.hi || b.openTop(sc))) Pal.inside else Pal.outside
}

private fun bandText(b: Band, sc: BandScale, unit: String): String {
    val lo = fmt(b.lo.toDouble(), sc.decimals)
    return if (b.openTop(sc)) "da $lo $unit in su" else "da $lo a ${fmt(b.hi.toDouble(), sc.decimals)} $unit"
}

/** Regolazione dell'intervallo di biofeedback: due cursori sulla stessa barra, tolleranza minima e massima. */
@Composable
fun BandEditor(title: String, unit: String, band: Band, scale: BandScale, onChange: (Band) -> Unit) {
    val n = (scale.max / scale.step).roundToInt()
    val lo = (band.lo / scale.step).roundToInt().coerceIn(0, n - 1)
    val hi = (band.hi / scale.step).roundToInt().coerceIn(lo + 1, n)
    val set = { l: Int, h: Int -> onChange(Band(l * scale.step, h * scale.step)) }
    val moveLo = { s: Int -> set(s.coerceIn(0, hi - 1), hi) }
    val moveHi = { s: Int -> set(lo, s.coerceIn(lo + 1, n)) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = Pal.text, fontSize = 14.sp)
        Text("Suona ${bandText(band, scale, unit)}", color = Pal.inside, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        StairBar(n, bandColor(band, scale), listOf(lo, hi), "$title: ${bandText(band, scale, unit)}") { h, s ->
            if (h == 0) moveLo(s) else moveHi(s)
        }
        Legend(Pal.inside to "attiva il feedback", Pal.outside to "escluso, nessun suono")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stepper("Tolleranza minima", fmt(band.lo.toDouble(), scale.decimals), lo > 0, lo < hi - 1, Modifier.weight(1f)) { moveLo(lo + it) }
            Stepper("Tolleranza massima", if (band.openTop(scale)) "nessun limite" else fmt(band.hi.toDouble(), scale.decimals),
                hi > lo + 1, hi < n, Modifier.weight(1f)) { moveHi(hi + it) }
        }
    }
}

/** Intervallo in sola lettura con il valore istantaneo (linea bianca). */
@Composable
fun BandGauge(title: String, unit: String, band: Band, scale: BandScale, value: Double?, active: Boolean) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(title, color = Pal.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(if (value == null) bandText(band, scale, unit) else "${fmt(value, scale.decimals)} $unit",
                color = if (active) Pal.inside else Pal.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        StairBar((scale.max / scale.step).roundToInt(), bandColor(band, scale), emptyList(),
            "$title: intervallo ${bandText(band, scale, unit)}", marker = value?.let { (it / scale.step).toFloat() })
    }
}

/** Intervallo di frequenze sonore: due cursori sulla stessa barra. */
@Composable
fun FrequencyEditor(lo: Float, hi: Float, color: Color, onChange: (Float, Float) -> Unit) {
    val step = 100f; val n = 30
    val l = (lo / step).roundToInt().coerceIn(1, n - 1)
    val h = (hi / step).roundToInt().coerceIn(l + 1, n)
    val setLo = { s: Int -> onChange(s.coerceIn(1, h - 1) * step, h * step) }
    val setHi = { s: Int -> onChange(l * step, s.coerceIn(l + 1, n) * step) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Frequenza sonora", color = Pal.text, fontSize = 14.sp)
        StairBar(n, { i -> if (i in l until h) color else Pal.line }, listOf(l, h),
            "Frequenza sonora: da ${lo.roundToInt()} a ${hi.roundToInt()} Hz") { k, s -> if (k == 0) setLo(s) else setHi(s) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stepper("Frequenza minima", "${lo.roundToInt()} Hz", l > 1, l < h - 1, Modifier.weight(1f)) { setLo(l + it) }
            Stepper("Frequenza massima", "${hi.roundToInt()} Hz", h > l + 1, h < n, Modifier.weight(1f)) { setHi(h + it) }
        }
    }
}

/**
 * Soglia di quiete a gradini: verde = fermo, giallo = piccole oscillazioni tollerate una volta raggiunta la quiete,
 * rosso = movimento. A zero la grandezza non viene considerata.
 */
@Composable
fun QuietThreshold(title: String, unit: String, value: Float, tolerance: Float, scale: BandScale, onChange: (Float) -> Unit) {
    val n = (scale.max / scale.step).roundToInt()
    val cur = (value / scale.step).roundToInt().coerceIn(0, n)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Stepper(title, if (cur == 0) "non usata" else "fino a ${fmt(value.toDouble(), scale.decimals)} $unit", cur > 0, cur < n) {
            onChange((cur + it).coerceIn(0, n) * scale.step)
        }
        StairBar(n, { i ->
            val mid = (i + 0.5f) * scale.step
            when { cur == 0 -> Pal.line; mid < value -> Pal.inside; mid < value * (1 + tolerance) -> Pal.tolerated; else -> Pal.outside }
        }, listOf(cur), "$title: soglia ${fmt(value.toDouble(), scale.decimals)} $unit") { _, s -> onChange(s * scale.step) }
    }
}

/** Valore scelto fra gradini prefissati, con − e + e tacche che mostrano la posizione. */
@Composable
fun StepChoice(label: String, options: List<Float>, value: Float, text: (Float) -> String, color: Color = Pal.accent, hint: String? = null, onChange: (Float) -> Unit) {
    val idx = options.indices.minByOrNull { abs(options[it] - value) } ?: 0
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(label, color = Pal.text, fontSize = 14.sp)
            if (hint != null) Text(hint, color = Pal.muted, fontSize = 12.sp)
            Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                options.indices.forEach { i ->
                    Box(Modifier.weight(1f).height(6.dp).background(if (i <= idx) color else Pal.line, RoundedCornerShape(3.dp)))
                }
            }
        }
        StepButton("−", "$label: diminuisci", idx > 0) { onChange(options[idx - 1]) }
        Text(text(value), color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.size(76.dp, 20.dp))
        StepButton("+", "$label: aumenta", idx < options.lastIndex) { onChange(options[idx + 1]) }
    }
}
