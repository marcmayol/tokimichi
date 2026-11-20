package com.marcmayol.tokimichi

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.marcmayol.tokimichi.db.TokimichiDb
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import java.util.Properties
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeMedia(vararg files: String) : MediaStore {
    val files = files.toMutableSet()
    override fun listAll() = files.toList()
    override fun delete(relativePath: String) { files.remove(relativePath) }
}

private class FixedClock(val at: Instant) : Clock {
    override fun now() = at
}

class RepositoryTest {
    private val tokyo = TimeZone.of("Asia/Tokyo")
    private val madrid = TimeZone.of("Europe/Madrid")
    private val noonUtc = Instant.parse("2026-11-20T12:00:00Z")

    private fun repo(media: FakeMedia = FakeMedia()): Repository {
        val driver = JdbcSqliteDriver(
            JdbcSqliteDriver.IN_MEMORY,
            Properties().apply { put("foreign_keys", "true") },
        )
        TokimichiDb.Schema.create(driver)
        return Repository(TokimichiDb(driver), media, FixedClock(noonUtc))
    }

    private fun Repository.japan() = startExperience("Japón", "Palma", "Caminar sin prisa", null, tokyo)

    @Test
    fun elMomentoGuardaSuSitioYSePuedeCambiarOQuitar() {
        val repo = repo()
        val japan = repo.japan()
        val kyoto = MomentPlace(GeoPoint(35.0116, 135.7681), "Kioto")
        val id = repo.addMoment(japan.id, null, null, null, emptyList(), tokyo, place = kyoto)
        assertEquals(kyoto, repo.moment(id)?.place)
        assertTrue("\"sitio\":\"Kioto\"" in repo.exportJson())
        val at = repo.moment(id)!!.time.instant
        repo.updateMoment(id, "Templos", at, emptyList(), MomentPlace(GeoPoint(34.9671, 135.7727)))
        assertEquals(MomentPlace(GeoPoint(34.9671, 135.7727)), repo.moment(id)?.place)
        repo.updateMoment(id, "Templos", at, emptyList(), null)
        assertEquals(null, repo.moment(id)?.place)
    }

    @Test
    fun laExperienciaGuardaSuTipoYLoExporta() {
        val repo = repo()
        val party = repo.startExperience("Nochevieja", null, null, null, madrid, ExperienceKind.PARTY)
        assertEquals(ExperienceKind.PARTY, repo.experience(party.id)?.kind)
        assertEquals(ExperienceKind.TRIP, repo.japan().kind)
        assertTrue("\"tipo\":\"PARTY\"" in repo.exportJson())
    }

    @Test
    fun unEventoDeSoloHoyDejaDePreguntarAlDiaSiguiente() {
        val repo = repo()
        val party = repo.startExperience("Nochevieja", null, null, endOfDay(noonUtc, madrid), madrid, ExperienceKind.PARTY)
        repo.saveCheckIn(CheckInConfig(party.id, 1, DEFAULT_WINDOW_START, DEFAULT_WINDOW_END, true))
        assertEquals(party.id, repo.nextCheckIn(noonUtc, madrid)?.experienceId)
        // Pasadas las 22:00 de ese día ya no queda ningún aviso.
        assertEquals(null, repo.nextCheckIn(Instant.parse("2026-11-20T22:00:00Z"), madrid))
    }

    @Test
    fun unaExperienciaPreparadaParaOtroDiaNoPreguntaAntesDeEmpezar() {
        val repo = repo()
        // Hoy es el 20 en Madrid; el viaje empieza el 27 y termina el 29.
        val trip = repo.startExperience(
            "Japón", "Palma", null, LocalDate.parse("2026-11-29").atTime(23, 59).toInstant(madrid), madrid,
            ExperienceKind.TRIP, LocalDate.parse("2026-11-27"),
        )
        val stored = repo.experience(trip.id)!!
        assertEquals("2026-11-27", stored.startDate().toString())
        assertEquals("2026-11-29", stored.plannedLastDay().toString())
        assertTrue(stored.notStartedYet(LocalDate.parse("2026-11-20")))
        assertTrue(!stored.notStartedYet(LocalDate.parse("2026-11-27")))
        repo.saveCheckIn(CheckInConfig(trip.id, 1, DEFAULT_WINDOW_START, DEFAULT_WINDOW_END, true))
        // Aunque falte una semana, el aviso queda puesto: el del primer día a las 22:00.
        assertEquals(Instant.parse("2026-11-27T21:00:00Z"), repo.nextCheckIn(noonUtc, madrid)?.at)
        // Pasado el último día previsto ya no pregunta.
        assertNull(repo.nextCheckIn(Instant.parse("2026-11-29T22:00:00Z"), madrid))
    }

