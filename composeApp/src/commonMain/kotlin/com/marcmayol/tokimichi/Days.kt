package com.marcmayol.tokimichi

import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime

/** Todos los textos en un sitio, para poder traducirlos sin tocar las pantallas. */
object T {
    const val yourExperiences = "Tus experiencias"
    const val inProgress = "En curso"
    const val finished = "Terminadas"
    const val newExperience = "Nueva experiencia"
    const val back = "Atrás"
    const val close = "Cerrar"
    const val addMoment = "Añadir un momento"
    const val finishExperience = "Finalizar"
    const val createMovie = "Crea tu película"
    const val createAlbum = "Crea tu álbum"
    const val comingSoon = "Esto aún no está disponible."
    const val noExperiences = "Aún no has guardado ninguna experiencia. ¿Empezamos?"
    const val kindQuestion = "¿Qué vas a vivir?"
    const val whereFrom = "¿Desde dónde sales?"
    const val goal = "¿Qué te gustaría vivir?"
    const val optional = "Opcional"
    const val startExperience = "Empezar"
    const val momentQuestion = "¿Qué ha pasado?"
    const val momentHint = "Cuéntalo como te salga"
    const val takePhoto = "Foto"
    const val recordVideo = "Vídeo"
    const val recordVoice = "Voz"
    const val fromGallery = "Elegir de la galería"
    const val importVisual = "Subir fotos y vídeos"
    const val importAudio = "Subir audios"
    fun importing(done: Int, total: Int) = "Copiando $done de $total…"
    fun imported(added: Int, failed: Int, undated: Int): String = buildString {
        when {
            added == 1 -> append("1 archivo añadido en su día.")
            added > 1 -> append("$added archivos añadidos, cada uno en su día.")
        }
        if (undated == 1) append(" Uno no tenía fecha y ha quedado en hoy.")
        if (undated > 1) append(" $undated no tenían fecha y han quedado en hoy.")
        if (failed == 1) append(" Uno no se ha podido copiar.")
        if (failed > 1) append(" $failed no se han podido copiar.")
    }.trim()
    const val recording = "Grabando tu voz"
    const val recordingPaused = "Grabación en pausa"
    const val pause = "Pausar"
    const val resume = "Seguir grabando"
    const val finishRecording = "Terminar y guardar"
    const val discard = "Descartar"
    const val voiceNote = "Reproducir tu voz"
    const val videoNote = "Reproducir tu vídeo"
    const val photoLabel = "Foto"
    const val needMicrophone = "Para grabar tu voz, permite el micrófono en los ajustes."
    const val remove = "Quitar"
    const val checkInsTitle = "¿Cuántas veces al día te preguntamos?"
    const val none = "Ninguna"
    const val from = "Desde las"
    const val until = "hasta las"
    const val backup = "Guardar una copia"
    const val backupDone = "Copia guardada."
    const val backupFailed = "No se pudo guardar la copia."
    fun checkForUpdates(version: String) = "Buscar actualizaciones (v$version)"
    const val checkingUpdates = "Buscando…"
    const val upToDate = "Tienes la última versión."
    fun updateAvailable(version: String) = "Tokimichi $version ya está aquí"
    const val updateNow = "Actualizar"
    fun updateDownloading(percent: Int) = "Descargando… $percent %"
    const val updateVerifying = "Comprobando el archivo…"
    const val updatePermission = "Deja que Tokimichi instale apps y vuelve aquí."
    const val updateInstalling = "Instalando. Tokimichi se reiniciará."
    const val updateNoConnection = "Sin conexión."
    const val updateNoInfo = "No se pudo leer la información de la versión."
    const val updateNoDownload = "No se pudo descargar la actualización."
    const val updateBadFile = "El archivo descargado no era válido y se ha borrado."
    const val updateNoInstall = "No se pudo instalar."
    const val settings = "Ajustes"
    const val updatesTitle = "Actualizaciones"
    const val updatesManual = "Esta versión no se actualiza sola."
    const val themeTitle = "Tema"
    const val themeSystem = "Automático"
    const val themeLight = "Claro"
    const val themeDark = "Oscuro"
    const val themeHint = "Automático sigue el modo claro u oscuro del teléfono."
    const val edit = "Editar"
    const val editMoment = "Editar el momento"
    const val deleteMoment = "Borrar este momento"
    const val confirmDelete = "¿Borrar este momento?"
    const val confirmDeleteBody = "Se borrarán también sus fotos, vídeos y audios. No se puede deshacer."
    const val delete = "Borrar"
    const val cancel = "Cancelar"
    fun experienceOptions(title: String) = "Opciones de $title"
    const val editExperience = "Editar la experiencia"
    const val startsOn = "Empieza el"
    const val endsOn = "Termina el"
    const val previousDay = "Un día antes"
    const val nextDay = "Un día después"
    const val daysWithMoments = "Los días que ya tienen momentos se quedan dentro."
    fun confirmDeleteExperience(title: String) = "¿Borrar «$title»?"
    const val confirmDeleteExperienceBody = "Se borrarán todos sus momentos, con sus fotos, vídeos y audios. No se puede deshacer."
    const val experienceDeleted = "Experiencia borrada."
    const val time = "Hora"
    const val addToDay = "Añadir a este día"
    const val addMore = "Añadir algo más"
    const val finishDay = "Finalizar día"
    const val dayFinished = "Día terminado"
    const val reopenToday = "Reabrir hoy"
    const val dayFinishedMessage = "Día guardado. Hoy no te preguntamos más."
    const val durationQuestion = "¿Cuánto dura?"
    const val onlyToday = "Solo hoy"
    const val untilFinished = "Hasta que lo finalice"
    const val checkInsSummaryNone = "Avisos: ninguno"
    const val checkInsTitleOnce = "¿Cuántas veces te preguntamos?"
    fun checkInsSummary(n: Int, singleDay: Boolean) = if (singleDay) "Avisos: $n" else "Avisos: $n al día"
    const val video = "Vídeo"
    const val save = "Guardar"
    const val noMoments = "Aún no hay nada guardado."
    const val today = "Hoy"
    const val yesterday = "Ayer"
    const val confirmFinish = "¿Finalizar esta experiencia?"
    const val confirmFinishBody = "Podrás seguir viendo todo lo que has guardado."
    const val keepGoing = "Seguir"

