package com.biofeedback.kinematics.recording

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.biofeedback.kinematics.config.AppJson
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Dati di una registrazione caricata per grafici e confronto. */
class SessionData(val meta: SessionMeta, val columns: Map<String, FloatArray>) {
    val t: FloatArray get() = columns["t_s"] ?: FloatArray(0)
    fun series(name: String): FloatArray = columns[name] ?: FloatArray(0)

    /** Statistiche riassuntive per il confronto fra sessioni. */
    fun summary(): List<Pair<String, String>> {
        fun max(n: String) = series(n).filter { !it.isNaN() }.maxOrNull()
        fun last(n: String) = series(n).lastOrNull { !it.isNaN() }
        fun mean(n: String) = series(n).filter { !it.isNaN() }.takeIf { it.isNotEmpty() }?.average()
        val quiet = series("quiete")
        val quietPct = if (quiet.isNotEmpty()) quiet.count { it > 0.5f } * 100.0 / quiet.size else null
        fun f(v: Number?, fmt: String) = v?.let { String.format(fmt, it) } ?: "–"
        return listOf(
            "Durata (s)" to f(meta.durationS, "%.1f"),
            "Frequenza campionamento (Hz)" to f(meta.sampleRateHz, "%.0f"),
            "Profilo" to meta.profileName,
            "Escursione angolare max (°)" to f(max("tilt_deg"), "%.1f"),
            "Velocità angolare max (°/s)" to f(max("velocita_angolare_degs"), "%.0f"),
            "Velocità angolare media (°/s)" to f(mean("velocita_angolare_degs"), "%.1f"),
            "Accelerazione lineare max (m/s²)" to f(max("acc_lineare_ms2"), "%.2f"),
            "Oscillazioni (n)" to f(last("oscillazioni"), "%.0f"),
            "Regolarità media (%)" to f(mean("regolarita_pct"), "%.0f"),
            "Tempo in quiete (%)" to f(quietPct, "%.0f"),
            "Distanza attendibile (m)" to f(last("distanza_attendibile_m"), "%.2f"),
            "Distanza incertezza elevata (m)" to f(last("distanza_incerta_m"), "%.2f")
        )
    }
}

class SessionRepository(private val context: Context) {

    val root: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "sessions").also { it.mkdirs() }

    fun newSessionDir(id: String) = File(root, id)

    fun list(): List<SessionMeta> = root.listFiles { f -> f.isDirectory }.orEmpty()
        .mapNotNull { d -> loadMeta(d) }
        .sortedByDescending { it.startIso }

    private fun loadMeta(d: File): SessionMeta? = runCatching {
        AppJson.decodeFromString(SessionMeta.serializer(), File(d, "meta.json").readText())
    }.getOrNull()

    fun load(id: String): SessionData? {
        val d = File(root, id)
        val meta = loadMeta(d) ?: return null
        val f = File(d, "processed.csv")
        if (!f.exists()) return null
        val lines = f.readLines()
        if (lines.size < 2) return SessionData(meta, emptyMap())
        val header = lines[0].split(',')
        val cols = header.map { FloatArray(lines.size - 1) }
        for (i in 1 until lines.size) {
            val p = lines[i].split(',')
            for (c in header.indices) {
                cols[c][i - 1] = p.getOrNull(c)?.toFloatOrNull() ?: Float.NaN
            }
        }
        // l'affidabilità è testuale: la codifichiamo 0/1/2 per i grafici
        val relIdx = header.indexOf("affidabilita")
        if (relIdx >= 0) for (i in 1 until lines.size) {
            cols[relIdx][i - 1] = when (lines[i].split(',').getOrNull(relIdx)) {
                "RELIABLE" -> 0f; "HIGH_UNCERTAINTY" -> 1f; else -> 2f
            }
        }
        return SessionData(meta, header.indices.associate { header[it] to cols[it] })
    }

    fun delete(id: String) { File(root, id).deleteRecursively() }

    /** Crea un archivio ZIP (raw.csv, processed.csv, events.csv, meta.json) e apre il selettore di condivisione. */
    fun share(id: String) {
        val dir = File(root, id)
        val out = File(File(context.cacheDir, "export").also { it.mkdirs() }, "sessione_$id.zip")
        ZipOutputStream(out.outputStream().buffered()).use { z ->
            dir.listFiles()?.forEach { f ->
                z.putNextEntry(ZipEntry(f.name)); f.inputStream().use { it.copyTo(z) }; z.closeEntry()
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", out)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(i, "Esporta registrazione").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