    @Test
    fun empezarHoyEmpiezaAhora() {
        val repo = repo()
        val today = repo.startExperience("Cena", null, null, null, madrid, ExperienceKind.MEETUP, LocalDate.parse("2026-11-20"))
        assertEquals(noonUtc, repo.experience(today.id)?.startedAt)
    }

    @Test
    fun editarCambiaElFinalPrevistoMientrasSigueEnCurso() {
        val repo = repo()
        val trip = repo.startExperience("Japón", "Palma", null, null, madrid)
        assertNull(repo.experience(trip.id)?.plannedLastDay())
        repo.updateExperience(trip.id, "Japón", "Palma", null, LocalDate.parse("2026-11-21"), null, LocalDate.parse("2026-11-30"))
        val edited = repo.experience(trip.id)!!
        assertEquals("2026-11-21", edited.startDate().toString())
        assertEquals("2026-11-30", edited.plannedLastDay().toString())
        // Un final previsto anterior al principio se queda en el principio.
        repo.updateExperience(trip.id, "Japón", "Palma", null, LocalDate.parse("2026-11-25"), null, LocalDate.parse("2026-11-22"))
        assertEquals("2026-11-25", repo.experience(trip.id)?.plannedLastDay().toString())
        // Y se puede volver a «hasta que lo finalice».
        repo.updateExperience(trip.id, "Japón", "Palma", null, LocalDate.parse("2026-11-25"), null, null)
        assertNull(repo.experience(trip.id)?.plannedLastDay())
    }

    @Test
    fun unEventoHastaFinalizarSiguePreguntandoHastaQueSeFinaliza() {
        val repo = repo()
        val festival = repo.startExperience("Festival", null, null, null, madrid, ExperienceKind.PARTY)
        repo.saveCheckIn(CheckInConfig(festival.id, 1, DEFAULT_WINDOW_START, DEFAULT_WINDOW_END, true))
        assertEquals(festival.id, repo.nextCheckIn(Instant.parse("2026-11-20T22:00:00Z"), madrid)?.experienceId)
        repo.completeExperience(festival.id)
        assertEquals(null, repo.nextCheckIn(Instant.parse("2026-11-20T22:00:00Z"), madrid))
    }

    @Test
    fun loQueDuraVariosDiasSiguePreguntando() {
        val repo = repo()
        val trip = repo.japan()
        repo.saveCheckIn(CheckInConfig(trip.id, 1, DEFAULT_WINDOW_START, DEFAULT_WINDOW_END, true))
        assertEquals(trip.id, repo.nextCheckIn(Instant.parse("2026-11-20T22:00:00Z"), madrid)?.experienceId)
    }

    private fun photo(path: String, time: String?, zone: TimeZone = madrid) = ImportedFile(
        NewAttachment(path, AttachmentKind.PHOTO),
        time?.let { PlaceTime.at(Instant.parse(it), zone) },
    )

    @Test
    fun cadaArchivoSubidoVaASuDiaYLoCercanoVaJunto() {
        val repo = repo()
        val trip = repo.japan()
        val undated = repo.importMoments(
            trip.id,
            listOf(
                photo("c.jpg", "2026-11-18T18:00:00Z"),
                photo("a.jpg", "2026-11-17T10:00:00Z"),
                photo("b.jpg", "2026-11-17T10:20:00Z"),
            ),
            madrid,
        )
        assertEquals(0, undated)
        val days = groupByDay(repo.moments(trip.id))
        assertEquals(2, days.size)
        assertEquals(listOf("a.jpg", "b.jpg"), days[1].moments.single().attachments.map { it.relativePath })
        assertEquals(listOf("c.jpg"), days[0].moments.single().attachments.map { it.relativePath })
    }

