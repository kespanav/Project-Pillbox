package com.projectpillbox.app.feature.patient.presentation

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
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.projectpillbox.app.R
import com.projectpillbox.app.core.preferences.BrandingSettings
import com.projectpillbox.app.feature.patient.*
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.min

internal fun createFollowUpPdf(ctx: Context, s: PatientState, entries: List<SymptomEntry>, days: Int,
    branding: BrandingSettings, generatedBy: String): Uri {
    val now = Instant.now()
    val today = now.atZone(s.box.zone).toLocalDate()
    val first = today.minusDays(days.toLong() - 1)
    val doses = (0L until days.toLong()).flatMap { s.box.day(first.plusDays(it)) }
        .filter { it.at <= now }.sortedByDescending { it.at }
    val symptoms = entries.filter { it.at.atZone(s.box.zone).toLocalDate() in first..today }
        .sortedByDescending { it.at }
    val logo = branding.logoPath?.let { runCatching { BitmapFactory.decodeFile(it) }.getOrNull() }
        ?: BitmapFactory.decodeResource(ctx.resources, R.drawable.dosivit_original_logo)
    val dir = File(ctx.cacheDir, "pillbox-reports").apply { mkdirs() }
    dir.listFiles()?.filter { it.isFile && it.lastModified() < System.currentTimeMillis() - 86_400_000L }?.forEach { it.delete() }
    val file = File.createTempFile("reporte-salud-", ".pdf", dir)
    val doc = PdfDocument()
    val report = FollowUpPdfLayout(doc, branding, logo)
    val date = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    try {
        report.startPage()
        report.info(generatedBy.ifBlank { s.box.displayName.ifBlank { s.email } },
            now.atZone(s.box.zone).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")),
            "${first.format(date)} - ${today.format(date)}", s.box.zone.id)
        report.summary(listOf(
            "Confirmadas" to doses.count { it.status == DoseStatus.Taken },
            "Pendientes / sin confirmar" to doses.count { it.status == DoseStatus.Pending },
            "Omitidas" to doses.count { it.status == DoseStatus.Skipped }))
        report.table("Historial de tomas", listOf("Fecha y hora prevista", "Medicamento y dosis", "Estado y hora declarada"),
            listOf(114, 242, 163), doses.map { d ->
                listOf(d.at.reportDate(s.box.zone), d.title + "\nDosis: " + d.dose,
                    d.confirmationLabel(now) + (d.takenAt?.let { "\n${it.reportDate(s.box.zone)}" } ?: ""))
            }, "No hay tomas en el periodo seleccionado.")
        report.table("Diario de síntomas", listOf("Fecha y hora", "Síntomas e intensidad", "Toma asociada / observaciones"),
            listOf(114, 177, 228), symptoms.map { e ->
                listOf(e.at.reportDate(s.box.zone),
                    e.symptoms.joinToString(", ") + (if (e.intensity > 0) "\nIntensidad: ${e.intensity}/10" else ""),
                    buildList {
                        if (e.medicine.isNotBlank()) add(e.medicine)
                        e.scheduledAt?.let { add("Toma: ${it.reportDate(s.box.zone)}") }
                        if (e.notes.isNotBlank()) add(e.notes)
                    }.joinToString("\n").ifBlank { "Sin observaciones" })
            }, "No hay síntomas registrados en el periodo seleccionado.")
        report.note("Las confirmaciones son declaraciones del paciente, no verificaciones de ingesta. " +
            "Las tomas pendientes o sin confirmar se estiman con los horarios vigentes y no equivalen a omisiones. " +
            "Este reporte no determina la causa de los síntomas ni reemplaza una evaluación médica.")
        report.finishPage()
        file.outputStream().use { doc.writeTo(it) }
    } catch (e: Exception) {
        file.delete()
        throw e
    } finally {
        try { report.finishPage() } finally { doc.close(); logo?.recycle() }
    }
    return FileProvider.getUriForFile(ctx, "${ctx.packageName}.labels", file)
}

