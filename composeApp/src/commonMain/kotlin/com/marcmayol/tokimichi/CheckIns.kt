package com.marcmayol.tokimichi

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Las preguntas de los avisos. Se guarda la pregunta con la respuesta, no su número. */
val CHECK_IN_PROMPTS = listOf(
    "¿Qué te gustaría vivir hoy?",
    "¿Cuál ha sido el mejor momento hasta ahora?",
    "¿Cómo te sientes hoy?",
)

const val DEFAULT_WINDOW_START = 9 * 60
const val DEFAULT_WINDOW_END = 22 * 60

/** Con un solo aviso se pregunta por la noche; con dos, tarde y noche; con tres, las tres. */
fun promptIndex(slot: Int, dailyCount: Int): Int = slot + (CHECK_IN_PROMPTS.size - dailyCount)

data class NextCheckIn(val experienceId: String, val at: Instant, val prompt: Int)

/**
 * El siguiente aviso de una experiencia, en la hora local de donde estés ahora. Por eso hay que
 * recalcularlo si cambia la zona horaria: las 21:00 de Tokio no son las 21:00 de Madrid.
 */
fun CheckInConfig.next(now: Instant, zone: TimeZone, closedDays: Set<LocalDate> = emptySet(), lastDay: LocalDate? = null): NextCheckIn? {
    if (!enabled) return null
    val today = now.toLocalDateTime(zone).date
    val slots = scheduleMinutes()
    return listOf(today, today.plus(DatePeriod(days = 1)), today.plus(DatePeriod(days = 2)))
        .filterNot { it in closedDays || (lastDay != null && it > lastDay) }
        .flatMap { date ->
            slots.mapIndexed { slot, minute ->
                NextCheckIn(
                    experienceId,
                    LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, minute / 60, minute % 60).toInstant(zone),
                    promptIndex(slot, dailyCount),
                )
            }
        }
        .filter { it.at > now }
        .minByOrNull { it.at }
}

/** El siguiente aviso entre todas las experiencias en curso. */
fun Repository.nextCheckIn(now: Instant, zone: TimeZone): NextCheckIn? =
    activeExperiences().mapNotNull { e ->
        checkIn(e.id)?.next(now, zone, closedDays(e.id), e.plannedLastDay())
    }.minByOrNull { it.at }
