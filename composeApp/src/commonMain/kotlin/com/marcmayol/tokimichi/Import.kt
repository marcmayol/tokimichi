package com.marcmayol.tokimichi

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.toInstant
import kotlin.time.Duration.Companion.minutes

/** Un archivo subido desde el dispositivo, ya copiado a la app, con la fecha en que se hizo si se conoce. */
data class ImportedFile(val attachment: NewAttachment, val time: PlaceTime?)

/** Cómo va una subida. Sigue viva aunque se gire la pantalla o se salga de la experiencia. */
data class ImportStatus(
    val experienceId: String,
    val done: Int,
    val total: Int,
    val finished: Boolean = false,
    val added: Int = 0,
    val failed: Int = 0,
    val undated: Int = 0,
)

private val EARLIEST = Instant.parse("1990-01-01T00:00:00Z")
private val EXIF_DATE = Regex("""(\d{4}):(\d{2}):(\d{2}) (\d{2}):(\d{2}):(\d{2})""")
private val VIDEO_DATE = Regex("""(\d{4})(\d{2})(\d{2})T(\d{2})(\d{2})(\d{2})(?:\.\d+)?Z""")

private fun MatchResult.localDateTime(): LocalDateTime? = runCatching {
    val (year, month, day, hour, minute, second) = destructured
    LocalDateTime(year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt(), second.toInt())
}.getOrNull()

/**
 * La fecha que guarda la cámara es la hora del reloj de allí. Sin desfase se respeta esa hora tal cual:
 * una foto de las 20:00 sigue diciendo 20:00, aunque se suba desde otro país.
 */
fun exifTime(original: String?, offset: String?, zone: TimeZone): PlaceTime? {
    val local = original?.trim()?.let(EXIF_DATE::matchEntire)?.localDateTime() ?: return null
    val utcOffset = offset?.trim()?.let { runCatching { UtcOffset.parse(it) }.getOrNull() }
    val time = if (utcOffset != null) {
        PlaceTime(local.toInstant(utcOffset), utcOffset.asTimeZone().id, utcOffset.totalSeconds / 60)
    } else {
        PlaceTime.at(local.toInstant(zone), zone)
    }
    return time.takeIf { it.instant >= EARLIEST }
}

/** Los vídeos guardan el instante en UTC, sin saber dónde estabas. Algunos traen fechas de 1904 o 1970. */
fun videoTime(date: String?, zone: TimeZone): PlaceTime? {
    val local = date?.trim()?.let(VIDEO_DATE::matchEntire)?.localDateTime() ?: return null
    val instant = local.toInstant(UtcOffset.ZERO)
    return if (instant >= EARLIEST) PlaceTime.at(instant, zone) else null
}

private val SAME_MOMENT = 30.minutes

/**
 * Lo hecho con poca diferencia es un solo momento, salvo que caiga a cada lado de la medianoche en algo que va por días.
 * Cada grupo lleva la hora del primero.
 */
fun groupForImport(
    files: List<Pair<NewAttachment, PlaceTime>>,
    kind: ExperienceKind,
): List<Pair<PlaceTime, List<NewAttachment>>> {
    val groups = mutableListOf<Pair<PlaceTime, MutableList<NewAttachment>>>()
    var previous: PlaceTime? = null
    files.sortedBy { it.second.instant }.forEach { (file, time) ->
        val last = previous
        val sameDay = last != null && (kind.continuous || time.local.date == last.local.date)
        if (last != null && sameDay && time.instant - last.instant <= SAME_MOMENT) {
            groups.last().second += file
        } else {
            groups += time to mutableListOf(file)
        }
        previous = time
    }
    return groups
}