    @Test
    fun enUnViajeElDiaCambiaAMedianoche() {
        fun moment(at: String) = NewAttachment(at, AttachmentKind.PHOTO) to PlaceTime.at(Instant.parse(at), madrid)
        // 23:50 y 00:10 en Madrid: dos días del viaje, dos momentos.
        assertEquals(2, groupForImport(listOf(moment("2026-11-17T22:50:00Z"), moment("2026-11-17T23:10:00Z")), ExperienceKind.TRIP).size)
        // Un evento sigue corriendo, sea la hora que sea.
        assertEquals(1, groupForImport(listOf(moment("2026-11-17T22:50:00Z"), moment("2026-11-17T23:10:00Z")), ExperienceKind.PARTY).size)

        // Algo a las 00:30 ya es del día siguiente.
        val repo = repo()
        val trip = repo.japan()
        repo.importMoments(trip.id, listOf(photo("a.jpg", "2026-11-17T22:50:00Z"), photo("b.jpg", "2026-11-17T23:30:00Z")), madrid)
        assertEquals(listOf("2026-11-18", "2026-11-17"), groupByDay(repo.moments(trip.id)).map { it.date.toString() })
    }

    @Test
    fun unEventoEsUnSoloBloqueAunqueDureVariosDias() {
        val repo = repo()
        listOf(ExperienceKind.PARTY, ExperienceKind.OTHER).forEach { kind ->
            val event = repo.startExperience("San Juan", null, null, null, madrid, kind)
            repo.importMoments(event.id, listOf(photo("${kind}_a.jpg", "2026-11-17T21:00:00Z"), photo("${kind}_b.jpg", "2026-11-20T02:00:00Z")), madrid)
            val days = groupByDay(repo.moments(event.id), kind)
            assertEquals(2, days.single().moments.size)
            assertEquals("2026-11-17", days.single().date.toString())
            assertEquals("17 de noviembre", T.date(days.single().date))
        }
    }

    @Test
    fun elDiaSeCalculaConLaHoraDeAhora() {
        assertEquals("2026-11-20", currentDay(Instant.parse("2026-11-20T22:50:00Z"), madrid).toString())
        assertEquals("2026-11-21", currentDay(Instant.parse("2026-11-20T23:10:00Z"), madrid).toString())
    }

    @Test
    fun loSinFechaOConFechaFuturaQuedaEnHoyYSeCuenta() {
        val repo = repo()
        val trip = repo.japan()
        val undated = repo.importMoments(trip.id, listOf(photo("a.jpg", null), photo("b.jpg", "2030-01-01T10:00:00Z")), madrid)
        assertEquals(2, undated)
        assertEquals(noonUtc, repo.moments(trip.id).single().time.instant)
    }

    @Test
    fun crearlaDespuesDeVivirlaLaFechaPorSusMomentosYBorrarDevuelveLaFecha() {
        val repo = repo()
        val birthday = repo.startExperience("Ana", null, null, null, madrid, ExperienceKind.BIRTHDAY)
        repo.importMoments(birthday.id, listOf(photo("a.jpg", "2026-11-14T19:00:00Z")), madrid)
        assertEquals(Instant.parse("2026-11-14T19:00:00Z"), repo.experience(birthday.id)?.startedAt)

        repo.completeExperience(birthday.id)
        assertEquals(1, repo.experience(birthday.id)?.durationDays())

        repo.deleteMoment(repo.moments(birthday.id).single().id)
        assertEquals(noonUtc, repo.experience(birthday.id)?.startedAt)
    }

