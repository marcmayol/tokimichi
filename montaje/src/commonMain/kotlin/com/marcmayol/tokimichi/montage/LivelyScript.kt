package com.marcmayol.tokimichi.montage

import kotlin.math.roundToInt

/**
 * La película viva: hasta [MAX_PER_DAY] momentos por día, cada uno con un plano. Las fotos se
 * animan con IA (el renderizador recibe esos vídeos aparte); los vídeos van tal cual; las notas de
 * voz suenan encima de su momento. No tiene tope de 90 s: lo marca el número de días.
 */
object LivelyScript {
    const val MAX_PER_DAY = 5

    /** Lo que dura un plano de foto animada: lo que genera el modelo de vídeo. */
    const val ANIMATED_SECONDS = 5.0

    /** Un plano puede alargarse hasta aquí para que quepa su nota de voz. */
    const val MAX_SHOT_SECONDS = 8.0

    /** Lo más que se usa de un vídeo cuando no hay nota de voz. */
    const val VIDEO_SECONDS = 6.0

    /**
     * [noteSeconds] dice cuánto dura cada nota de voz (por su id); si no se sabe, el plano no se
     * alarga por ella.
     */
    fun build(input: MontageInput, style: MontageStyle, noteSeconds: (String) -> Double? = { null }): MontageScript {
        require(input.clips.isNotEmpty()) { "Sin fotos ni vídeos no hay película" }
        val chosen = choose(input)
        val dayCards = !input.continuous && input.days.size > 1

        val segments = mutableListOf<Segment>()
        segments += TitleCard(safe(input.experience.title.trim().take(style.captionMaxChars), input, style) ?: "Tokimichi", style.titleSeconds)
        val usedNotes = mutableSetOf<String>()
        var currentDay: Int? = null
        for (clip in chosen) {
            if (dayCards && clip.day != currentDay) {
                segments += DayCard(clip.day, input.experience.objective?.trim()?.takeIf { it in input.places }, style.dayCardSeconds)
            }
            currentDay = clip.day
            val note = input.narrations[clip.momentId]?.firstOrNull { it !in usedNotes }?.also { usedNotes += it }
            val base = when (clip.kind) {
                ClipKind.VIDEO -> minOf(clip.durationSeconds ?: VIDEO_SECONDS, VIDEO_SECONDS)
                else -> ANIMATED_SECONDS
            }
            val withNote = note?.let(noteSeconds)?.let { maxOf(base, it + 0.5) } ?: base
            val seconds = (withNote.coerceIn(1.0, MAX_SHOT_SECONDS) * 10).roundToInt() / 10.0
            val caption = clip.body?.let { shorten(it, style.captionMaxChars) }?.let { safe(it, input, style) }
            segments += Shot(clip.momentId, clip.attachmentId, seconds, caption = caption, narrationId = note)
        }
        val ending = listOfNotNull(input.experience.objective?.trim()?.takeIf { it.isNotEmpty() }, input.experience.year.toString()).joinToString(" · ")
        segments += EndCard(safe(ending.take(style.captionMaxChars), input, style) ?: input.experience.year.toString(), style.endingSeconds)
        return MontageScript(styleId = style.id, segments = segments)
    }

    /** Un plano por momento (el vídeo si lo tiene; si no, su primera foto), hasta 5 por día repartidos. */
    fun choose(input: MontageInput): List<Clip> =
        input.clips.groupBy { it.day }.entries.sortedBy { it.key }.map { it.value }.flatMap { dayClips ->
            val moments = dayClips.groupBy { it.momentId }.values.map { clips -> clips.firstOrNull { it.kind == ClipKind.VIDEO } ?: clips.first() }
            FallbackScript.spread(moments, MAX_PER_DAY)
        }

    /** Los planos de foto que hay que animar, con su texto para la IA de vídeo. */
    fun photosToAnimate(script: MontageScript, input: MontageInput): List<Clip> =
        script.segments.filterIsInstance<Shot>().mapNotNull { input.clip(it.momentId, it.attachmentId) }.filter { it.kind == ClipKind.PHOTO }

    private fun safe(text: String, input: MontageInput, style: MontageStyle): String? =
        text.takeIf { ScriptCheck.textProblems(it, "", style, input.days.toSet()).isEmpty() }

    private fun shorten(text: String, max: Int): String {
        val line = text.lineSequence().first { it.isNotBlank() }.trim()
        if (line.length <= max) return line
        val cut = line.take(max - 1)
        val space = cut.lastIndexOf(' ')
        return (if (space > max / 2) cut.take(space) else cut).trimEnd(',', '.', ';', ':', ' ') + "…"
    }
}