    fun day(n: Int) = "Día $n"
    fun date(date: LocalDate) = "${date.dayOfMonth} de ${months[date.monthNumber - 1].lowercase()}"
    fun dateWithYear(date: LocalDate) = "${date(date)} de ${date.year}"
    fun moments(n: Int) = if (n == 1) "1 momento" else "$n momentos"
    fun days(n: Int) = if (n == 1) "1 día" else "$n días"

    fun kind(kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP -> "Viaje"
        ExperienceKind.EXCURSION -> "Excursión"
        ExperienceKind.GETAWAY -> "Escapada"
        ExperienceKind.BIRTHDAY -> "Cumpleaños"
        ExperienceKind.PARTY -> "Fiesta"
        ExperienceKind.MEETUP -> "Quedada"
        ExperienceKind.OTHER -> "Otra cosa"
    }

    fun titleLabel(kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP, ExperienceKind.EXCURSION -> "¿A dónde vas?"
        ExperienceKind.GETAWAY -> "¿A dónde te escapas?"
        ExperienceKind.BIRTHDAY -> "¿De quién es el cumpleaños?"
        ExperienceKind.PARTY -> "¿Qué se celebra?"
        ExperienceKind.MEETUP -> "¿Con quién quedas?"
        ExperienceKind.OTHER -> "¿Cómo lo llamamos?"
    }

