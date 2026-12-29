package com.projectpillbox.app.feature.patient

import java.text.Normalizer

private fun String.words() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()

internal fun Pillbox.matches(text: String): List<Medicine> {
    val label = " ${text.words()} "
    return active.filter { med ->
        val name = med.name.words()
        name.isNotEmpty() && label.contains(" $name ")
    }
}

// Solo responde sobre la agenda del usuario. Las consultas clínicas quedan fuera de este flujo.
internal fun PatientState.answer(question: String): String {
    val tokens = question.words().split(" ").toSet()
    fun has(vararg words: String) = words.any { it in tokens }
    val tomorrow = has("manana") && !has("por", "esta")
    val day = if (tomorrow) today.plusDays(1) else today
    val whenText = if (tomorrow) "mañana" else "hoy"
    fun Dose.line() = "${at.atZone(box.zone).toLocalTime().clock()} · $title · $dose · ${status.label}"
    val safety = "Solo puedo consultar tus horarios y registros. Para dudas de uso, dosis o precauciones, consulta a tu médico o farmacéutico."
    if (has("efectos", "duplicar", "contraindicaciones", "sirve", "uso", "puedo", "debo", "deberia", "mezclar", "peligro", "olvido", "embarazo", "precauciones")) return safety
    if (has("proxima", "siguiente", "proximo", "sigue")) {
        val next = (0L..7L).asSequence().flatMap { box.day(day.plusDays(it)) }
            .firstOrNull { it.status == DoseStatus.Pending && it.at >= now }
        return if (next == null) "No hay próximas tomas en los ocho días consultados."
        else "Próxima toma programada · ${next.at.atZone(box.zone).toLocalDate().label()}\n${next.line()}"
    }
    val status = when {
        has("pendiente", "pendientes", "faltan", "falta", "quedan") -> DoseStatus.Pending
        has("tomadas", "tomada", "tome", "registradas", "tomado") -> DoseStatus.Taken
        has("omitidas", "omitida", "omiti") -> DoseStatus.Skipped
        has("agenda", "horario", "horarios", "programadas", "tomas", "tocan", "toca") -> null
        else -> return safety
    }
    val results = box.day(day).filter { status == null || it.status == status }
    val label = status?.let { "tomas ${it.label.lowercase()}s" } ?: "tomas"
    return if (results.isEmpty()) "No hay $label para $whenText."
    else "Tus $label de $whenText\n" + results.joinToString("\n") { it.line() }
}