    @Test
    fun editarCambiaNombreYDiasSinDejarFueraLosMomentos() {
        val repo = repo()
        val trip = repo.startExperience("Viaje", "Palma", null, null, madrid)
        repo.importMoments(trip.id, listOf(photo("a.jpg", "2026-11-17T10:00:00Z"), photo("b.jpg", "2026-11-18T10:00:00Z")), madrid)
        repo.completeExperience(trip.id)
        assertEquals(LocalDate.parse("2026-11-17") to LocalDate.parse("2026-11-18"), repo.momentDays(repo.experience(trip.id)!!))

        repo.updateExperience(trip.id, " Japón ", "", "Comer ramen", LocalDate.parse("2026-11-15"), LocalDate.parse("2026-11-22"))
        val edited = repo.experience(trip.id)!!
        assertEquals("Japón", edited.title)
        assertEquals(PlaceTheme.JAPAN, edited.placeTheme)
        assertNull(edited.origin)
        assertEquals("2026-11-15", edited.startDate().toString())
        assertEquals(8, edited.durationDays())

        // Un principio posterior al primer momento, o un final anterior al último, se queda en ellos.
        repo.updateExperience(trip.id, "Japón", null, null, LocalDate.parse("2026-11-18"), LocalDate.parse("2026-11-17"))
        val clamped = repo.experience(trip.id)!!
        assertEquals("2026-11-17", clamped.startDate().toString())
        assertEquals(2, clamped.durationDays())
        assertEquals(2, repo.moments(trip.id).size)
    }

    @Test
    fun editarUnaCreadaDespuesDeVivirlaRespetaElFinalElegido() {
        val repo = repo()
        val trip = repo.japan()
        repo.importMoments(trip.id, listOf(photo("a.jpg", "2026-11-10T10:00:00Z")), madrid)
        repo.completeExperience(trip.id)
        // Creada el 20 con fotos del 10: terminó con su última foto.
        assertEquals(1, repo.experience(trip.id)?.durationDays())
        repo.updateExperience(trip.id, "Japón", null, null, LocalDate.parse("2026-11-10"), LocalDate.parse("2026-11-12"))
        assertEquals(3, repo.experience(trip.id)?.durationDays())
    }

    @Test
    fun lasFechasDeLaCamaraRespetanElRelojDeAlli() {
        val withOffset = exifTime("2026:03:10 20:15:00", "+09:00", madrid)
        assertEquals("20:15", withOffset?.clock())
        assertEquals(540, withOffset?.utcOffsetMinutes)
        assertEquals(Instant.parse("2026-03-10T11:15:00Z"), withOffset?.instant)
        assertEquals("20:15", exifTime("2026:03:10 20:15:00", null, madrid)?.clock())
        assertNull(exifTime("0000:00:00 00:00:00", null, madrid))
        assertNull(exifTime("", null, madrid))
        assertEquals(Instant.parse("2026-03-10T11:15:00Z"), videoTime("20260310T111500.000Z", madrid)?.instant)
        assertNull(videoTime("19040101T000000.000Z", madrid))
    }

    @Test
    fun cadaTipoEmpiezaConSuFoto() {
        val repo = repo()
        assertEquals(PlaceTheme.BIRTHDAY, repo.startExperience("Cumple en Madrid", null, null, null, madrid, ExperienceKind.BIRTHDAY).placeTheme)
        assertEquals(PlaceTheme.GETAWAY, repo.startExperience("Sóller", null, null, null, madrid, ExperienceKind.GETAWAY).placeTheme)
        assertEquals(PlaceTheme.MADRID, repo.startExperience("Madrid", null, null, null, madrid, ExperienceKind.GETAWAY).placeTheme)
        assertEquals(PlaceTheme.GENERIC, repo.startExperience("Concierto", null, null, null, madrid, ExperienceKind.OTHER).placeTheme)
    }

    @Test
    fun laPrimeraFotoPropiaEsLaPortadaSalvoEnUnDestino() {
        val repo = repo()
        val dinner = repo.startExperience("Cena", null, null, null, madrid, ExperienceKind.MEETUP)
        assertNull(repo.coverPhoto(dinner))
        repo.addMoment(dinner.id, null, null, null, listOf(NewAttachment("voz.m4a", AttachmentKind.AUDIO)), madrid)
        assertNull(repo.coverPhoto(dinner))
        repo.addMoment(
            dinner.id, null, null, null,
            listOf(NewAttachment("a.jpg", AttachmentKind.PHOTO), NewAttachment("b.jpg", AttachmentKind.PHOTO)), madrid,
        )
        assertEquals("a.jpg", repo.coverPhoto(dinner))

        val japan = repo.japan()
        repo.addMoment(japan.id, null, null, null, listOf(NewAttachment("c.jpg", AttachmentKind.PHOTO)), tokyo)
        assertNull(repo.coverPhoto(japan))
    }