    fun titleHint(kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP -> "Japón, Madrid, Nueva York…"
        ExperienceKind.EXCURSION -> "La montaña, una cala, un pueblo…"
        ExperienceKind.GETAWAY -> "Un fin de semana en Lisboa…"
        ExperienceKind.BIRTHDAY -> "El mío, el de Ana…"
        ExperienceKind.PARTY -> "Nochevieja, una boda, San Juan…"
        ExperienceKind.MEETUP -> "Los amigos de siempre…"
        ExperienceKind.OTHER -> "Mi primer concierto…"
    }

    fun dayOf(n: Int, kind: ExperienceKind) = when (kind) {
        ExperienceKind.TRIP -> "Día $n de tu viaje"
        ExperienceKind.GETAWAY -> "Día $n de tu escapada"
        else -> "Día $n"
    }
    fun finishedSummary(month: String, days: Int, moments: Int) =
        "$month, ${days(days)}, ${moments(moments)}"

    val months = listOf(
        "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio", "Julio",
        "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
    )
}

/** Qué día es ahora. Calcularlo cuando se usa: la app puede pasar la noche abierta. */
fun currentDay(now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): LocalDate =
    PlaceTime.at(now, zone).local.date

/** El final del día de hoy: la fecha prevista de un evento de «solo hoy». */
fun endOfDay(now: Instant = Clock.System.now(), zone: TimeZone = TimeZone.currentSystemDefault()): Instant =
    currentDay(now, zone).atTime(23, 59).toInstant(zone)

private fun Experience.dateOf(instant: Instant): LocalDate =
    instant.toLocalDateTime(TimeZone.of(startedTimeZone)).date

fun Experience.startDate(): LocalDate = dateOf(startedAt)

/** El último día, si ya ha terminado. */
fun Experience.endDate(): LocalDate? = completedAt?.let { dateOf(it) }

/** El último día previsto: un evento de «solo hoy» deja de avisar pasado ese día. Sin él, hasta que se finalice. */
fun Experience.plannedLastDay(): LocalDate? = plannedEndAt?.let { dateOf(it) }

/** En qué día de la experiencia cae una fecha: el primero es el 1. */
fun Experience.dayNumber(date: LocalDate): Int = date.toEpochDays() - startDate().toEpochDays() + 1

/** Días que lleva, o que duró, la experiencia. */
fun Experience.durationDays(now: Instant = Clock.System.now()): Int {
    val end = completedAt ?: now
    return (dateOf(end).toEpochDays() - startDate().toEpochDays() + 1).coerceAtLeast(1)
}

/** Lo que dura un rato se presenta por lo que es; lo de varios días, por el día en el que vas. */
fun Experience.progress(): String = if (kind.continuous) T.kind(kind) else T.dayOf(durationDays(), kind)

fun Experience.startMonth(): String = T.months[startDate().monthNumber - 1]

data class ExperienceDay(val date: LocalDate, val moments: List<Moment>)

/**
 * Agrupa por la fecha que marcaba el reloj donde estabas, del día más reciente al más antiguo.
 * Dentro de cada día, en orden de reloj: la línea de tiempo baja de la mañana a la noche.
 * Un evento es un solo bloque, dure lo que dure: no respeta el horario de 24 horas.
 */
fun groupByDay(moments: List<Moment>, kind: ExperienceKind = ExperienceKind.TRIP): List<ExperienceDay> {
    val sorted = moments.sortedBy { it.time.instant }
    if (kind.continuous) {
        return if (sorted.isEmpty()) emptyList() else listOf(ExperienceDay(sorted.first().time.local.date, sorted))
    }
    return sorted.groupBy { it.time.local.date }
        .map { (date, list) -> ExperienceDay(date, list) }
        .sortedByDescending { it.date }
}

fun Experience.dayLabel(date: LocalDate, today: LocalDate): String = when {
    kind.continuous -> if (date == today) T.today else T.date(date)
    status == ExperienceStatus.COMPLETED -> T.day(dayNumber(date))
    date == today -> T.today
    date.toEpochDays() == today.toEpochDays() - 1 -> T.yesterday
    else -> T.day(dayNumber(date))
}

fun PlaceTime.clock(): String {
    val t = local.time
    return "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}
