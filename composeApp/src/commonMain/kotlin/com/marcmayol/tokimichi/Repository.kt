package com.marcmayol.tokimichi

import com.marcmayol.tokimichi.db.Attachment as AttachmentRow
import com.marcmayol.tokimichi.db.Moment as MomentRow
import com.marcmayol.tokimichi.db.Experience as ExperienceRow
import com.marcmayol.tokimichi.db.TokimichiDb
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Los archivos de la app. Cada plataforma pone su implementación; las rutas son relativas. */
interface MediaStore {
    fun listAll(): List<String>
    fun delete(relativePath: String)
}

@OptIn(ExperimentalUuidApi::class)
class Repository(
    private val db: TokimichiDb,
    private val media: MediaStore,
    private val clock: Clock = Clock.System,
    private val newId: () -> String = { Uuid.random().toString() },
) {
    fun experiences(): List<Experience> = db.experienceQueries.selectAll().executeAsList().map(::toExperience)

    fun activeExperiences(): List<Experience> = db.experienceQueries.selectActive().executeAsList().map(::toExperience)

    fun experience(id: String): Experience? = db.experienceQueries.selectById(id).executeAsOneOrNull()?.let(::toExperience)

    /** Ruta de la portada propia, o null si se usa la foto de partida. */
    fun coverPhoto(experience: Experience): String? =
        if (experience.placeTheme.isDestination) {
            null
        } else {
            db.attachmentQueries.selectFirstPhoto(experience.id).executeAsOneOrNull()
        }

    fun momentCount(experienceId: String): Int = db.momentQueries.countByExperience(experienceId).executeAsOne().toInt()

    fun startExperience(
        title: String,
        origin: String?,
        objective: String?,
        plannedEndAt: Instant?,
        zone: TimeZone,
        kind: ExperienceKind = ExperienceKind.TRIP,
        /** El día en que empieza. Hoy (o sin indicar) empieza ahora; otro día, a las 00:00 de ese día. */
        start: LocalDate? = null,
    ): Experience {
        val id = newId()
        val now = clock.now().toEpochMilliseconds()
        val today = clock.now().toLocalDateTime(zone).date
        val startedAt = if (start == null || start == today) now else start.atStartOfDayIn(zone).toEpochMilliseconds()
        db.experienceQueries.insert(
            id, title, kind.name, origin, objective, PlaceTheme.forExperience(kind, title).name,
            startedAt, zone.id, plannedEndAt?.toEpochMilliseconds(), now, now,
        )
        return toExperience(db.experienceQueries.selectById(id).executeAsOne())
    }

    fun completeExperience(id: String) {
        db.experienceQueries.complete(at = clock.now().toEpochMilliseconds(), id = id)
    }

    /**
     * El primer y el último día con momentos, en la zona de la experiencia. Al cambiar las fechas no se
     * pueden dejar fuera: el principio no pasa del primero ni el final baja del último.
     */
    fun momentDays(experience: Experience): Pair<LocalDate, LocalDate>? {
        val bounds = db.momentQueries.selectBounds(experience.id).executeAsOne()
        val zone = TimeZone.of(experience.startedTimeZone)
        val first = bounds.earliest ?: return null
        val last = bounds.latest ?: return null
        fun day(millis: Long) = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone).date
        return day(first) to day(last)
    }

    /**
     * Cambia el nombre y las fechas. [end] solo cuenta si ya está terminada; [plannedEnd], el último día
     * previsto, solo mientras sigue en curso (null = hasta que se finalice). Se guarda lo que se ve:
     * desde aquí el principio ya no depende de cuándo se creó, y los momentos siguen quedando dentro.
     */
    fun updateExperience(id: String, title: String, origin: String?, objective: String?, start: LocalDate, end: LocalDate?, plannedEnd: LocalDate? = null) {
        val name = title.trim()
        require(name.isNotEmpty()) { "La experiencia necesita un nombre" }
        val row = db.experienceQueries.selectById(id).executeAsOneOrNull() ?: return
        val shown = toExperience(row)
        val zone = TimeZone.of(row.started_tz)
        val bounds = db.momentQueries.selectBounds(id).executeAsOne()
        fun day(instant: Instant) = instant.toLocalDateTime(zone).date

        var startedAt = if (start == day(shown.startedAt)) {
            shown.startedAt.toEpochMilliseconds()
        } else {
            start.atStartOfDayIn(zone).toEpochMilliseconds()
        }
        bounds.earliest?.let { startedAt = minOf(startedAt, it) }
        val completedAt = shown.completedAt?.let { finished ->
            val chosen = if (end == null || end == day(finished)) {
                finished.toEpochMilliseconds()
            } else {
                end.atTime(23, 59).toInstant(zone).toEpochMilliseconds()
            }
            maxOf(chosen, startedAt, bounds.latest ?: chosen)
        }
        val plannedEndAt = if (shown.completedAt != null) {
            row.planned_end_at
        } else {
            plannedEnd?.let { maxOf(it, day(Instant.fromEpochMilliseconds(startedAt))).atTime(23, 59).toInstant(zone).toEpochMilliseconds() }
        }
        val kind = ExperienceKind.fromStored(row.kind)
        // El paisaje sigue al nombre: si pasa de «Viaje» a «Japón», que salga Japón.
        val theme = if (name == row.title) row.place_theme else PlaceTheme.forExperience(kind, name).name
        db.experienceQueries.update(
            title = name,
            origin = origin?.trim()?.ifEmpty { null }.takeIf { kind.hasOrigin },
            objective = objective?.trim()?.ifEmpty { null },
            placeTheme = theme,
            startedAt = startedAt,
            plannedEndAt = plannedEndAt,
            completedAt = completedAt,
            updatedAt = clock.now().toEpochMilliseconds(),
            id = id,
        )
    }

    /** Borra primero las filas; si el proceso muere aquí, [sweepOrphans] se lleva los archivos. */
    fun deleteExperience(id: String) {
        val paths = db.attachmentQueries.selectPathsByExperience(id).executeAsList() +
            db.keepsakeQueries.selectPathsByExperience(id).executeAsList()
        db.experienceQueries.deleteById(id)
        paths.forEach(media::delete)
    }

    fun moments(experienceId: String): List<Moment> {
        val attachments = db.attachmentQueries.selectByExperience(experienceId).executeAsList().groupBy { it.moment_id }
        return db.momentQueries.selectByExperience(experienceId).executeAsList().map { row ->
            toMoment(row, attachments[row.id].orEmpty())
        }
    }

    fun addMoment(
        experienceId: String,
        body: String?,
        mood: String?,
        prompt: String?,
        files: List<NewAttachment>,
        zone: TimeZone,
        at: PlaceTime? = null,
        place: MomentPlace? = null,
    ): String {
        val text = body?.trim()?.takeIf { it.isNotEmpty() }
        if (text == null && files.isEmpty() && place == null) throw EmptyMomentException()
        val id = newId()
        val now = clock.now()
        val time = at ?: PlaceTime.at(now, zone)
        val millis = now.toEpochMilliseconds()
        db.transaction {
            db.momentQueries.insert(
                id, experienceId, time.instant.toEpochMilliseconds(), time.timeZoneId, time.utcOffsetMinutes.toLong(),
                text, mood, prompt, millis, millis,
                place?.point?.latitude, place?.point?.longitude, place?.name,
            )
            files.forEachIndexed { index, file ->
                db.attachmentQueries.insert(
                    newId(), id, file.relativePath, file.kind.name, file.mimeType,
                    file.sizeBytes, file.durationMs, index.toLong(), millis,
                    file.place?.latitude, file.place?.longitude,
                )
            }
        }
        return id
    }

    /**
     * Guarda lo subido desde el dispositivo, cada grupo en su día y a su hora. Lo que no trae fecha, o
     * trae una imposible del futuro, queda en este instante. Devuelve cuántos archivos estaban así.
     */
    fun importMoments(experienceId: String, files: List<ImportedFile>, zone: TimeZone): Int {
        val now = clock.now()
        val fallback = PlaceTime.at(now, zone)
        var undated = 0
        val dated = files.map { file ->
            val time = file.time?.takeIf { it.instant <= now }
            if (time == null) undated++
            file.attachment to (time ?: fallback)
        }
        val kind = experience(experienceId)?.kind ?: ExperienceKind.OTHER
        db.transaction {
            groupForImport(dated, kind).forEach { (time, group) ->
                addMoment(experienceId, null, null, null, group, zone, time)
            }
        }
        return undated
    }

    fun moment(id: String): Moment? {
        val row = db.momentQueries.selectById(id).executeAsOneOrNull() ?: return null
        return toMoment(row, db.attachmentQueries.selectByMoment(id).executeAsList())
    }

    /**
     * Guarda los cambios de un momento: [files] es la lista completa que debe quedar. Los archivos
     * retirados solo se borran cuando la base de datos ya no los referencia.
     */
    fun updateMoment(id: String, body: String?, at: Instant, files: List<NewAttachment>, place: MomentPlace? = null) {
        val text = body?.trim()?.takeIf { it.isNotEmpty() }
        if (text == null && files.isEmpty() && place == null) throw EmptyMomentException()
        val before = db.attachmentQueries.selectPathsByMoment(id).executeAsList().toSet()
        val after = files.map { it.relativePath }.toSet()
        val removed = before - after
        val millis = clock.now().toEpochMilliseconds()
        db.transaction {
            db.momentQueries.update(text, at.toEpochMilliseconds(), millis, id)
            db.momentQueries.setPlace(place?.point?.latitude, place?.point?.longitude, place?.name, id)
            removed.forEach { db.attachmentQueries.deleteByPath(it) }
            files.forEachIndexed { index, file ->
                if (file.relativePath in before) {
                    db.attachmentQueries.setPosition(index.toLong(), file.relativePath)
                } else {
                    db.attachmentQueries.insert(
                        newId(), id, file.relativePath, file.kind.name, file.mimeType,
                        file.sizeBytes, file.durationMs, index.toLong(), millis,
                        file.place?.latitude, file.place?.longitude,
                    )
                }
            }
        }
        removed.forEach(media::delete)
    }

    fun closedDays(experienceId: String): Set<LocalDate> =
        db.dayCloseQueries.selectByExperience(experienceId).executeAsList().map(LocalDate::parse).toSet()

    fun closeDay(experienceId: String, day: LocalDate) {
        db.dayCloseQueries.close(experienceId, day.toString(), clock.now().toEpochMilliseconds())
    }

    fun reopenDay(experienceId: String, day: LocalDate) {
        db.dayCloseQueries.reopen(experienceId, day.toString())
    }

    /** Un archivo de un borrador que se ha quitado antes de guardar el momento. */
    fun discardFile(relativePath: String) = media.delete(relativePath)

    fun deleteMoment(id: String) {
        val paths = db.attachmentQueries.selectPathsByMoment(id).executeAsList()
        db.momentQueries.deleteById(id)
        paths.forEach(media::delete)
    }

    fun checkIn(experienceId: String): CheckInConfig? =
        db.checkInQueries.selectByExperience(experienceId).executeAsOneOrNull()?.let {
            CheckInConfig(
                it.experience_id,
                it.daily_count.toInt(),
                it.window_start_minute.toInt(),
                it.window_end_minute.toInt(),
                it.enabled == 1L,
            )
        }

    fun saveCheckIn(config: CheckInConfig) {
        db.checkInQueries.upsert(
            config.experienceId,
            config.dailyCount.toLong(),
            config.windowStartMinute.toLong(),
            config.windowEndMinute.toLong(),
            if (config.enabled) 1L else 0L,
        )
    }

    fun keepsakes(experienceId: String): List<Keepsake> =
        db.keepsakeQueries.selectByExperience(experienceId).executeAsList().map {
            Keepsake(
                it.experience_id,
                KeepsakeKind.valueOf(it.kind),
                it.relative_path,
                it.moments_included.toInt(),
                Instant.fromEpochMilliseconds(it.created_at),
            )
        }

    /** Guarda un vídeo o álbum recién generado. Si ya había uno, sustituye su archivo. */
    fun saveKeepsake(experienceId: String, kind: KeepsakeKind, relativePath: String) {
        val previous = db.keepsakeQueries.selectPath(experienceId, kind.name).executeAsOneOrNull()
        db.keepsakeQueries.upsert(
            experienceId, kind.name, relativePath,
            momentCount(experienceId).toLong(), clock.now().toEpochMilliseconds(),
        )
        if (previous != null && previous != relativePath) media.delete(previous)
    }

    /**
     * Borra los archivos que ninguna fila referencia. Se llama al arrancar, antes de que la
     * interfaz pueda empezar a copiar archivos nuevos: así nunca toca uno a medio guardar.
     */
    fun sweepOrphans(): List<String> {
        val known = (db.attachmentQueries.selectAllPaths().executeAsList() +
            db.keepsakeQueries.selectAllPaths().executeAsList()).toSet()
        val orphans = media.listAll().filterNot(known::contains)
        orphans.forEach(media::delete)
        return orphans
    }

    /** Todo en un formato abierto, legible sin la app. Los archivos van aparte, en media/. */
    /** Las rutas de todas las fotos de todas las experiencias: la copia en Drive las pasa a WebP. */
    fun photoPaths(): Set<String> = experiences()
        .flatMap { moments(it.id) }
        .flatMap { it.attachments }
        .filter { it.kind == AttachmentKind.PHOTO }
        .mapTo(mutableSetOf()) { it.relativePath }

    /**
     * Todo en JSON, con las rutas de los archivos dentro de la copia. [fileName] cambia el nombre con que
     * va cada archivo (la copia en Drive guarda las fotos en WebP). Sin [exportedAt] no lleva la hora de
     * exportación: así dos llamadas sin cambios dan el mismo texto y se sabe si hace falta otra copia.
     */
    fun exportJson(
        exportedAt: Instant? = clock.now(),
        fileName: (Attachment) -> String = { it.relativePath },
    ): String = buildJsonObject {
        put("app", "Tokimichi")
        put("formato", 1)
        if (exportedAt != null) put("exportado", exportedAt.toString())
        put("experiencias", buildJsonArray {
            experiences().forEach { experience ->
                add(buildJsonObject {
                    put("id", experience.id)
                    put("titulo", experience.title)
                    put("tipo", experience.kind.name)
                    put("origen", experience.origin)
                    put("objetivo", experience.objective)
                    put("inicio", experience.startedAt.toString())
                    put("zona_horaria", experience.startedTimeZone)
                    put("fin", experience.completedAt?.toString())
                    put("estado", experience.status.name)
                    put("momentos", buildJsonArray {
                        moments(experience.id).forEach { m ->
                            add(buildJsonObject {
                                put("id", m.id)
                                put("instante", m.time.instant.toString())
                                put("zona_horaria", m.time.timeZoneId)
                                put("desfase_minutos", m.time.utcOffsetMinutes)
                                put("hora_local", m.time.local.toString())
                                put("texto", m.body)
                                put("pregunta", m.prompt)
                                m.place?.let {
                                    put("latitud", it.point.latitude)
                                    put("longitud", it.point.longitude)
                                    put("sitio", it.name)
                                }
                                put("archivos", buildJsonArray {
                                    m.attachments.forEach { a ->
                                        add(buildJsonObject {
                                            put("ruta", "media/" + fileName(a))
                                            put("tipo", a.kind.name)
                                            put("mime", a.mimeType)
                                            put("duracion_ms", a.durationMs)
                                            a.place?.let {
                                                put("latitud", it.latitude)
                                                put("longitud", it.longitude)
                                            }
                                        })
                                    }
                                })
                            })
                        }
                    })
                })
            }
        })
    }.toString()

    /**
     * Se puede crear una experiencia cuando ya ha pasado, así que el principio y el final salen también
     * de sus momentos. Se calcula al leer, sin guardarlo: borrar una foto antigua subida por error
     * devuelve la experiencia a sus fechas.
     */
    private fun toExperience(row: ExperienceRow): Experience {
        val bounds = db.momentQueries.selectBounds(row.id).executeAsOne()
        val earliest = bounds.earliest
        val latest = bounds.latest
        val completed = row.completed_at?.let { pressed ->
            when {
                latest == null -> pressed
                // Creada después de vivirla: terminó con su último momento, no al pulsar Finalizar.
                latest < row.started_at -> latest
                else -> maxOf(pressed, latest)
            }
        }
        return Experience(
            id = row.id,
            title = row.title,
            kind = ExperienceKind.fromStored(row.kind),
            origin = row.origin,
            objective = row.objective,
            placeTheme = PlaceTheme.fromStored(row.place_theme),
            startedAt = Instant.fromEpochMilliseconds(minOf(row.started_at, earliest ?: row.started_at)),
            startedTimeZone = row.started_tz,
            plannedEndAt = row.planned_end_at?.let(Instant::fromEpochMilliseconds),
            completedAt = completed?.let(Instant::fromEpochMilliseconds),
            status = ExperienceStatus.valueOf(row.status),
        )
    }

    private fun toMoment(row: MomentRow, attachments: List<AttachmentRow>) = Moment(
        id = row.id,
        experienceId = row.experience_id,
        time = PlaceTime(
            Instant.fromEpochMilliseconds(row.taken_at),
            row.time_zone,
            row.utc_offset_minutes.toInt(),
        ),
        body = row.body,
        mood = row.mood,
        prompt = row.prompt,
        place = GeoPoint.of(row.place_latitude, row.place_longitude)?.let { MomentPlace(it, row.place_name) },
        attachments = attachments.map {
            Attachment(
                it.id, it.relative_path, AttachmentKind.valueOf(it.kind),
                it.mime_type, it.size_bytes, it.duration_ms,
                GeoPoint.of(it.latitude, it.longitude),
            )
        },
    )
}