    @Test
    fun elViajeGuardaSuPaisaje() {
        val repo = repo()
        assertEquals(PlaceTheme.JAPAN, repo.japan().placeTheme)
    }

    @Test
    fun puedeHaberVariosViajesEnCurso() {
        val repo = repo()
        repo.japan()
        repo.japan()
        assertEquals(2, repo.activeExperiences().size)
    }

    @Test
    fun alFinalizarDejaDeEstarEnCurso() {
        val repo = repo()
        val first = repo.japan()
        repo.completeExperience(first.id)
        assertEquals(emptyList(), repo.activeExperiences())
        assertEquals(ExperienceStatus.COMPLETED, repo.experiences().single().status)
    }

    @Test
    fun unViajeEnCursoPuedeTenerSuVideoYSuAlbum() {
        val repo = repo()
        val experience = repo.japan()
        repo.addMoment(experience.id, "Uno", null, null, emptyList(), tokyo)
        repo.saveKeepsake(experience.id, KeepsakeKind.VIDEO, "yoin.mp4")
        repo.addMoment(experience.id, "Dos", null, null, emptyList(), tokyo)
        repo.saveKeepsake(experience.id, KeepsakeKind.ALBUM, "omoide.pdf")
        val byKind = repo.keepsakes(experience.id).associateBy { it.kind }
        assertEquals(1, byKind.getValue(KeepsakeKind.VIDEO).momentsIncluded)
        assertEquals(2, byKind.getValue(KeepsakeKind.ALBUM).momentsIncluded)
    }

    @Test
    fun rehacerElVideoBorraElArchivoAnterior() {
        val media = FakeMedia("viejo.mp4", "nuevo.mp4")
        val repo = repo(media)
        val experience = repo.japan()
        repo.saveKeepsake(experience.id, KeepsakeKind.VIDEO, "viejo.mp4")
        repo.saveKeepsake(experience.id, KeepsakeKind.VIDEO, "nuevo.mp4")
        assertEquals("nuevo.mp4", repo.keepsakes(experience.id).single().relativePath)
        assertEquals(setOf("nuevo.mp4"), media.files)
    }

    @Test
    fun laLimpiezaRespetaElVideoYElAlbum() {
        val media = FakeMedia("yoin.mp4", "huerfano.mp4")
        val repo = repo(media)
        val experience = repo.japan()
        repo.saveKeepsake(experience.id, KeepsakeKind.VIDEO, "yoin.mp4")
        assertEquals(listOf("huerfano.mp4"), repo.sweepOrphans())
    }

    @Test
    fun borrarUnViajeBorraSuVideo() {
        val media = FakeMedia("yoin.mp4")
        val repo = repo(media)
        val experience = repo.japan()
        repo.saveKeepsake(experience.id, KeepsakeKind.VIDEO, "yoin.mp4")
        repo.deleteExperience(experience.id)
        assertEquals(emptySet(), media.files)
    }

    @Test
    fun losViajesEnCursoSalenPrimero() {
        val repo = repo()
        val finished = repo.japan()
        val current = repo.japan()
        repo.completeExperience(finished.id)
        assertEquals(listOf(current.id, finished.id), repo.experiences().map { it.id })
    }

    @Test
    fun unMomentoVacioSeRechaza() {
        val repo = repo()
        val experience = repo.japan()
        assertFailsWith<EmptyMomentException> {
            repo.addMoment(experience.id, "   ", null, null, emptyList(), tokyo)
        }
    }

    @Test
    fun unaNotaDeVozSinTextoEsUnMomentoValido() {
        val repo = repo()
        val experience = repo.japan()
        repo.addMoment(experience.id, null, null, null, listOf(NewAttachment("a.m4a", AttachmentKind.AUDIO)), tokyo)
        val moment = repo.moments(experience.id).single()
        assertNull(moment.body)
        assertEquals(AttachmentKind.AUDIO, moment.attachments.single().kind)
    }

    @Test
    fun laPreguntaSeGuardaConLaRespuesta() {
        val repo = repo()
        val experience = repo.japan()
        repo.addMoment(experience.id, "Bien", null, "¿Con qué sensación te quedas hoy?", emptyList(), tokyo)
        assertEquals("¿Con qué sensación te quedas hoy?", repo.moments(experience.id).single().prompt)
    }

