package com.marcmayol.tokimichi

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.marcmayol.tokimichi.db.TokimichiDb
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaceTest {
    private class NoMedia : MediaStore {
        override fun listAll() = emptyList<String>()
        override fun delete(relativePath: String) {}
    }

    private val clock = object : Clock {
        override fun now() = Instant.parse("2026-11-20T12:00:00Z")
    }

    @Test
    fun leeLaUbicacionDeLosVideos() {
        assertEquals(GeoPoint(39.5696, 2.6502), GeoPoint.parseIso6709("+39.5696+002.6502/"))
        assertEquals(GeoPoint(35.6762, 139.6503), GeoPoint.parseIso6709("+35.6762+139.6503+040.000/"))
        assertEquals(GeoPoint(-33.8688, -151.2093), GeoPoint.parseIso6709("-33.8688-151.2093/"))
        assertNull(GeoPoint.parseIso6709(null))
        assertNull(GeoPoint.parseIso6709("basura"))
        // El 0,0 de los móviles sin GPS no es un sitio.
        assertNull(GeoPoint.parseIso6709("+00.0000+000.0000/"))
    }

    @Test
    fun lasCoordenadasSeEscribenSinNotacionCientifica() {
        T.useLanguage("es")
        assertEquals("39,56960° N · 2,65020° E", GeoPoint(39.5696, 2.6502).label())
        assertEquals("33,86880° S · 151,20930° O", GeoPoint(-33.8688, -151.2093).label())
        assertEquals("51,47700,-0,00001".replace(",", "."), GeoPoint(51.477, -0.00001).query().replace(",", "."))
        assertEquals("https://www.google.com/maps/search/?api=1&query=51.47700,-0.00001", GeoPoint(51.477, -0.00001).mapsLink())
    }

    @Test
    fun losBorradoresAntiguosSeSiguenLeyendo() {
        val old = decodeAttachment("PHOTO|image/jpeg||foto.jpg")
        assertEquals("foto.jpg", old.relativePath)
        assertNull(old.place)
        val now = NewAttachment("a|b.jpg", AttachmentKind.VIDEO, "video/mp4", null, 3000, GeoPoint(39.5, 2.6))
        assertEquals(now.copy(sizeBytes = null), decodeAttachment(now.encode()))
    }

    @Test
    fun elMomentoGuardaDondeSeHizoCadaArchivo() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        TokimichiDb.Schema.create(driver)
        val repo = Repository(TokimichiDb(driver), NoMedia(), clock)
        val zone = TimeZone.of("Europe/Madrid")
        val trip = repo.startExperience("Sóller", null, null, null, zone)
        val id = repo.addMoment(
            trip.id, null, null, null,
            listOf(
                NewAttachment("a.jpg", AttachmentKind.PHOTO, place = GeoPoint(39.7667, 2.7150)),
                NewAttachment("b.m4a", AttachmentKind.AUDIO),
            ),
            zone,
        )
        val files = repo.moment(id)!!.attachments
        assertEquals(GeoPoint(39.7667, 2.7150), files[0].place)
        assertNull(files[1].place)
        assertTrue("\"latitud\":39.7667" in repo.exportJson())
    }

    /** Quien actualiza desde la 0.9 tiene la base sin columnas de ubicación: la migración las añade sin perder nada. */
    @Test
    fun laBaseDeLaVersionAnteriorSeActualizaSinPerderNada() {
        val dir = Files.createTempDirectory("tokimichi").toFile()
        val file = File(dir, "v1.db")
        File("src/commonMain/sqldelight/databases/1.db").copyTo(file)
        val url = "jdbc:sqlite:${file.path}"
        JdbcSqliteDriver(url).use { d ->
            d.execute(null, "INSERT INTO experience VALUES ('e','Sóller','TRIP',NULL,NULL,'GENERIC',0,'Europe/Madrid',NULL,NULL,'IN_PROGRESS',0,0)", 0)
            d.execute(null, "INSERT INTO moment (id, experience_id, taken_at, time_zone, utc_offset_minutes, body, mood, prompt, created_at, updated_at) VALUES ('m','e',0,'Europe/Madrid',60,'hola',NULL,NULL,0,0)", 0)
            d.execute(null, "INSERT INTO attachment VALUES ('a','m','foto.jpg','PHOTO','image/jpeg',10,NULL,0,0)", 0)
        }
        JdbcSqliteDriver(url, Properties().apply { put("foreign_keys", "true") }).use { d ->
            TokimichiDb.Schema.migrate(d, 1, TokimichiDb.Schema.version)
            val repo = Repository(TokimichiDb(d), NoMedia(), clock)
            val moment = repo.moment("m")!!
            assertEquals("hola", moment.body)
            assertEquals("foto.jpg", moment.attachments.single().relativePath)
            assertNull(moment.attachments.single().place)
        }
        dir.deleteRecursively()
    }
}
