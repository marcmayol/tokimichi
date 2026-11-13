package com.marcmayol.tokimichi

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Prueba la API de Drive de verdad. Solo corre con un token en TOKIMICHI_DRIVE_TOKEN (por ejemplo,
 * sacado de OAuth Playground con el permiso drive.file); sin él no hace nada. Lo que crea lo borra.
 */
class DriveApiTest {
    @Test
    fun creaCarpetasSubeActualizaYBorra() {
        val token = System.getenv("TOKIMICHI_DRIVE_TOKEN")?.takeIf { it.isNotBlank() } ?: return
        val drive = DriveApi(token)
        val root = drive.ensureFolder("Tokimichi prueba", "root", null)
        // Con la carpeta ya creada, la encuentra en vez de crear otra.
        assertEquals(root, drive.ensureFolder("Tokimichi prueba", "root", null))
        assertEquals(root, drive.ensureFolder("Tokimichi prueba", "root", root))
        val media = drive.ensureFolder("media", root, null)
        assertNotEquals(root, media)

        val small = drive.upload("hola.json", root, "application/json", "{\"a\":1}".toByteArray())
        assertTrue(drive.update(small, "application/json", "{\"a\":2}".toByteArray()))
        val big = File.createTempFile("tokimichi", ".bin").apply { writeBytes(ByteArray(3_000_000) { (it % 251).toByte() }) }
        val video = drive.upload("video.mp4", media, "video/mp4", big)
        big.delete()

        drive.delete(video)
        drive.delete(video) // Ya no está: no falla.
        drive.delete(small)
        drive.delete(media)
        drive.delete(root)
        assertEquals(false, drive.update(small, "application/json", "x".toByteArray()))
    }
}