    @Test
    fun elMomentoGuardaLaHoraDelPaisDondeEstabas() {
        val repo = repo()
        val experience = repo.japan()
        repo.addMoment(experience.id, "Tokio", null, null, emptyList(), tokyo)
        repo.addMoment(experience.id, "Madrid", null, null, emptyList(), madrid)
        val byBody = repo.moments(experience.id).associateBy { it.body }
        // 12:00 UTC del 20 de noviembre: 21:00 en Tokio y 13:00 en Madrid.
        assertEquals(21, byBody.getValue("Tokio").time.local.hour)
        assertEquals("Asia/Tokyo", byBody.getValue("Tokio").time.timeZoneId)
        assertEquals(13, byBody.getValue("Madrid").time.local.hour)
    }

    @Test
    fun borrarUnMomentoBorraSusArchivos() {
        val media = FakeMedia("a.jpg", "b.jpg")
        val repo = repo(media)
        val experience = repo.japan()
        val id = repo.addMoment(experience.id, null, null, null, listOf(NewAttachment("a.jpg", AttachmentKind.PHOTO)), tokyo)
        repo.addMoment(experience.id, null, null, null, listOf(NewAttachment("b.jpg", AttachmentKind.PHOTO)), tokyo)
        repo.deleteMoment(id)
        assertEquals(setOf("b.jpg"), media.files)
    }

    @Test
    fun borrarUnViajeBorraMomentosYArchivos() {
        val media = FakeMedia("a.jpg")
        val repo = repo(media)
        val experience = repo.japan()
        repo.addMoment(experience.id, null, null, null, listOf(NewAttachment("a.jpg", AttachmentKind.PHOTO)), tokyo)
        repo.deleteExperience(experience.id)
        assertEquals(emptySet(), media.files)
        assertEquals(emptyList(), repo.experiences())
    }

    @Test
    fun laLimpiezaSoloBorraLoQueNadieReferencia() {
        val media = FakeMedia("usado.jpg", "huerfano.jpg")
        val repo = repo(media)
        val experience = repo.japan()
        repo.addMoment(experience.id, null, null, null, listOf(NewAttachment("usado.jpg", AttachmentKind.PHOTO)), tokyo)
        assertEquals(listOf("huerfano.jpg"), repo.sweepOrphans())
        assertEquals(setOf("usado.jpg"), media.files)
    }

    @Test
    fun laConfiguracionDeAvisosSeGuardaYSeSustituye() {
        val repo = repo()
        val experience = repo.japan()
        repo.saveCheckIn(CheckInConfig(experience.id, 1, 21 * 60, 22 * 60, true))
        repo.saveCheckIn(CheckInConfig(experience.id, 3, 9 * 60, 21 * 60, false))
        assertEquals(CheckInConfig(experience.id, 3, 9 * 60, 21 * 60, false), repo.checkIn(experience.id))
    }

    @Test
    fun laCopiaIncluyeTextoHoraLocalYArchivos() {
        val repo = repo()
        val experience = repo.japan()
        repo.addMoment(experience.id, "Fuji \"al fin\"", null, "¿Cómo te sientes hoy?", listOf(NewAttachment("a.m4a", AttachmentKind.AUDIO, "audio/mp4", 10, 4200)), tokyo)
        val json = kotlinx.serialization.json.Json.parseToJsonElement(repo.exportJson()).toString()
        assertEquals(true, "Japón" in json)
        assertEquals(true, "media/a.m4a" in json)
        assertEquals(true, "2026-11-20T21:00" in json)
        assertEquals(true, "¿Cómo te sientes hoy?" in json)
    }

    @Test
    fun laCopiaEnDriveApuntaALasFotosEnWebPYSinCambiosDaElMismoTexto() {
        val repo = repo()
        val experience = repo.japan()
        repo.addMoment(
            experience.id, "Templo", null, null,
            listOf(NewAttachment("f.jpg", AttachmentKind.PHOTO, "image/jpeg"), NewAttachment("v.mp4", AttachmentKind.VIDEO, "video/mp4")),
            tokyo,
        )
        assertEquals(setOf("f.jpg"), repo.photoPaths())
        val photos = repo.photoPaths()
        val name = { a: Attachment -> if (a.relativePath in photos) a.relativePath.substringBeforeLast('.') + ".webp" else a.relativePath }
        val json = repo.exportJson(exportedAt = null, fileName = name)
        assertTrue("media/f.webp" in json && "media/v.mp4" in json && "f.jpg" !in json)
        assertTrue("exportado" !in json)
        // Sin la hora de exportación, dos copias sin cambios son idénticas: no hace falta volver a subir.
        assertEquals(json, repo.exportJson(exportedAt = null, fileName = name))
    }