/** A4: usa la paleta clara elegida incluso en modo oscuro, para facilitar la impresión. */
private class FollowUpPdfLayout(
    private val doc: PdfDocument, private val branding: BrandingSettings, private val logo: Bitmap?
) {
    private val accent = branding.palette.primary.toArgb()
    private val soft = branding.palette.soft.toArgb()
    private val ink = Color.rgb(24, 40, 52)
    private val muted = Color.rgb(79, 96, 110)
    private val rule = Color.rgb(224, 231, 236)
    private val surface = Color.rgb(248, 250, 252)
    private val left = 38f
    private val right = 557f
    private val width = 519
    private val bottom = 785f
    private var number = 0
    private var page: PdfDocument.Page? = null
    private val canvas: Canvas get() = checkNotNull(page).canvas
    private var y = 0f
    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun rounded(x: Float, top: Float, w: Float, h: Float, color: Int, radius: Float = 10f) {
        canvas.drawRoundRect(RectF(x, top, x + w, top + h), radius, radius, fill(color))
    }

    private fun layout(text: String, w: Int, size: Float = 11f, color: Int = ink, bold: Boolean = false): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, w.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).setLineSpacing(2f, 1f).build()
    }

    private fun draw(text: StaticLayout, x: Float, top: Float) {
        canvas.save(); canvas.translate(x, top); text.draw(canvas); canvas.restore()
    }
    private fun line(top: Float) { canvas.drawRect(left, top, right, top + 1f, fill(rule)) }
    private fun space(height: Float) { if (y + height > bottom) startPage() }

    fun startPage() {
        finishPage()
        page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
        canvas.drawColor(Color.WHITE)
        canvas.drawRect(0f, 0f, 595f, 7f, fill(accent))
        rounded(left, 32f, 58f, 58f, soft, 12f)
        logo?.let { bitmap ->
            val scale = min(50f / bitmap.width, 50f / bitmap.height)
            val w = bitmap.width * scale
            val h = bitmap.height * scale
            val x = left + (58f - w) / 2
            val top = 32f + (58f - h) / 2
            canvas.drawBitmap(bitmap, null, RectF(x, top, x + w, top + h),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }
        val brand = layout(branding.appName, 442, 14f, accent, true)
        draw(brand, 110f, 32f)
        val title = layout("Reporte de seguimiento", 442, 24f, ink, true)
        draw(title, 110f, 37f + brand.height)
        y = maxOf(108f, 49f + brand.height + title.height)
        line(y); y += 17f
    }

    fun finishPage() {
        val current = page ?: return
        line(804f)
        draw(layout("CONFIDENCIAL · Información privada de salud", 410, 9f, muted, true), left, 813f)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted; textSize = 9f; textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("Página $number", right, 822f, paint)
        doc.finishPage(current)
        page = null
    }

    fun info(name: String, generated: String, period: String, zone: String) {
        val nameLabel = layout("GENERADO POR / PACIENTE", 282, 9f, accent, true)
        val dateLabel = layout("FECHA Y HORA DE EMISIÓN", 193, 9f, accent, true)
        val nameText = layout(name, 282, 14f, ink, true)
        val dateText = layout(generated, 193, 13f, ink, true)
        val zoneText = layout(zone, 193, 9f, muted)
        val row = maxOf(nameLabel.height + 5 + nameText.height,
            dateLabel.height + 5 + dateText.height + 3 + zoneText.height)
        val periodLabel = layout("PERIODO CONSULTADO", width - 28, 9f, accent, true)
        val periodText = layout(period, width - 28, 13f, ink, true)
        val h = 14f + row + 13f + periodLabel.height + 4f + periodText.height + 14f
        space(h)
        rounded(left, y, width.toFloat(), h, soft)
        draw(nameLabel, left + 14f, y + 14f)
        draw(nameText, left + 14f, y + 19f + nameLabel.height)
        draw(dateLabel, left + 312f, y + 14f)
        draw(dateText, left + 312f, y + 19f + dateLabel.height)
        draw(zoneText, left + 312f, y + 22f + dateLabel.height + dateText.height)
        val periodTop = y + 27f + row
        draw(periodLabel, left + 14f, periodTop)
        draw(periodText, left + 14f, periodTop + periodLabel.height + 4f)
        y += h + 19f
    }

    fun summary(items: List<Pair<String, Int>>) {
        val title = layout("Resumen de tomas", width, 16f, ink, true)
        space(title.height + 85f)
        draw(title, left, y); y += title.height + 9f
        val gap = 9f
        val w = (width - gap * (items.size - 1)) / items.size
        items.forEachIndexed { i, (label, count) ->
            val x = left + i * (w + gap)
            rounded(x, y, w, 70f, soft)
            rounded(x + 11f, y + 12f, 4f, 45f, accent, 2f)
            draw(layout(count.toString(), (w - 30).toInt(), 22f, accent, true), x + 22f, y + 9f)
            draw(layout(label, (w - 30).toInt(), 10f, ink), x + 22f, y + 36f)
        }
        y += 87f
    }

    fun table(title: String, headings: List<String>, widths: List<Int>, rows: List<List<String>>, empty: String) {
        fun header(continued: Boolean) {
            val t = layout(if (continued) "$title (continuación)" else title, width, 16f, ink, true)
            draw(t, left, y); y += t.height + 4f
            val sub = layout("${rows.size} registros", width, 10f, muted)
            draw(sub, left, y); y += sub.height + 9f
            val labels = headings.mapIndexed { i, label -> layout(label, widths[i] - 18, 10f, Color.WHITE, true) }
            val h = labels.maxOf { it.height } + 18f
            rounded(left, y, width.toFloat(), h, accent, 7f)
            var x = left
            labels.forEachIndexed { i, label -> draw(label, x + 9f, y + 9f); x += widths[i] }
            y += h
        }
        space(120f); header(false)
        if (rows.isEmpty()) {
            val t = layout(empty, width - 18, 11f, muted)
            rounded(left, y + 2f, width.toFloat(), t.height + 18f, surface, 6f)
            draw(t, left + 9f, y + 11f); y += t.height + 36f
            return
        }
        rows.forEachIndexed { rowIndex, cells ->
            val layouts = cells.mapIndexed { i, cell -> layout(cell, widths[i] - 18, 10.5f, ink) }
            val starts = IntArray(layouts.size)
            // Mantener la fila unida cuando sea posible. Dividir por líneas si no cabe en una página.
            if (rowIndex > 0 && y + layouts.maxOf { it.height } + 18f > bottom) {
                startPage(); header(true)
            }
            while (layouts.indices.any { starts[it] < layouts[it].lineCount }) {
                val available = bottom - y - 18f
                val ends = IntArray(layouts.size) { i ->
                    val l = layouts[i]
                    val start = starts[i]
                    var end = start
                    while (end < l.lineCount && l.getLineBottom(end) - l.getLineTop(start) <= available) end++
                    end
                }
                val h = layouts.indices.maxOf { i ->
                    if (ends[i] > starts[i]) layouts[i].getLineBottom(ends[i] - 1) -
                        layouts[i].getLineTop(starts[i]) else 0
                }
                if (h == 0) { startPage(); header(true); continue }
                val rowHeight = h + 18f
                canvas.drawRect(left, y, right, y + rowHeight, fill(if (rowIndex % 2 == 0) surface else Color.WHITE))
                var x = left
                layouts.forEachIndexed { i, l ->
                    val start = starts[i]
                    val end = ends[i]
                    if (end > start) {
                        val top = l.getLineTop(start)
                        val height = l.getLineBottom(end - 1) - top
                        canvas.save()
                        canvas.clipRect(x + 9f, y + 9f, x + widths[i] - 9f, y + 9f + height)
                        canvas.translate(x + 9f, y + 9f - top)
                        l.draw(canvas); canvas.restore()
                    }
                    starts[i] = end
                    x += widths[i]
                }
                y += rowHeight; line(y)
                if (layouts.indices.any { starts[it] < layouts[it].lineCount }) { startPage(); header(true) }
            }
        }
        y += 20f
    }

    fun note(message: String) {
        val title = layout("Consideraciones del reporte", width - 28, 11f, accent, true)
        val t = layout(message, width - 28, 10f, muted)
        val h = title.height + t.height + 32f
        space(h)
        rounded(left, y, width.toFloat(), h, soft)
        draw(title, left + 14f, y + 12f)
        draw(t, left + 14f, y + 18f + title.height)
        y += h
    }
}
