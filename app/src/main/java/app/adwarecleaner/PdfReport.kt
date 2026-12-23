package app.adwarecleaner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReportData(
    val client: String,
    val notes: String,
    val removed: List<RemovedApp>,
    val pending: List<Finding>,
    val kept: List<RemovedApp>,
    val scanned: Boolean,
)

fun Long.fmt(pattern: String = "dd/MM/yyyy HH:mm"): String =
    SimpleDateFormat(pattern, Locale.getDefault()).format(Date(this))

fun deviceName(): String {
    val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
    return if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL
    else "$maker ${Build.MODEL}"
}

fun androidVersion(): String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

// Genera el PDF con la API nativa de Android (sin librerías externas)
object PdfReport {
    fun write(context: Context, uri: Uri, data: ReportData) {
        val doc = PdfDocument()
        // Logo del pingüino para la cabecera (reducido a 256 px, de sobra para el PDF)
        val logo = runCatching {
            BitmapFactory.decodeResource(
                context.resources, R.drawable.ic_logo,
                BitmapFactory.Options().apply { inSampleSize = 2 },
            )
        }.getOrNull()
        try {
            ReportWriter(doc, data, logo).render()
            val out = context.contentResolver.openOutputStream(uri)
                ?: error("No se pudo abrir el archivo")
            out.use { doc.writeTo(it) }
        } finally {
            doc.close()
            logo?.recycle()
        }
    }
}