    @Test
    fun elSiguienteAvisoSigueLaHoraDelPais() {
        val config = CheckInConfig("t", 1, 21 * 60, 23 * 60, true)
        // El aviso único cae al final de la franja: las 23:00 de cada país.
        val enTokio = config.next(noonUtc, tokyo)!!
        val enMadrid = config.next(noonUtc, madrid)!!
        assertEquals(Instant.parse("2026-11-20T14:00:00Z"), enTokio.at)
        assertEquals(Instant.parse("2026-11-20T22:00:00Z"), enMadrid.at)
        // Si ya ha pasado, toca mañana.
        val tarde = Instant.parse("2026-11-20T15:00:00Z")
        assertEquals(Instant.parse("2026-11-21T14:00:00Z"), config.next(tarde, tokyo)!!.at)
    }

    @Test
    fun conAvisosDesactivadosNoHaySiguiente() {
        assertNull(CheckInConfig("t", 2, 540, 1320, false).next(noonUtc, madrid))
    }

    @Test
    fun cadaAvisoLlevaSuPregunta() {
        assertEquals(listOf(2), List(1) { promptIndex(it, 1) })
        assertEquals(listOf(1, 2), List(2) { promptIndex(it, 2) })
        assertEquals(listOf(0, 1, 2), List(3) { promptIndex(it, 3) })
    }

    @Test
    fun alFinalizarUnViajeDejaDeAvisar() {
        val repo = repo()
        val experience = repo.japan()
        repo.saveCheckIn(CheckInConfig(experience.id, 1, 21 * 60, 23 * 60, true))
        assertEquals(experience.id, repo.nextCheckIn(noonUtc, madrid)?.experienceId)
        repo.completeExperience(experience.id)
        assertNull(repo.nextCheckIn(noonUtc, madrid))
    }

    @Test
    fun laLineaDeTiempoVaEnOrdenDeReloj() {
        val repo = repo()
        val experience = repo.japan()
        val base = PlaceTime.at(noonUtc, tokyo)
        repo.addMoment(experience.id, "Tarde", null, null, emptyList(), tokyo, base.atClock(18, 0))
        repo.addMoment(experience.id, "Manana", null, null, emptyList(), tokyo, base.atClock(8, 0))
        repo.addMoment(experience.id, "Mediodia", null, null, emptyList(), tokyo, base.atClock(12, 0))
        val dia = groupByDay(repo.moments(experience.id)).single()
        assertEquals(listOf("Manana", "Mediodia", "Tarde"), dia.moments.map { it.body })
        assertEquals("08:00", dia.moments.first().time.clock())
    }

    @Test
    fun sinCambiarLaHoraSeConservanLosSegundos() {
        val t = PlaceTime.at(noonUtc.plus(37.seconds), tokyo)
        assertEquals(t.instant, t.atClock(t.local.hour, t.local.minute).instant)
    }

    @Test
    fun editarCambiaTextoYHoraSinTocarElResto() {
        val repo = repo()
        val experience = repo.japan()
        val id = repo.addMoment(experience.id, "Antes", null, "¿Cómo te sientes hoy?", emptyList(), tokyo)
        val nuevaHora = repo.moment(id)!!.time.atClock(8, 30)
        repo.updateMoment(id, "Despues", nuevaHora.instant, emptyList())
        val m = repo.moment(id)!!
        assertEquals("Despues", m.body)
        assertEquals("08:30", m.time.clock())
        assertEquals("¿Cómo te sientes hoy?", m.prompt)
        assertEquals("Asia/Tokyo", m.time.timeZoneId)
    }

