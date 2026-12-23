package com.biofeedback.kinematics.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.biofeedback.kinematics.ui.theme.Pal
import kotlin.math.max

class ChartSeries(val label: String, val color: Color, val y: FloatArray, val x: FloatArray? = null)

/** Grafico lineare minimale: assi, griglia, serie multiple, interruzione della linea sui valori NaN. */
@Composable
fun LineChart(series: List<ChartSeries>, unit: String, xUnit: String, modifier: Modifier = Modifier, markMax: Boolean = false) {
    val tm = rememberTextMeasurer()
    val small = TextStyle(color = Pal.muted, fontSize = 10.sp)
    Canvas(modifier) {
        val left = 46.dp.toPx(); val bottom = 18.dp.toPx(); val pad = 6.dp.toPx()
        val w = size.width - left - pad; val h = size.height - bottom - pad
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        for (s in series) for (i in s.y.indices) {
            val y = s.y[i]; if (y.isNaN()) continue
            minY = minOf(minY, y); maxY = maxOf(maxY, y)
            val x = s.x?.getOrNull(i) ?: i.toFloat()
            minX = minOf(minX, x); maxX = maxOf(maxX, x)
        }
        if (minY > maxY) {
            drawText(tm, "In attesa di dati…", Offset(left + 8, pad + 8), small); return@Canvas
        }
        if (maxY - minY < 1e-3f) { minY -= 1f; maxY += 1f }
        val m = (maxY - minY) * 0.08f; minY -= m; maxY += m
        if (maxX - minX < 1e-6f) maxX = minX + 1f

        // griglia + etichette asse Y
        for (g in 0..4) {
            val v = minY + (maxY - minY) * g / 4f
            val yy = pad + h - h * g / 4f
            drawLine(Pal.line, Offset(left, yy), Offset(left + w, yy), strokeWidth = 1f)
            drawText(tm, fmt(v.toDouble(), if (maxY - minY < 10) 2 else 0), Offset(2.dp.toPx(), yy - 6.dp.toPx()), small)
        }
        drawText(tm, "$unit   ·   asse X: $xUnit  [${fmt(minX.toDouble(), 1)} … ${fmt(maxX.toDouble(), 1)}]",
            Offset(left, size.height - 14.dp.toPx()), small)

        for ((si, s) in series.withIndex()) {
            val n = s.y.size
            val stride = max(1, n / 900)
            val path = Path()
            var pen = false
            var i = 0
            while (i < n) {
                val y = s.y[i]
                if (y.isNaN()) { pen = false; i += stride; continue }
                val x = s.x?.getOrNull(i) ?: i.toFloat()
                val px = left + (x - minX) / (maxX - minX) * w
                val py = pad + h - (y - minY) / (maxY - minY) * h
                if (!pen) { path.moveTo(px, py); pen = true } else path.lineTo(px, py)
                i += stride
            }
            drawPath(path, s.color, style = Stroke(width = 2.dp.toPx()))
            if (markMax && si == 0) {
                // punto di velocità massima della finestra visibile
                val im = s.y.indices.filter { !s.y[it].isNaN() }.maxByOrNull { s.y[it] }
                if (im != null) {
                    val px = left + ((s.x?.getOrNull(im) ?: im.toFloat()) - minX) / (maxX - minX) * w
                    val py = pad + h - (s.y[im] - minY) / (maxY - minY) * h
                    drawCircle(Pal.peak, 5.dp.toPx(), Offset(px, py))
                    val txt = tm.measure("max ${fmt(s.y[im].toDouble(), 0)}", TextStyle(color = Pal.peak, fontSize = 11.sp))
                    val gapX = 8.dp.toPx()
                    val tx = if (px + gapX + txt.size.width <= left + w) px + gapX else px - gapX - txt.size.width
                    drawText(txt, topLeft = Offset(tx, (py - txt.size.height * 0.8f).coerceAtLeast(0f)))
                }
            }
            drawText(tm, s.label, Offset(left + 6.dp.toPx() + si * 90.dp.toPx(), pad + 2.dp.toPx()), TextStyle(color = s.color, fontSize = 10.sp))
        }
    }
}
