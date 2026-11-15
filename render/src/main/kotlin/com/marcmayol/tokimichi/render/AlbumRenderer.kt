package com.marcmayol.tokimichi.render

import com.marcmayol.tokimichi.montage.Clip
import com.marcmayol.tokimichi.montage.ClipKind
import com.marcmayol.tokimichi.montage.MontageInput
import com.marcmayol.tokimichi.montage.MontageStyle
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import kotlin.math.roundToInt

/**
 * El álbum en PDF con Typst: portada, y por cada día sus páginas de 1 a 4 fotos con el texto del
 * momento. Por ahora sin IA: el reparto sale del orden de los momentos.
 */
class AlbumRenderer(
    private val input: MontageInput,
    private val style: MontageStyle,
    private val backup: File,
    private val work: File,
) {
    /** Fotos por página, en este orden, para que no todas las páginas sean iguales. */
    private val rhythm = listOf(1, 2, 4, 3)
    private val maxPhotos = 80

    fun render(out: File) {
        work.mkdirs()
        val fonts = File(work, "letras").apply { mkdirs() }
        Fonts.extract(style, fonts)
        val clips = spread(input.clips, maxPhotos)
        val images = clips.mapIndexed { i, clip -> clip to prepare(clip, i) }

        val pages = buildJsonArray {
            var rhythmIndex = 0
            val captioned = mutableSetOf<String>()
            images.groupBy { it.first.day }.toSortedMap().forEach { (day, dayImages) ->
                var rest = dayImages
                var first = true
                while (rest.isNotEmpty()) {
                    val take = rhythm[rhythmIndex++ % rhythm.size].coerceAtMost(rest.size)
                    val page = rest.take(take)
                    rest = rest.drop(take)
                    add(buildJsonObject {
                        put("heading", if (first && !input.continuous && input.days.size > 1) JsonPrimitive(heading(day)) else JsonNull)
                        put("photos", JsonArray(page.map { (clip, file) ->
                            buildJsonObject {
                                put("file", file.name)
                                val caption = clip.body?.takeIf { captioned.add(clip.momentId) }?.let { shorten(it, 140) }
                                put("caption", caption?.let(::JsonPrimitive) ?: JsonNull)
                            }
                        }))
                    })
                    first = false
                }
            }
        }
        val e = input.experience
        val data = buildJsonObject {
            put("title", e.title)
            put("subtitle", listOfNotNull(e.objective, e.year.toString()).joinToString(" · "))
            put("cover", images.firstOrNull { it.first.kind == ClipKind.PHOTO }?.second?.name?.let(::JsonPrimitive) ?: images.firstOrNull()?.second?.name?.let(::JsonPrimitive) ?: JsonNull)
            put("palette", JsonArray(style.palette.map(::JsonPrimitive)))
            put("font", style.font)
            put("lang", input.language)
            put("pages", pages)
        }
        File(work, "album.json").writeText(data.toString())
        val template = File(work, "album.typ")
        template.writeText(AlbumRenderer::class.java.getResource("/album.typ")!!.readText())
        Tools.run(listOf(Tools.typst, "compile", "--font-path", fonts.absolutePath, template.absolutePath, out.absolutePath), cwd = work)
    }

    private fun heading(day: Int): String {
        val word = if (input.language == "en") "Day" else "Día"
        return listOfNotNull("$word $day", input.experience.objective).joinToString(" · ")
    }

    /** JPEG de 2000 px como mucho: Typst no lee todos los formatos y así el PDF pesa menos. De los vídeos, un fotograma. */
    private fun prepare(clip: Clip, i: Int): File {
        val source = File(backup, clip.attachmentId)
        val out = File(work, "img_%03d.jpg".format(i))
        val seek = if (clip.kind == ClipKind.VIDEO) listOf("-ss", ((clip.durationSeconds ?: 2.0) / 3).toString()) else emptyList()
        Tools.run(listOf(Tools.ffmpeg, "-hide_banner", "-y") + seek + listOf("-i", source.absolutePath, "-frames:v", "1",
            "-vf", "scale='min(2000,iw)':'min(2000,ih)':force_original_aspect_ratio=decrease", "-q:v", "3", out.absolutePath))
        return out
    }

    private fun <T> spread(items: List<T>, n: Int): List<T> =
        if (items.size <= n) items else (0 until n).map { items[(it * (items.size - 1).toDouble() / (n - 1)).roundToInt()] }.distinct()

    private fun shorten(text: String, max: Int): String =
        if (text.length <= max) text.trim() else text.take(max - 1).substringBeforeLast(' ').trimEnd(',', '.', ';', ':') + "…"
}