    @Test
    fun editarAnadeYQuitaArchivosYBorraSoloLosRetirados() {
        val media = FakeMedia("a.jpg", "b.jpg", "c.m4a")
        val repo = repo(media)
        val experience = repo.japan()
        val a = NewAttachment("a.jpg", AttachmentKind.PHOTO)
        val b = NewAttachment("b.jpg", AttachmentKind.PHOTO)
        val id = repo.addMoment(experience.id, "Hola", null, null, listOf(a, b), tokyo)
        val at = repo.moment(id)!!.time.instant
        repo.updateMoment(id, "Hola", at, listOf(b, NewAttachment("c.m4a", AttachmentKind.AUDIO)))
        assertEquals(listOf("b.jpg", "c.m4a"), repo.moment(id)!!.attachments.map { it.relativePath })
        assertEquals(setOf("b.jpg", "c.m4a"), media.files)
    }

    @Test
    fun editarNoPuedeDejarUnMomentoVacio() {
        val repo = repo()
        val experience = repo.japan()
        val id = repo.addMoment(experience.id, "Algo", null, null, emptyList(), tokyo)
        assertFailsWith<EmptyMomentException> { repo.updateMoment(id, "  ", repo.moment(id)!!.time.instant, emptyList()) }
        assertEquals("Algo", repo.moment(id)!!.body)
    }

    @Test
    fun sePuedeAnadirAUnDiaPasado() {
        val repo = repo()
        val experience = repo.japan()
        val ayer = PlaceTime.at(Instant.parse("2026-11-19T01:00:00Z"), tokyo)
        repo.addMoment(experience.id, "Ayer", null, null, emptyList(), tokyo, ayer)
        repo.addMoment(experience.id, "Hoy", null, null, emptyList(), tokyo)
        assertEquals(listOf("2026-11-20", "2026-11-19"), groupByDay(repo.moments(experience.id)).map { it.date.toString() })
    }

    @Test
    fun finalizarElDiaDejaDePreguntarHoyYSePuedeReabrir() {
        val repo = repo()
        val experience = repo.japan()
        repo.saveCheckIn(CheckInConfig(experience.id, 1, 21 * 60, 23 * 60, true))
        val hoy = kotlinx.datetime.LocalDate.parse("2026-11-20")
        assertEquals(Instant.parse("2026-11-20T22:00:00Z"), repo.nextCheckIn(noonUtc, madrid)?.at)
        repo.closeDay(experience.id, hoy)
        assertEquals(setOf(hoy), repo.closedDays(experience.id))
        assertEquals(Instant.parse("2026-11-21T22:00:00Z"), repo.nextCheckIn(noonUtc, madrid)?.at)
        repo.reopenDay(experience.id, hoy)
        assertEquals(Instant.parse("2026-11-20T22:00:00Z"), repo.nextCheckIn(noonUtc, madrid)?.at)
    }

    @Test
    fun unDiaFinalizadoSeSigueEditando() {
        val repo = repo()
        val experience = repo.japan()
        val id = repo.addMoment(experience.id, "Antes", null, null, emptyList(), tokyo)
        val dia = repo.moment(id)!!.time.local.date
        repo.closeDay(experience.id, dia)
        repo.updateMoment(id, "Despues", repo.moment(id)!!.time.instant, emptyList())
        repo.addMoment(experience.id, "Otro", null, null, emptyList(), tokyo)
        assertEquals(2, repo.moments(experience.id).size)
    }

    @Test
    fun losAvisosSeRepartenDentroDeLaFranja() {
        // Cada pregunta a su hora: mañana al inicio, tarde en el medio y noche al final.
        assertEquals(listOf(9 * 60, 15 * 60, 21 * 60), CheckInConfig("t", 3, 9 * 60, 21 * 60, true).scheduleMinutes())
        assertEquals(listOf(15 * 60, 21 * 60), CheckInConfig("t", 2, 9 * 60, 21 * 60, true).scheduleMinutes())
        assertEquals(listOf(21 * 60), CheckInConfig("t", 1, 9 * 60, 21 * 60, true).scheduleMinutes())
    }

    @Test
    fun laFranjaPuedeCruzarLaMedianoche() {
        val config = CheckInConfig("t", 1, 22 * 60, 2 * 60, true)
        assertEquals(4 * 60, config.windowMinutes)
        assertEquals(listOf(2 * 60), config.scheduleMinutes())
    }
}
