package com.marcmayol.tokimichi

import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AlbumPdfTest {
    @Test
    fun theAlbumBecomesALandscapePdfWithTwoSlidesPerPage() {
        val dir = File(System.getProperty("java.io.tmpdir"), "albumpdf-${System.nanoTime()}").apply { mkdirs() }
        try {
            val slides = List(5) { i ->
                File(dir, "s$i.jpg").also { ImageIO.write(BufferedImage(108, 135, BufferedImage.TYPE_INT_RGB), "jpg", it) }.path
            }
            val path = AlbumPdf.write(slides, "Japón: día 3/4", width = 108, height = 135)
            assertEquals("Japón día 3 4.pdf", File(path).name)
            val bytes = File(path).readBytes()
            val text = String(bytes, Charsets.ISO_8859_1)
            assertTrue(text.startsWith("%PDF-1.4"))
            // 5 diapositivas: dos páginas dobles y una sencilla.
            assertTrue(text.contains("/Count 3"))
            assertEquals(2, Regex("/MediaBox \\[0 0 108 67.5]").findAll(text).count())
            assertEquals(1, Regex("/MediaBox \\[0 0 54 67.5]").findAll(text).count())
            assertEquals(5, Regex("/Filter /DCTDecode").findAll(text).count())
            // Cada entrada del índice apunta justo al principio de su objeto.
            val start = text.substringAfterLast("startxref\n").substringBefore("\n").toInt()
            val lines = text.substring(start).lines()
            val count = lines[1].split(" ")[1].toInt()
            for (n in 1 until count) {
                val offset = lines[2 + n].take(10).toInt()
                assertTrue(text.startsWith("$n 0 obj", offset), "objeto $n en $offset")
            }
        } finally {
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }
}
