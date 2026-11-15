package com.marcmayol.tokimichi.montage

import kotlinx.datetime.Instant

/** Una foto o un vídeo que puede salir en la película. */
data class Clip(
    val momentId: String,
    val attachmentId: String,
    val kind: ClipKind,
    /** Duración del vídeo; null en las fotos o si no se conoce. */
    val durationSeconds: Double?,
    /** Día de la experiencia, empezando en 1. En los eventos, siempre 1. */
    val day: Int,
    val time: Instant,
    val body: String?,
)

/**
 * Lo que se le da a la IA para escribir el guion: solo los momentos que el usuario no ha quitado.
 * [clips] va en orden cronológico.
 */
data class MontageInput(
    val experience: MontageExperience,
    val language: String,
    val clips: List<Clip>,
    /** Notas de voz de cada momento: id del momento a ids de sus audios. */
    val narrations: Map<String, List<String>>,
    /** Lugares que pueden salir en los rótulos de día. */
    val places: Set<String>,
) {
    val continuous: Boolean get() = experience.continuous

    /** Días con algo que enseñar, en orden. */
    val days: List<Int> get() = clips.map { it.day }.distinct().sorted()

    fun clip(momentId: String, attachmentId: String): Clip? =
        clips.firstOrNull { it.momentId == momentId && it.attachmentId == attachmentId }

    fun maxShotSeconds(clip: Clip, style: MontageStyle): Double = when (clip.kind) {
        ClipKind.VIDEO -> clip.durationSeconds?.let { minOf(it, style.shotMaxSeconds * 2) } ?: style.shotMaxSeconds
        else -> style.shotMaxSeconds
    }

    fun minShotSeconds(clip: Clip, style: MontageStyle): Double = when (clip.kind) {
        ClipKind.VIDEO -> clip.durationSeconds?.let { minOf(it, style.shotMinSeconds) } ?: style.shotMinSeconds
        else -> style.shotMinSeconds
    }

    private fun usesDayCards(style: MontageStyle) = !continuous && days.size > 1

    /** Lo más largo que puede salir con este material: con poco material no se llega a 60 s. */
    fun longestSeconds(style: MontageStyle): Double =
        style.titleSeconds + style.endingSeconds +
            (if (usesDayCards(style)) days.size * style.dayCardSeconds else 0.0) +
            clips.sumOf { maxShotSeconds(it, style) }

    fun minSeconds(style: MontageStyle): Double = minOf(MIN_SECONDS, longestSeconds(style))

    /** Duración buscada: 60 s, y 5 s más por cada día a partir del segundo, hasta 90. */
    val targetSeconds: Double
        get() {
            val extra = if (continuous) clips.size / 10 else days.size - 1
            return (MIN_SECONDS + extra * 5).coerceAtMost(MAX_SECONDS)
        }

    companion object {
        const val MIN_SECONDS = 60.0
        const val MAX_SECONDS = 90.0

        /**
         * Prepara la entrada a partir de los momentos guardados. [excluded] son los momentos que el
         * usuario ha quitado de la película.
         */
        fun from(experience: MontageExperience, moments: List<MontageMoment>, excluded: Set<String>, language: String): MontageInput {
            val kept = moments.filter { it.id !in excluded }.sortedBy { it.time }
            val clips = kept.flatMap { moment ->
                val day = if (experience.continuous) 1 else moment.day.coerceAtLeast(1)
                moment.files.filter { it.kind != ClipKind.AUDIO }.map {
                    Clip(
                        momentId = moment.id,
                        attachmentId = it.id,
                        kind = it.kind,
                        durationSeconds = it.durationMs?.let { ms -> ms / 1000.0 },
                        day = day,
                        time = moment.time,
                        body = moment.body?.takeIf { b -> b.isNotBlank() },
                    )
                }
            }
            val narrations = kept.associate { m -> m.id to m.files.filter { it.kind == ClipKind.AUDIO }.map { it.id } }
                .filterValues { it.isNotEmpty() }
            val places = listOfNotNull(experience.objective, experience.origin).map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            return MontageInput(experience, language, clips, narrations, places)
        }
    }
}