private class ReportWriter(
    private val doc: PdfDocument,
    private val data: ReportData,
    private val logo: Bitmap?,
) {

    // A4 en puntos
    private val w = 595
    private val h = 842
    private val m = 40f
    private val bottom = h - m - 20f

    private var pageNo = 0
    private var page: PdfDocument.Page? = null
    private lateinit var canvas: Canvas
    private var y = 0f

    private val accent = Color.rgb(229, 57, 53)
    private val amber = Color.rgb(230, 140, 0)
    private val green = Color.rgb(46, 160, 67)
    private val blue = Color.rgb(30, 110, 200)
    private val dark = Color.rgb(30, 30, 34)
    private val text = Color.rgb(35, 35, 35)
    private val grey = Color.rgb(120, 120, 120)
    private val zebra = Color.rgb(244, 244, 246)

    private val pTitle = paint(22f, bold = true, c = Color.WHITE)
    private val pSub = paint(10f, c = Color.argb(220, 255, 255, 255))
    private val pH2 = paint(13f, bold = true)
    private val pBody = paint(10f)
    private val pLabel = paint(10f, bold = true, c = grey)
    private val pTh = paint(9f, bold = true, c = Color.WHITE)
    private val pCell = paint(9f)
    private val pMono = paint(8.5f, mono = true)
    private val pSmall = paint(8f, c = grey)
    private val fill = Paint().apply { style = Paint.Style.FILL }

    // Columnas de las tablas: x inicial y ancho
    private val colX = floatArrayOf(m, m + 135f, m + 340f, m + 420f)
    private val colW = floatArrayOf(135f, 205f, 80f, 95f)

    private fun paint(size: Float, bold: Boolean = false, c: Int = text, mono: Boolean = false) =
        Paint().apply {
            isAntiAlias = true
            textSize = size
            color = c
            typeface = Typeface.create(
                if (mono) Typeface.MONOSPACE else Typeface.DEFAULT,
                if (bold) Typeface.BOLD else Typeface.NORMAL
            )
        }

    fun render() {
        newPage()
        header()
        info()

        section("Apps eliminadas (${data.removed.size})")
        if (data.removed.isEmpty()) {
            line("No se ha eliminado ninguna app con esta herramienta.")
        } else {
            table(
                headers = listOf("Nombre", "Paquete", "Origen", "Eliminada"),
                rows = data.removed.sortedBy { it.removedAt }.map {
                    TRow(
                        listOf(it.name, it.packageName, it.source.label, it.removedAt.fmt("dd/MM HH:mm")),
                        c2 = sourceColor(it.source),
                        c3 = green,
                    )
                }
            )
            legend(data.removed.map { it.source }.toSet())
        }

        section("Detectadas sin eliminar (${data.pending.size})")
        when {
            !data.scanned -> line("No se ha realizado ningún análisis en esta sesión.")
            data.pending.isEmpty() -> line("Ninguna. En el último análisis no quedaban apps sospechosas según los criterios de esta herramienta.")
            else -> table(
                headers = listOf("Nombre", "Paquete", "Riesgo", "Instalada"),
                rows = data.pending.map {
                    val date = if (it.installedAt > 0) it.installedAt.fmt("dd/MM/yyyy") else "-"
                    TRow(
                        listOf(it.name, it.packageName, it.risk.label, date),
                        c2 = if (it.risk == Risk.ALTO) accent else amber,
                    )
                }
            )
        }

        if (data.kept.isNotEmpty()) {
            section("Revisadas y conservadas (${data.kept.size})")
            table(
                headers = listOf("Nombre", "Paquete", "Estado", "Revisada"),
                rows = data.kept.sortedBy { it.removedAt }.map {
                    TRow(listOf(it.name, it.packageName, "Conservada", it.removedAt.fmt("dd/MM HH:mm")), c2 = green)
                }
            )
            ensure(12f)
            canvas.drawText("El técnico las ha revisado y ha decidido no eliminarlas.", m, y, pSmall)
            y += 12f
        }

        if (data.notes.isNotBlank()) {
            section("Notas")
            paragraph(data.notes)
        }

        page?.let { doc.finishPage(it) }
        page = null
    }

    // ---------- bloques ----------

    private fun header() {
        fill.color = accent
        canvas.drawRect(0f, 0f, w.toFloat(), 92f, fill)
        canvas.drawText("Informe de limpieza de adware", m, 48f, pTitle)
        canvas.drawText("Generado el ${System.currentTimeMillis().fmt()}", m, 70f, pSub)
        logo?.let {
            val size = 72f
            val left = w - m - size
            canvas.drawBitmap(it, null, RectF(left, 10f, left + size, 10f + size), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        y = 125f
    }

    private fun info() {
        kv("Cliente", data.client.ifBlank { "-" })
        kv("Dispositivo", deviceName())
        kv("Sistema", androidVersion())
        val removed = data.removed.size
        val pending = when {
            !data.scanned -> "sin analizar"
            data.pending.size == 1 -> "1 pendiente de revisar"
            else -> "${data.pending.size} pendientes de revisar"
        }
        val keptText = when (data.kept.size) {
            0 -> ""
            1 -> " · 1 conservada"
            else -> " · ${data.kept.size} conservadas"
        }
        kv("Resultado", (if (removed == 1) "1 eliminada" else "$removed eliminadas") + " · " + pending + keptText)
        y += 6f
    }

    private fun kv(label: String, value: String) {
        canvas.drawText(label, m, y, pLabel)
        canvas.drawText(fit(value, pBody, w - m * 2 - 95f), m + 95f, y, pBody)
        y += 17f
    }

    private fun section(title: String) {
        ensure(60f)
        y += 16f
        canvas.drawText(title, m, y, pH2)
        y += 7f
        fill.color = accent
        canvas.drawRect(m, y, w - m, y + 1.5f, fill)
        y += 18f
    }

    private fun line(s: String) {
        ensure(16f)
        canvas.drawText(fit(s, pBody, w - m * 2), m, y, pBody)
        y += 16f
    }

    private fun paragraph(s: String) {
        val maxW = w - m * 2 - 8f   // el mismo margen que usa fit(), para no recortar nada
        s.split("\n").forEach { raw ->
            var current = ""
            // Las palabras más largas que la línea (p. ej. un enlace) se parten
            raw.split(" ").flatMap { splitLong(it, maxW) }.forEach { word ->
                val next = if (current.isEmpty()) word else "$current $word"
                if (pBody.measureText(next) > maxW && current.isNotEmpty()) {
                    line(current)
                    current = word
                } else {
                    current = next
                }
            }
            line(current)
        }
    }

    private fun splitLong(word: String, maxW: Float): List<String> {
        val parts = ArrayList<String>()
        var rest = word
        while (pBody.measureText(rest) > maxW) {
            val n = pBody.breakText(rest, true, maxW, null).coerceAtLeast(1)
            parts.add(rest.take(n))
            rest = rest.drop(n)
        }
        return parts + rest
    }

    // Fila de tabla: 4 celdas; c2/c3 = color (en negrita) de la 3ª y 4ª columna
    private class TRow(val cells: List<String>, val c2: Int? = null, val c3: Int? = null)

    private fun table(headers: List<String>, rows: List<TRow>) {
        ensure(40f)
        tableHeader(headers)
        rows.forEachIndexed { i, row ->
            val cells = row.cells
            if (y + 18f > bottom) {
                newPage()
                tableHeader(headers)
            }
            if (i % 2 == 0) {
                fill.color = zebra
                canvas.drawRect(m, y - 12f, w - m, y + 6f, fill)
            }
            canvas.drawText(fit(cells[0], pCell, colW[0]), colX[0] + 4f, y, pCell)
            canvas.drawText(fit(cells[1], pMono, colW[1]), colX[1] + 4f, y, pMono)
            canvas.drawText(cells[2], colX[2] + 4f, y, row.c2?.let { paint(9f, bold = true, c = it) } ?: pCell)
            canvas.drawText(cells[3], colX[3] + 4f, y, row.c3?.let { paint(9f, bold = true, c = it) } ?: pCell)
            y += 18f
        }
        y += 4f
    }

    // Explica al cliente qué significa cada origen
    private fun legend(used: Set<Source>) {
        ensure(12f * used.size + 6f)
        y += 2f
        Source.entries.filter { it in used }.forEach {
            val meaning = when (it) {
                Source.ESCANEO -> "detectada automáticamente por el análisis (nombre o firma digital)."
                Source.RASTREO -> "elegida por el técnico en la pestaña de actividad reciente y permisos."
                Source.MANUAL -> "elegida por el técnico; se instaló el mismo día que otras sospechosas."
            }
            canvas.drawText("${it.label}: $meaning", m, y, pSmall)
            y += 12f
        }
    }

    private fun sourceColor(s: Source): Int = when (s) {
        Source.ESCANEO -> accent
        Source.RASTREO -> blue
        Source.MANUAL -> amber
    }

    private fun tableHeader(headers: List<String>) {
        fill.color = dark
        canvas.drawRect(m, y - 12f, w - m, y + 6f, fill)
        headers.forEachIndexed { i, s -> canvas.drawText(s, colX[i] + 4f, y, pTh) }
        y += 20f
    }

    // ---------- páginas ----------

    private fun newPage() {
        page?.let { doc.finishPage(it) }
        pageNo++
        val p = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
        page = p
        canvas = p.canvas
        y = m + 10f
        footer()
    }

    private fun footer() {
        canvas.drawText("Generado con AdWare Cleaner", m, h - 22f, pSmall)
        val s = "Página $pageNo"
        canvas.drawText(s, w - m - pSmall.measureText(s), h - 22f, pSmall)
    }

    private fun ensure(space: Float) {
        if (y + space > bottom) newPage()
    }

    // Recorta el texto con "…" si no cabe en el ancho
    private fun fit(s: String, p: Paint, maxW: Float): String {
        if (p.measureText(s) <= maxW - 8f) return s
        var t = s
        while (t.isNotEmpty() && p.measureText("$t…") > maxW - 8f) t = t.dropLast(1)
        return "$t…"
    }
}
