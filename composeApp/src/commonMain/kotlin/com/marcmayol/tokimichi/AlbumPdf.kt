package com.marcmayol.tokimichi

import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

/**
 * El álbum continuo como PDF apaisado, para mandarlo de una vez (por WhatsApp, por ejemplo): cada
 * página son dos diapositivas seguidas, como un álbum abierto, así que lo que pasa de una a otra se ve
 * entero. Las diapositivas van tal cual, en JPEG, sin volver a comprimirlas: el PDF pesa lo que ellas.
 */
/** Los archivos del móvil; en común no se ve [FileSystem.SYSTEM], aunque lo tengan Android e iOS. */
expect val systemFileSystem: FileSystem

object AlbumPdf {
    /** Cada diapositiva en el PDF: medio punto por píxel, así el álbum abierto mide como un A4 apaisado grande. */
    private const val SCALE = 0.5

    /**
     * Junta [slides] (rutas de JPEG de [width]×[height]) de dos en dos en un PDF que se llama [title]
     * (sin caracteres que no valgan en un nombre de archivo), en la misma carpeta, y devuelve su ruta.
     * Si son impares, la última página lleva una sola.
     */
    fun write(
        slides: List<String>, title: String,
        width: Int = CarouselArt.WIDTH, height: Int = CarouselArt.HEIGHT,
        fs: FileSystem = systemFileSystem,
    ): String {
        val first = slides.first().toPath()
        val out = (first.parent ?: error("Sin carpeta")) / "${fileName(title)}.pdf"
        val w = width * SCALE
        val h = height * SCALE
        val offsets = mutableMapOf<Int, Long>()
        var pos = 0L
        var next = 4
        val pages = mutableListOf<Int>()
        fs.sink(out).buffer().use { sink ->
            fun raw(text: String) {
                val bytes = text.encodeToByteArray()
                sink.write(bytes)
                pos += bytes.size
            }
            fun obj(n: Int, body: String) {
                offsets[n] = pos
                raw("$n 0 obj\n$body\nendobj\n")
            }
            fun stream(n: Int, dict: String, data: ByteArray) {
                offsets[n] = pos
                raw("$n 0 obj\n<< $dict /Length ${data.size} >>\nstream\n")
                sink.write(data)
                pos += data.size
                raw("\nendstream\nendobj\n")
            }
            // Los bytes de más de 127 en la segunda línea dicen a quien lo lea que hay datos binarios.
            raw("%PDF-1.4\n%âãÏÓ\n")
            for (pair in slides.chunked(2)) {
                val images = pair.map { path ->
                    val n = next++
                    val data = fs.read(path.toPath()) { readByteArray() }
                    stream(n, "/Type /XObject /Subtype /Image /Width $width /Height $height /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode", data)
                    n
                }
                val content = next++
                stream(
                    content, "",
                    images.indices.joinToString("\n") { i -> "q ${num(w)} 0 0 ${num(h)} ${num(i * w)} 0 cm /I$i Do Q" }.encodeToByteArray(),
                )
                val page = next++
                val xobjects = images.mapIndexed { i, n -> "/I$i $n 0 R" }.joinToString(" ")
                obj(page, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${num(w * pair.size)} ${num(h)}] /Resources << /XObject << $xobjects >> >> /Contents $content 0 R >>")
                pages += page
            }
            obj(2, "<< /Type /Pages /Kids [${pages.joinToString(" ") { "$it 0 R" }}] /Count ${pages.size} >>")
            obj(1, "<< /Type /Catalog /Pages 2 0 R >>")
            obj(3, "<< /Title ${text(title)} /Producer (Tokimichi) >>")
            val xref = pos
            raw("xref\n0 $next\n0000000000 65535 f \n")
            for (n in 1 until next) raw("${offsets.getValue(n).toString().padStart(10, '0')} 00000 n \n")
            raw("trailer\n<< /Size $next /Root 1 0 R /Info 3 0 R >>\nstartxref\n$xref\n%%EOF\n")
        }
        return out.toString()
    }

    /** El nombre del archivo: el título sin lo que no vale en un nombre de archivo. */
    fun fileName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(80).ifEmpty { "Tokimichi" }

    /** Un número para el PDF, sin decimales si no hacen falta. */
    private fun num(value: Double): String = if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

    /** Un texto del PDF en UTF-16, que vale para cualquier idioma. */
    private fun text(value: String): String =
        "<FEFF" + value.map { it.code.toString(16).uppercase().padStart(4, '0') }.joinToString("") + ">"
}
