package com.projectpillbox.app.feature.patient.presentation

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.projectpillbox.app.feature.patient.*
import java.io.File
import java.time.Instant

internal fun createFollowUpPdf(ctx: Context, s: PatientState, entries: List<SymptomEntry>, days: Int, brand: String): Uri {
    val now = Instant.now()
    val today = now.atZone(s.box.zone).toLocalDate()
    val first = today.minusDays(days.toLong() - 1)
    val doses = (0L until days.toLong()).flatMap { s.box.day(first.plusDays(it)) }
        .filter { it.at <= now }.sortedByDescending { it.at }
    val symptoms = entries.filter { it.at.atZone(s.box.zone).toLocalDate() in first..today }.sortedByDescending { it.at }
    val dir = File(ctx.cacheDir, "pillbox-reports").apply { mkdirs() }
    dir.listFiles()?.filter { it.isFile && it.lastModified() < System.currentTimeMillis() - 86_400_000L }?.forEach { it.delete() }
    val file = File.createTempFile("reporte-salud-", ".pdf", dir)
    val doc = PdfDocument()
    var number = 0
    var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    var y = 48
    fun footer() {
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.DKGRAY; textSize = 10f; typeface = Typeface.DEFAULT }
        page.canvas.drawText("Información privada · Página $number", 42f, 810f, footerPaint)
        doc.finishPage(page)
    }
    fun newPage() {
        footer()
        page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++number).create())
        y = 48
    }
    fun line(text: String, size: Float = 12f, bold: Boolean = false) {
        paint.color = if (bold) Color.rgb(0, 104, 105) else Color.rgb(29, 42, 49)
        paint.textSize = size
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, 511)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        // Split long notes by rendered lines, including across pages.
        var start = 0
        while (start < layout.lineCount) {
            var end = start
            while (end < layout.lineCount && y + layout.getLineBottom(end) - layout.getLineTop(start) <= 770) end++
            if (end == start) { newPage(); continue }
            val height = layout.getLineBottom(end - 1) - layout.getLineTop(start)
            page.canvas.save()
            page.canvas.clipRect(42f, y.toFloat(), 553f, (y + height).toFloat())
            page.canvas.translate(42f, (y - layout.getLineTop(start)).toFloat())
            layout.draw(page.canvas)
            page.canvas.restore()
            y += height
            start = end
            if (start < layout.lineCount) newPage()
        }
        y += 9
    }
    try {
        line(brand, 15f, true)
        line("Reporte de seguimiento", 25f, true)
        line("Paciente: ${s.box.displayName.ifBlank { s.email }}")
        line("Periodo: ${first.label()} – ${today.label()} · Generado: ${now.reportDate(s.box.zone)}")
        line("Las confirmaciones son declaraciones del paciente, no verificaciones de ingesta. Las tomas sin confirmar se estiman con los horarios vigentes y no equivalen a omisiones.")
        line("Historial de tomas", 17f, true)
        line("Confirmadas: ${doses.count { it.status == DoseStatus.Taken }} · Omitidas: ${doses.count { it.status == DoseStatus.Skipped }} · Pendientes/sin confirmar: ${doses.count { it.status == DoseStatus.Pending }}")
        if (doses.isEmpty()) line("No hay tomas en el periodo.")
        doses.forEach {
            line("${it.at.reportDate(s.box.zone)} | ${it.title} | ${it.confirmationLabel(now)}", 12f, true)
            line("Dosis registrada: ${it.dose}" + (it.takenAt?.let { actual -> " · Hora declarada: ${actual.reportDate(s.box.zone)}" } ?: ""))
        }
        line("Diario de síntomas", 17f, true)
        if (symptoms.isEmpty()) line("No hay síntomas registrados en el periodo.")
        symptoms.forEach {
            line("${it.at.reportDate(s.box.zone)} | ${it.symptoms.joinToString(", ")}", 12f, true)
            if (it.medicine.isNotBlank()) line("Toma asociada: ${it.medicine}" + (it.scheduledAt?.let { at -> " · ${at.reportDate(s.box.zone)}" } ?: ""))
            if (it.intensity > 0) line("Intensidad declarada: ${it.intensity}/10")
            if (it.notes.isNotBlank()) line("Observaciones: ${it.notes}")
        }
        line("Este reporte no determina la causa de los síntomas ni reemplaza una evaluación médica.")
        footer()
        file.outputStream().use { doc.writeTo(it) }
    } catch (e: Exception) {
        file.delete()
        throw e
    } finally { doc.close() }
    return FileProvider.getUriForFile(ctx, "${ctx.packageName}.labels", file)
}
