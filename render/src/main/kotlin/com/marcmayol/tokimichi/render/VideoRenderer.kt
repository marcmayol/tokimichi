package com.marcmayol.tokimichi.render

import com.marcmayol.tokimichi.montage.ClipKind
import com.marcmayol.tokimichi.montage.DayCard
import com.marcmayol.tokimichi.montage.EndCard
import com.marcmayol.tokimichi.montage.MontageInput
import com.marcmayol.tokimichi.montage.MontageScript
import com.marcmayol.tokimichi.montage.MontageStyle
import com.marcmayol.tokimichi.montage.Segment
import com.marcmayol.tokimichi.montage.Shot
import com.marcmayol.tokimichi.montage.TitleCard
import com.marcmayol.tokimichi.montage.Transition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.util.Locale

/**
 * Monta la película con FFmpeg: cada segmento se fabrica por separado (varios a la vez) y luego se
 * unen con la transición del estilo. El sonido va aparte: música, sonido de los vídeos y notas de
 * voz, con la música más baja mientras suenan los otros.
 */
class VideoRenderer(
    private val input: MontageInput,
    private val style: MontageStyle,
    /** Carpeta de la copia: las rutas «media/…» van desde aquí. */
    private val backup: File,
    private val work: File,
    private val fonts: Fonts,
    /** Fotos animadas con IA: id de la foto en la copia a su vídeo. Las que no estén salen como foto. */
    private val animated: Map<String, File> = emptyMap(),
) {
    private val w = 1080
    private val h = 1920
    private val fps = 30

    private val transitionSeconds = if (style.transition == Transition.CUT) 0.0 else style.transitionSeconds

    suspend fun render(script: MontageScript, music: File?, out: File) {
        work.mkdirs()
        val segments = script.segments
        val firstPhoto = segments.filterIsInstance<Shot>().firstOrNull { clipOf(it).kind == ClipKind.PHOTO }?.let(::fileOf)
        val parts = coroutineScope {
            val gate = Semaphore(4)
            segments.mapIndexed { i, segment ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val last = i == segments.lastIndex
                        val length = segment.seconds + if (last) 0.0 else transitionSeconds
                        val part = File(work, "seg_%03d.mp4".format(i))
                        renderSegment(segment, length, part, firstPhoto)
                        part
                    }
                }
            }.awaitAll()
        }
        val audio = File(work, "sonido.wav")
        mixAudio(script, music, audio)
        join(parts, segments, audio, out)
    }

    private fun clipOf(shot: Shot) = input.clip(shot.momentId, shot.attachmentId)!!
    private fun fileOf(shot: Shot) = File(backup, shot.attachmentId)
    private fun n(x: Double) = String.format(Locale.ROOT, "%.3f", x)

    private fun encode(out: File) = Tools.videoEncoder + listOf("-pix_fmt", "yuv420p", "-r", "$fps", "-an", out.absolutePath)

    /** Relleno con la misma foto desenfocada, para que una foto horizontal no deje bandas negras. */
    private fun fill(label: String, scale: Int) =
        "[$label]split[a][b];[a]scale=${w * scale}:${h * scale}:force_original_aspect_ratio=increase,crop=${w * scale}:${h * scale},gblur=sigma=${30 * scale},eq=brightness=-0.08[bg];" +
            "[b]scale=${w * scale}:${h * scale}:force_original_aspect_ratio=decrease[fg];[bg][fg]overlay=(W-w)/2:(H-h)/2"

    private fun renderSegment(segment: Segment, length: Double, out: File, firstPhoto: File?) {
        val frames = (length * fps).toInt().coerceAtLeast(1)
        val cmd = mutableListOf(Tools.ffmpeg, "-hide_banner", "-y")
        val filter = when (segment) {
            is Shot -> {
                val clip = clipOf(segment)
                val anim = if (clip.kind == ClipKind.PHOTO) animated[segment.attachmentId] else null
                if (anim != null) {
                    // El plano animado dura 5 s: si la nota de voz pide más, se ralentiza un poco (hasta 1,6 veces).
                    val slow = Tools.probe(anim).first?.takeIf { it > 0 && it < length }?.let { minOf(length / it, 1.6) } ?: 1.0
                    cmd += listOf("-i", anim.absolutePath)
                    "[0:v]scale=$w:$h:force_original_aspect_ratio=increase,crop=$w:$h" +
                        (if (slow > 1.0) ",setpts=PTS*${n(slow)}" else "") +
                        ",fps=$fps,tpad=stop_mode=clone:stop_duration=${n(length)}" + caption(segment.caption, out)
                } else if (clip.kind == ClipKind.VIDEO) {
                    cmd += listOf("-ss", n(segment.startSeconds), "-i", fileOf(segment).absolutePath)
                    fill("0:v", 1) + ",fps=$fps,tpad=stop_mode=clone:stop_duration=${n(length)}" + caption(segment.caption, out)
                } else {
                    cmd += listOf("-i", fileOf(segment).absolutePath)
                    val zoom = 0.08 + 0.17 * style.kenBurns
                    fill("0:v", 2) + ",zoompan=z='1+${n(zoom)}*on/$frames':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':d=$frames:s=${w}x$h:fps=$fps" + caption(segment.caption, out)
                }
            }
            is TitleCard -> card(cmd, firstPhoto, length, segment.text, null, big = true, out)
            is EndCard -> card(cmd, firstPhoto, length, segment.text, null, big = false, out)
            is DayCard -> {
                val day = if (input.language == "en") "Day ${segment.day}" else "Día ${segment.day}"
                card(cmd, null, length, day, segment.place, big = true, out)
            }
        }
        cmd += listOf("-filter_complex", "$filter,setsar=1,format=yuv420p[v]", "-map", "[v]", "-frames:v", "$frames", "-t", n(length))
        cmd += encode(out)
        Tools.run(cmd, cwd = work)
    }

    /** Un rótulo: sobre la primera foto desenfocada o sobre el color del estilo. */
    private fun card(cmd: MutableList<String>, photo: File?, length: Double, text: String, sub: String?, big: Boolean, out: File): String {
        val (bgColor, textColor, accent) = style.palette.map { it.removePrefix("#") }
        val base = if (photo != null) {
            cmd += listOf("-loop", "1", "-t", n(length), "-i", photo.absolutePath)
            fill("0:v", 1) + ",fps=$fps,drawbox=x=0:y=0:w=iw:h=ih:color=0x$bgColor@0.62:t=fill"
        } else {
            cmd += listOf("-f", "lavfi", "-t", n(length), "-i", "color=c=0x$bgColor:s=${w}x$h:r=$fps")
            "[0:v]null"
        }
        val main = textFile(out, "t", wrap(text, if (big) 14 else 18))
        val size = if (big) 104 else 80
        val subY = if (sub != null) "-60" else ""
        var f = "$base,drawtext=fontfile=${fonts.bold.name}:textfile=${main.name}:fontsize=$size:fontcolor=0x$textColor:" +
            "text_align=C:line_spacing=18:x=(w-text_w)/2:y=(h-text_h)/2$subY:alpha='min(1,t/0.5)'"
        if (sub != null) {
            val subFile = textFile(out, "s", wrap(sub, 22))
            f += ",drawtext=fontfile=${fonts.regular.name}:textfile=${subFile.name}:fontsize=58:fontcolor=0x$accent:" +
                "text_align=C:x=(w-text_w)/2:y=(h/2)+90:alpha='min(1,max(0,(t-0.2)/0.5))'"
        }
        return f
    }

    private fun caption(text: String?, out: File): String {
        if (text.isNullOrBlank()) return ""
        val file = textFile(out, "c", wrap(text, 24))
        return ",drawtext=fontfile=${fonts.bold.name}:textfile=${file.name}:fontsize=56:fontcolor=white:text_align=C:line_spacing=10:" +
            "x=(w-text_w)/2:y=h-text_h-260:box=1:boxcolor=black@0.42:boxborderw=28:alpha='min(1,t/0.4)'"
    }

    private fun textFile(out: File, tag: String, text: String) =
        File(work, out.nameWithoutExtension + "_$tag.txt").apply { writeText(text) }

    /** Parte el texto en líneas de [max] caracteres como mucho: drawtext no sabe hacerlo. */
    private fun wrap(text: String, max: Int): String {
        val lines = mutableListOf<String>()
        var line = ""
        for (word in text.trim().split(Regex("\\s+"))) {
            line = when {
                line.isEmpty() -> word
                line.length + 1 + word.length <= max -> "$line $word"
                else -> { lines += line; word }
            }
        }
        if (line.isNotEmpty()) lines += line
        return lines.joinToString("\n")
    }

    private fun mixAudio(script: MontageScript, music: File?, out: File) {
        val total = script.seconds
        val inputs = mutableListOf<String>()
        var count = 0
        val chains = mutableListOf<String>()
        val loud = mutableListOf<Pair<Double, Double>>()
        var at = 0.0
        for (segment in script.segments) {
            if (segment is Shot) {
                val clip = clipOf(segment)
                if (clip.kind == ClipKind.VIDEO && Tools.probe(fileOf(segment)).second) {
                    val i = count++
                    inputs += listOf("-i", fileOf(segment).absolutePath)
                    chains += "[$i:a]atrim=start=${n(segment.startSeconds)}:duration=${n(segment.seconds)},asetpts=PTS-STARTPTS," +
                        "afade=t=in:d=0.2,afade=t=out:st=${n((segment.seconds - 0.3).coerceAtLeast(0.0))}:d=0.3,volume=0.9,adelay=${(at * 1000).toLong()}:all=1[x$i]"
                    loud += at to at + segment.seconds
                }
                segment.narrationId?.let { id ->
                    val file = File(backup, id)
                    val i = count++
                    inputs += listOf("-i", file.absolutePath)
                    val length = Tools.probe(file).first ?: 0.0
                    chains += "[$i:a]volume=1.4,adelay=${(at * 1000).toLong()}:all=1[x$i]"
                    loud += at to at + length
                }
            }
            at += segment.seconds
        }
        if (music != null) {
            val i = count++
            inputs += listOf("-stream_loop", "-1", "-i", music.absolutePath)
            val duck = if (loud.isEmpty()) "" else ",volume=0.25:enable='${loud.joinToString("+") { (a, b) -> "between(t,${n(a)},${n(b)})" }}'"
            chains += "[$i:a]atrim=duration=${n(total)},asetpts=PTS-STARTPTS,volume=0.8$duck,afade=t=in:d=1,afade=t=out:st=${n(total - 2.5)}:d=2.5[x$i]"
        }
        val cmd = mutableListOf(Tools.ffmpeg, "-hide_banner", "-y")
        cmd += inputs
        // Un silencio de toda la película debajo: así el sonido siempre dura lo mismo que la imagen.
        cmd += listOf("-f", "lavfi", "-t", n(total), "-i", "anullsrc=r=48000:cl=stereo")
        val labels = (0 until count).joinToString("") { "[x$it]" } + "[$count:a]"
        val graph = (chains + "${labels}amix=inputs=${count + 1}:duration=longest:normalize=0,atrim=duration=${n(total)},aresample=48000[a]").joinToString(";")
        cmd += listOf("-filter_complex", graph, "-map", "[a]", "-ac", "2", out.absolutePath)
        Tools.run(cmd)
    }

    private fun join(parts: List<File>, segments: List<Segment>, audio: File, out: File) {
        val cmd = mutableListOf(Tools.ffmpeg, "-hide_banner", "-y")
        parts.forEach { cmd += listOf("-i", it.absolutePath) }
        cmd += listOf("-i", audio.absolutePath)
        // Misma base de tiempos en todos los trozos: xfade no une trozos con bases distintas.
        val graph = StringBuilder(parts.indices.joinToString("") { "[$it:v]settb=AVTB,fps=$fps[p$it];" })
        if (transitionSeconds == 0.0) {
            graph.append(parts.indices.joinToString("") { "[p$it]" }).append("concat=n=${parts.size}:v=1:a=0[v]")
        } else {
            val kind = when (style.transition) {
                Transition.CROSSFADE -> "fade"
                Transition.SLIDE -> "slideleft"
                Transition.ZOOM_PUNCH -> "zoomin"
                Transition.FLASH -> "fadewhite"
                Transition.FADE_TO_BLACK -> "fadeblack"
                Transition.CUT -> "fade"
            }
            var previous = "p0"
            var offset = 0.0
            for (i in 1 until parts.size) {
                offset += segments[i - 1].seconds
                val label = if (i == parts.lastIndex) "v" else "v$i"
                graph.append("[$previous][p$i]xfade=transition=$kind:duration=${n(transitionSeconds)}:offset=${n(offset)}[$label];")
                previous = label
            }
            if (parts.size == 1) graph.append("[p0]null[v];")
            graph.setLength(graph.length - 1)
        }
        cmd += listOf("-filter_complex", graph.toString(), "-map", "[v]", "-map", "${parts.size}:a")
        cmd += Tools.videoEncoder + listOf("-pix_fmt", "yuv420p", "-r", "$fps", "-c:a", "aac", "-b:a", "192k", "-movflags", "+faststart", "-shortest", out.absolutePath)
        Tools.run(cmd, timeoutMinutes = 30)
    }
}

/** Las letras de los rótulos, copiadas a la carpeta de trabajo: FFmpeg las lee por nombre relativo. */
class Fonts(val regular: File, val bold: File) {
    companion object {
        fun extract(style: MontageStyle, dir: File): Fonts {
            dir.mkdirs()
            val base = if (style.font.startsWith("Zen")) "zen_maru" else "mplus_rounded"
            fun copy(name: String) = File(dir, name).apply {
                if (!isFile) Fonts::class.java.getResourceAsStream("/$name")!!.use { s -> outputStream().use { s.copyTo(it) } }
            }
            return Fonts(copy("${base}_regular.ttf"), copy("${base}_bold.ttf"))
        }
    }
}
