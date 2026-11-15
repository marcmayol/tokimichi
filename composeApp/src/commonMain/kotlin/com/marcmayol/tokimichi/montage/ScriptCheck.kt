package com.marcmayol.tokimichi.montage

import com.marcmayol.tokimichi.AttachmentKind

/**
 * Revisa un guion antes de montarlo. Devuelve los fallos, escritos para que la IA los entienda
 * y lo corrija en el siguiente intento; vacío si se puede montar.
 */
object ScriptCheck {
    /** Margen para los redondeos de las duraciones. */
    private const val SLACK = 0.05
    private val dayMention = Regex("""(?i)\b(d[ií]a|day)\s+(\d+)""")

    fun problems(script: MontageScript, input: MontageInput, style: MontageStyle): List<String> {
        val out = mutableListOf<String>()
        if (script.version != SCRIPT_VERSION) out += "La versión del guion debe ser $SCRIPT_VERSION, no ${script.version}."
        if (script.styleId != style.id) out += "El estilo debe ser «${style.id}», no «${script.styleId}»."
        script.music?.let { if (it.length > 200) out += "Los matices de la música no pueden pasar de 200 caracteres." }

        val segments = script.segments
        if (segments.firstOrNull() !is TitleCard) out += "El primer segmento debe ser el título (type \"title\")."
        if (segments.lastOrNull() !is EndCard) out += "El último segmento debe ser el final (type \"ending\")."
        if (segments.count { it is TitleCard } > 1) out += "Solo puede haber un título."
        if (segments.count { it is EndCard } > 1) out += "Solo puede haber un final."
        if (segments.none { it is Shot }) out += "El guion no tiene ningún plano con fotos o vídeos."

        val validDays = input.days.toSet()
        val usedClips = mutableSetOf<Pair<String, String>>()
        val usedNarrations = mutableSetOf<String>()
        val usedDayCards = mutableSetOf<Int>()
        var lastShot: Clip? = null
        var pendingDay: Int? = null

        segments.forEachIndexed { i, segment ->
            val n = i + 1
            if (segment.seconds <= 0.0) out += "El segmento $n tiene una duración de ${segment.seconds} s."
            when (segment) {
                is TitleCard -> {
                    checkText(segment.text, "El título", style, validDays, out)
                    if (segment.seconds !in (style.titleSeconds - 1)..(style.titleSeconds + 1)) {
                        out += "El título debe durar unos ${style.titleSeconds} s."
                    }
                }
                is EndCard -> {
                    checkText(segment.text, "El final", style, validDays, out)
                    if (segment.seconds !in (style.endingSeconds - 1)..(style.endingSeconds + 1)) {
                        out += "El final debe durar unos ${style.endingSeconds} s."
                    }
                }
                is DayCard -> {
                    when {
                        input.continuous -> out += "Esta experiencia es de un solo bloque: no lleva rótulos de día (segmento $n)."
                        segment.day !in validDays -> out += "El segmento $n habla del día ${segment.day}, pero los días con fotos o vídeos son ${validDays.sorted()}."
                        !usedDayCards.add(segment.day) -> out += "El día ${segment.day} tiene más de un rótulo."
                        lastShot != null && segment.day <= lastShot!!.day -> out += "El rótulo del día ${segment.day} va después de planos de ese día o de uno posterior."
                    }
                    segment.place?.let { place ->
                        if (input.places.none { it.equals(place.trim(), ignoreCase = true) }) {
                            out += "El lugar «$place» del segmento $n no es de esta experiencia. Usa solo: ${input.places.sorted()} o ninguno."
                        }
                    }
                    if (segment.seconds !in (style.dayCardSeconds - 0.5)..(style.dayCardSeconds + 1)) {
                        out += "Los rótulos de día deben durar unos ${style.dayCardSeconds} s."
                    }
                    pendingDay = segment.day
                }
                is Shot -> {
                    val clip = input.clip(segment.momentId, segment.attachmentId)
                    if (clip == null) {
                        out += "El plano $n usa la foto o vídeo «${segment.attachmentId}» del momento «${segment.momentId}», que no está en la lista."
                    } else {
                        if (!usedClips.add(clip.momentId to clip.attachmentId)) out += "El plano $n repite «${clip.attachmentId}»."
                        val lo = input.minShotSeconds(clip, style)
                        val hi = input.maxShotSeconds(clip, style)
                        if (segment.seconds < lo - SLACK || segment.seconds > hi + SLACK) {
                            out += "El plano $n dura ${segment.seconds} s; en este estilo debe durar entre $lo y $hi s."
                        }
                        if (clip.kind == AttachmentKind.VIDEO) {
                            val length = clip.durationSeconds
                            if (segment.startSeconds < 0 || (length != null && segment.startSeconds + segment.seconds > length + SLACK)) {
                                out += "El plano $n se sale del vídeo, que dura $length s."
                            }
                        } else if (segment.startSeconds != 0.0) {
                            out += "El plano $n es una foto: startSeconds debe ser 0."
                        }
                        val previous = lastShot
                        if (previous != null && clip.time < previous.time) out += "El plano $n va antes en el tiempo que el anterior: los planos van en orden cronológico."
                        val day = pendingDay
                        if (day != null && clip.day != day) out += "El rótulo del día $day va seguido de un plano del día ${clip.day}."
                        lastShot = clip
                    }
                    pendingDay = null
                    segment.caption?.let { checkText(it, "El rótulo del plano $n", style, validDays, out) }
                    segment.narrationId?.let { id ->
                        when {
                            id !in input.narrations[segment.momentId].orEmpty() -> out += "La nota de voz «$id» del plano $n no es de ese momento."
                            !usedNarrations.add(id) -> out += "La nota de voz «$id» se usa dos veces."
                        }
                    }
                }
            }
        }

        val total = script.seconds
        val min = input.minSeconds(style)
        if (total < min - SLACK || total > MontageInput.MAX_SECONDS + SLACK) {
            out += "La película dura ${round1(total)} s; debe durar entre ${round1(min)} y ${MontageInput.MAX_SECONDS} s."
        }
        return out
    }

    private fun checkText(text: String, what: String, style: MontageStyle, days: Set<Int>, out: MutableList<String>) {
        out += textProblems(text, what, style, days)
    }

    /** Fallos de un texto suelto: el montaje de reserva lo usa para no poner un rótulo que no pasaría. */
    internal fun textProblems(text: String, what: String, style: MontageStyle, days: Set<Int>): List<String> {
        val out = mutableListOf<String>()
        if (text.isBlank()) out += "$what está vacío."
        if (text.length > style.captionMaxChars) out += "$what tiene ${text.length} caracteres; el máximo es ${style.captionMaxChars}."
        dayMention.findAll(text).forEach { match ->
            val day = match.groupValues[2].toInt()
            if (day !in days) out += "$what habla del día $day, que no tiene fotos ni vídeos."
        }
        return out
    }

    private fun round1(x: Double) = kotlin.math.round(x * 10) / 10
}
