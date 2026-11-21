package com.marcmayol.tokimichi

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.offsetAt
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

enum class ExperienceStatus { IN_PROGRESS, COMPLETED }

/**
 * Qué se está viviendo. Un viaje o una escapada van por días, que cambian a medianoche. Un evento
 * ([continuous]) es un solo bloque, dure lo que dure. Al crearlo se elige «solo hoy», y sus avisos
 * paran pasado ese día, o «hasta que lo finalice», y siguen hasta entonces.
 */
enum class ExperienceKind(val continuous: Boolean, val defaultCheckIns: Int, val hasOrigin: Boolean) {
    TRIP(false, 2, true),
    GETAWAY(false, 2, true),
    EXCURSION(true, 1, false),
    BIRTHDAY(true, 1, false),
    PARTY(true, 1, false),
    MEETUP(true, 1, false),
    FAMILY(true, 1, false),
    OTHER(true, 1, false);

    companion object {
        fun fromStored(name: String): ExperienceKind = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

enum class AttachmentKind { PHOTO, VIDEO, AUDIO }

data class Experience(
    val id: String,
    val title: String,
    val kind: ExperienceKind,
    val origin: String?,
    val objective: String?,
    val placeTheme: PlaceTheme,
    val startedAt: Instant,
    val startedTimeZone: String,
    val plannedEndAt: Instant?,
    val completedAt: Instant?,
    val status: ExperienceStatus,
)

/** Un instante junto con la hora que marcaba el reloj donde estabas. */
data class PlaceTime(
    val instant: Instant,
    val timeZoneId: String,
    val utcOffsetMinutes: Int,
) {
    /**
     * Usa el desfase guardado, no las reglas actuales de la zona: si un país cambia su
     * horario, un recuerdo antiguo debe seguir diciendo la hora que era entonces.
     */
    val local: LocalDateTime
        get() = instant.toLocalDateTime(
            UtcOffset(hours = utcOffsetMinutes / 60, minutes = utcOffsetMinutes % 60).asTimeZone(),
        )

    /** La misma fecha y el mismo lugar, a otra hora del reloj de allí. */
    fun atClock(hour: Int, minute: Int): PlaceTime {
        // Sin cambio de hora se conservan los segundos: si no, editar podría alterar el orden del día.
        if (local.hour == hour && local.minute == minute) return this
        val date = local.date
        val offset = UtcOffset(hours = utcOffsetMinutes / 60, minutes = utcOffsetMinutes % 60)
        val moved = LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, hour, minute).toInstant(offset)
        return copy(instant = moved)
    }

    companion object {
        fun at(instant: Instant, zone: TimeZone) =
            PlaceTime(instant, zone.id, zone.offsetAt(instant).totalSeconds / 60)
    }
}

data class Attachment(
    val id: String,
    val relativePath: String,
    val kind: AttachmentKind,
    val mimeType: String?,
    val sizeBytes: Long?,
    val durationMs: Long?,
    val place: GeoPoint? = null,
)

/** Un punto en el mapa, en grados. */
data class GeoPoint(val latitude: Double, val longitude: Double) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0) { "Coordenadas fuera de rango" }
    }

    companion object {
        /** Null si falta algo, está fuera de rango o es el 0,0 que ponen algunos móviles sin GPS. */
        fun of(latitude: Double?, longitude: Double?): GeoPoint? {
            if (latitude == null || longitude == null) return null
            if (latitude.isNaN() || longitude.isNaN()) return null
            if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
            if (latitude == 0.0 && longitude == 0.0) return null
            return GeoPoint(latitude, longitude)
        }

        /** El formato ISO 6709 de los vídeos: «+39.5696+002.6502/» o con altura «+39.5696+002.6502+010.000/». */
        fun parseIso6709(text: String?): GeoPoint? {
            val m = text?.let { Regex("^([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)").find(it.trim()) } ?: return null
            return of(m.groupValues[1].toDoubleOrNull(), m.groupValues[2].toDoubleOrNull())
        }
    }
}

data class Moment(
    val id: String,
    val experienceId: String,
    val time: PlaceTime,
    val body: String?,
    val mood: String?,
    val prompt: String?,
    val attachments: List<Attachment>,
    val place: MomentPlace? = null,
)

/** Dónde pasó un momento, puesto a mano. [name] es el del sitio en Maps, si lo traía. */
data class MomentPlace(val point: GeoPoint, val name: String? = null)

/** Lo que llega de la pantalla: un archivo ya copiado a la carpeta de medios de la app. */
data class NewAttachment(
    val relativePath: String,
    val kind: AttachmentKind,
    val mimeType: String? = null,
    val sizeBytes: Long? = null,
    val durationMs: Long? = null,
    val place: GeoPoint? = null,
)

data class CheckInConfig(
    val experienceId: String,
    val dailyCount: Int,
    val windowStartMinute: Int,
    val windowEndMinute: Int,
    val enabled: Boolean,
) {
    init {
        require(dailyCount in 1..3) { "Entre 1 y 3 avisos al día" }
        require(windowStartMinute in 0..1439 && windowEndMinute in 0..1439) { "Franja no válida" }
    }

    /** Duración de la franja; si el final es anterior al inicio, cruza la medianoche. */
    val windowMinutes: Int
        get() = ((windowEndMinute - windowStartMinute) + MINUTES_PER_DAY) % MINUTES_PER_DAY

    /**
     * Minutos desde medianoche, en hora local, de cada aviso. Las preguntas son de mañana, tarde
     * y noche, así que van al inicio, en el medio y al final de la franja: el aviso único es el
     * de la noche, y con dos se pregunta por la tarde y por la noche.
     */
    fun scheduleMinutes(): List<Int> = when (dailyCount) {
        1 -> listOf(windowMinutes)
        2 -> listOf(windowMinutes / 2, windowMinutes)
        else -> listOf(0, windowMinutes / 2, windowMinutes)
    }.map { (windowStartMinute + it) % MINUTES_PER_DAY }

    private companion object {
        const val MINUTES_PER_DAY = 1440
    }
}

enum class KeepsakeKind { VIDEO, ALBUM }

/** El vídeo o el álbum de una experiencia, ya generado. Se pueden crear en cualquier momento. */
data class Keepsake(
    val experienceId: String,
    val kind: KeepsakeKind,
    val relativePath: String,
    val momentsIncluded: Int,
    val createdAt: Instant,
)

class EmptyMomentException : IllegalArgumentException("Un momento necesita texto o algún archivo")
