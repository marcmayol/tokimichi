package com.marcmayol.tokimichi.montage

import kotlin.math.roundToInt

/**
 * El montaje de reserva, sin IA: reparte los momentos por días con el ritmo del estilo. Se usa
 * cuando la IA falla 3 veces, así que siempre debe pasar la revisión de [ScriptCheck].
 */
object FallbackScript {

    fun build(input: MontageInput, style: MontageStyle): MontageScript {
        require(input.clips.isNotEmpty()) { "Sin fotos ni vídeos no hay película" }
        val withCaptions = compose(input, style, captions = true)
        if (ScriptCheck.problems(withCaptions, input, style).isEmpty()) return withCaptions
        val plain = compose(input, style, captions = false)
        val problems = ScriptCheck.problems(plain, input, style)
        check(problems.isEmpty()) { "El montaje de reserva no pasa la revisión: $problems" }
        return plain
    }

    private fun compose(input: MontageInput, style: MontageStyle, captions: Boolean): MontageScript {
        val clips = input.clips
        val days = input.days
        val target = input.targetSeconds.coerceIn(input.minSeconds(style) + 1, MontageInput.MAX_SECONDS - 1)
            .coerceAtMost(input.longestSeconds(style))

        // Los rótulos de día, solo si hay varios días y no se comen la película.
        val dayCards = !input.continuous && days.size > 1 && days.size * style.dayCardSeconds <= target * 0.25
        fun fixed(chosen: List<Clip>) = style.titleSeconds + style.endingSeconds +
            (if (dayCards) chosen.map { it.day }.distinct().size * style.dayCardSeconds else 0.0)

        // Cuántos planos caben al ritmo del estilo; repartidos a lo largo de toda la experiencia.
        var count = ((target - fixed(clips)) / style.shotTypicalSeconds).roundToInt().coerceIn(1, clips.size)
        var chosen = spread(clips, count)
        while (count < clips.size && fixed(chosen) + chosen.sumOf { input.maxShotSeconds(it, style) } < target) {
            chosen = spread(clips, ++count)
        }
        while (count > 1 && fixed(chosen) + chosen.sumOf { input.minShotSeconds(it, style) } > target) {
            chosen = spread(clips, --count)
        }

        val lengths = fit(chosen.map { input.minShotSeconds(it, style) to input.maxShotSeconds(it, style) }, style.shotTypicalSeconds, target - fixed(chosen))

        val segments = mutableListOf<Segment>()
        val title = input.experience.title.trim().take(style.captionMaxChars)
        segments += TitleCard(safe(title, input, style) ?: "Tokimichi", style.titleSeconds)
        val narrated = mutableSetOf<String>()
        val narratedMoments = mutableSetOf<String>()
        val captioned = mutableSetOf<String>()
        var currentDay: Int? = null
        chosen.forEachIndexed { i, clip ->
            if (dayCards && clip.day != currentDay) {
                segments += DayCard(clip.day, input.experience.objective?.trim()?.takeIf { it in input.places }, style.dayCardSeconds)
            }
            currentDay = clip.day
            val caption = if (captions && captioned.add(clip.momentId)) clip.body?.let { shorten(it, style.captionMaxChars) }?.let { safe(it, input, style) } else null
            // Una nota de voz por momento y cada una una sola vez, aunque dos momentos compartan archivo.
            val narration = if (clip.momentId in narratedMoments) null
                else input.narrations[clip.momentId]?.firstOrNull { it !in narrated }?.also { narrated += it; narratedMoments += clip.momentId }
            segments += Shot(clip.momentId, clip.attachmentId, lengths[i], caption = caption, narrationId = narration)
        }
        val year = input.experience.year
        val ending = listOfNotNull(input.experience.objective?.trim()?.takeIf { it.isNotEmpty() }, year.toString()).joinToString(" · ")
        segments += EndCard(safe(ending.take(style.captionMaxChars), input, style) ?: year.toString(), style.endingSeconds)
        return MontageScript(styleId = style.id, segments = segments)
    }

    private fun safe(text: String, input: MontageInput, style: MontageStyle): String? =
        text.takeIf { ScriptCheck.textProblems(it, "", style, input.days.toSet()).isEmpty() }

    /** [n] elementos repartidos a lo largo de la lista, del primero al último. */
    internal fun <T> spread(items: List<T>, n: Int): List<T> {
        if (n >= items.size) return items
        if (n == 1) return listOf(items[items.size / 2])
        return (0 until n).map { i -> items[(i * (items.size - 1).toDouble() / (n - 1)).roundToInt()] }.distinct()
    }

    /**
     * Duraciones de plano dentro de sus límites que suman [total]: empieza por la típica del
     * estilo y reparte la diferencia entre los planos que aún tienen margen. En décimas de segundo.
     */
    internal fun fit(bounds: List<Pair<Double, Double>>, typical: Double, total: Double): List<Double> {
        val tenths = bounds.map { (lo, hi) -> kotlin.math.ceil(lo * 10).toInt() to kotlin.math.floor(hi * 10).toInt() }
        val out = tenths.map { (lo, hi) -> (typical * 10).roundToInt().coerceIn(lo, hi) }.toMutableList()
        var diff = (total * 10).roundToInt() - out.sum()
        while (diff != 0) {
            val room = out.indices.filter { if (diff > 0) out[it] < tenths[it].second else out[it] > tenths[it].first }
            if (room.isEmpty()) break
            val step = if (diff > 0) 1 else -1
            for (i in room) {
                if (diff == 0) break
                out[i] += step
                diff -= step
            }
        }
        return out.map { it / 10.0 }
    }

    private fun shorten(text: String, max: Int): String {
        val line = text.lineSequence().first { it.isNotBlank() }.trim()
        if (line.length <= max) return line
        val cut = line.take(max - 1)
        val space = cut.lastIndexOf(' ')
        return (if (space > max / 2) cut.take(space) else cut).trimEnd(',', '.', ';', ':', ' ') + "…"
    }
}
