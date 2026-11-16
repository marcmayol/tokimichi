package com.marcmayol.tokimichi.render

import com.marcmayol.tokimichi.montage.BackupReader
import com.marcmayol.tokimichi.montage.Billing
import com.marcmayol.tokimichi.montage.Direction
import com.marcmayol.tokimichi.montage.FallbackScript
import com.marcmayol.tokimichi.montage.JobRequest
import com.marcmayol.tokimichi.montage.LivelyScript
import com.marcmayol.tokimichi.montage.MontageDirector
import com.marcmayol.tokimichi.montage.MontageInput
import com.marcmayol.tokimichi.montage.MontageJson
import com.marcmayol.tokimichi.montage.MontageScript
import com.marcmayol.tokimichi.montage.MontageStyles
import com.marcmayol.tokimichi.montage.PaymentDecision
import com.marcmayol.tokimichi.montage.Product
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.lang.management.ManagementFactory
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlin.system.exitProcess

private const val HELP = """tokimichi-render: fabrica la película y el álbum de una experiencia a partir de una copia de Tokimichi.

Uso:
  tokimichi-render --copia <copia.zip o carpeta>                      lista las experiencias
  tokimichi-render --copia <…> --experiencia <id o parte del título> [opciones]

Opciones:
  --estilo <id>        alegre, neutro, muy-animado, rock o triste (por defecto, neutro)
  --producto <p>       pelicula, album o ambos (por defecto, ambos)
  --quitar <ids>       momentos que no salen, separados por comas
  --idioma <es|en>     idioma de los rótulos (por defecto, es)
  --salida <carpeta>   dónde dejar el resultado (por defecto, ./tokimichi-salida)
  --sin-ia             no pedir el guion a la IA: montaje de reserva
  --clasico            película de montaje (fotos con zoom) en vez de la viva con fotos animadas
  --conservar-trabajo  no borrar los archivos intermedios (para revisar fallos)

Claves (variables de entorno, opcionales):
  ANTHROPIC_API_KEY    para que la IA escriba el guion; sin ella, montaje de reserva
  ELEVENLABS_API_KEY   para la música; sin ella, la película va sin música
  TOKIMICHI_MUSICA     un audio local que se usa como música (para pruebas)
  TOKIMICHI_ANIMADOR   carpeta del animador de fotos (Python + Wan 2.2); por defecto D:/Tokimichi-video"""

fun main(args: Array<String>) {
    val options = parse(args)
    if (options.isEmpty() || "ayuda" in options || "copia" !in options) {
        println(HELP)
        exitProcess(if ("ayuda" in options) 0 else 1)
    }
    try {
        runBlocking { run(options) }
    } catch (e: IllegalStateException) {
        System.err.println("Error: ${e.message}")
        exitProcess(2)
    } catch (e: IllegalArgumentException) {
        System.err.println("Error: ${e.message}")
        exitProcess(2)
    }
}

private fun parse(args: Array<String>): Map<String, String> {
    val out = mutableMapOf<String, String>()
    var i = 0
    while (i < args.size) {
        val key = args[i].removePrefix("--")
        val value = args.getOrNull(i + 1)?.takeIf { !it.startsWith("--") }
        out[key] = value ?: "sí"
        i += if (value != null) 2 else 1
    }
    return out
}

private suspend fun run(options: Map<String, String>) {
    val started = System.nanoTime()
    val outDir = File(options["salida"] ?: "tokimichi-salida").absoluteFile.apply { mkdirs() }
    val work = File(outDir, "trabajo").apply { mkdirs() }
    val backup = openBackup(File(options.getValue("copia")), work)
    val jsonText = File(backup, "experiencias.json").readText()
    val entries = BackupReader.read(jsonText)

    val wanted = options["experiencia"]
    if (wanted == null) {
        println("Experiencias en la copia:")
        entries.forEach { println("  ${it.experience.id}  ${it.experience.title}  (${it.experience.kind}, ${it.moments.size} momentos)") }
        return
    }
    val entry = entries.firstOrNull { it.experience.id == wanted }
        ?: entries.filter { it.experience.title.contains(wanted, ignoreCase = true) }.singleOrNull()
        ?: error("No hay una sola experiencia que sea «$wanted». Lanza sin --experiencia para ver la lista.")
    val style = MontageStyles.byId(options["estilo"] ?: "neutro")
        ?: error("No conozco el estilo «${options["estilo"]}». Hay: ${MontageStyles.base.joinToString { it.id }}")
    val language = options["idioma"] ?: "es"
    val excluded = options["quitar"]?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet().orEmpty()
    val products = when (options["producto"] ?: "ambos") {
        "pelicula", "película" -> listOf(Product.MOVIE)
        "album", "álbum" -> listOf(Product.ALBUM)
        else -> listOf(Product.MOVIE, Product.ALBUM)
    }

    val input = MontageInput.from(entry.experience, entry.moments, excluded, language)
    check(input.clips.isNotEmpty()) { "Esta experiencia no tiene fotos ni vídeos (o se han quitado todos)." }
    println("«${entry.experience.title}»: ${input.clips.size} fotos y vídeos en ${input.days.size} días, estilo ${style.nameEs}.")
    println(if (Tools.usesGpu) "Vídeo con la tarjeta gráfica (NVENC)." else "Sin NVENC: vídeo con el procesador.")

    val report = mutableMapOf<String, Any?>()
    val times = mutableMapOf<String, Double>()
    fun since(t: Long) = (System.nanoTime() - t) / 1e9

    for (product in products) {
        // Cobro desactivado en pruebas: el recibo dice que fue gratis.
        val request = JobRequest(entry.experience.id, product, style.id, language, excluded)
        val hash = sha256(MontageJson.encodeToString(JobRequest.serializer(), request) + jsonText)
        val payment = Billing.gate().authorize(userId = "local", product = product, jobHash = hash, receipt = null)
        check(payment is PaymentDecision.Allowed) { "Pago rechazado: ${(payment as PaymentDecision.Refused).reason}" }
        report["recibo_${product.name.lowercase()}"] = payment.receipt

        when (product) {
            Product.MOVIE -> {
                var t = System.nanoTime()
                val animator = PhotoAnimator.fromEnvironment()?.takeIf { "clasico" !in options }
                val writer = ClaudeWriter.fromEnvironment()?.takeIf { "sin-ia" !in options && animator == null }
                val direction: Direction = if (animator != null) {
                    println("Película viva: hasta ${LivelyScript.MAX_PER_DAY} momentos por día, fotos animadas con IA.")
                    val script = LivelyScript.build(input, style) { id -> runCatching { Tools.probe(File(backup, id)).first }.getOrNull() }
                    Direction(script, attempts = 0, usedFallback = false, failures = emptyList())
                } else if (writer == null) {
                    println("Guion: montaje de reserva (sin IA).")
                    Direction(FallbackScript.build(input, style), attempts = 0, usedFallback = true, failures = emptyList())
                } else {
                    println("Guion: pidiéndoselo a la IA…")
                    MontageDirector(writer::write).direct(input, style).also {
                        println(if (it.usedFallback) "La IA falló ${it.attempts} veces: montaje de reserva." else "Guion de la IA aceptado en el intento ${it.attempts}.")
                    }
                }
                times["guion"] = since(t)
                File(outDir, "guion.json").writeText(MontageJson.encodeToString(MontageScript.serializer(), direction.script))
                report["intentos_ia"] = direction.attempts
                report["montaje_de_reserva"] = direction.usedFallback
                report["fallos_ia"] = direction.failures
                writer?.usage?.let { report["ia_tokens"] = mapOf("entrada" to it.inputTokens, "salida" to it.outputTokens, "llamadas" to it.calls) }

                var animated = emptyMap<String, File>()
                if (animator != null) {
                    t = System.nanoTime()
                    val photos = LivelyScript.photosToAnimate(direction.script, input)
                    animated = animator.animate(photos, backup, language, File(work, "animar"))
                    times["animar"] = since(t)
                    report["fotos_animadas"] = "${animated.size} de ${photos.distinctBy { it.attachmentId }.size}"
                }
                report["modo"] = if (animator != null) "viva" else "clasico"

                t = System.nanoTime()
                val musicProvider = LocalMusic.fromEnvironment() ?: ElevenLabsMusic.fromEnvironment()
                val music = musicProvider?.let { provider ->
                    println("Música: generándola con ${provider.name}…")
                    val prompt = listOfNotNull(style.musicPrompt, direction.script.music).joinToString(". ")
                    runCatching { File(work, "musica.mp3").also { provider.compose(prompt, direction.script.seconds, it) } }
                        .onFailure { println("No se pudo generar la música: ${it.message}. Sigue sin música.") }
                        .getOrNull()
                } ?: run { if (musicProvider == null) println("Música: sin clave de ElevenLabs, va sin música."); null }
                times["musica"] = since(t)
                report["musica"] = musicProvider?.name?.takeIf { music != null }

                t = System.nanoTime()
                val movie = File(outDir, "pelicula.mp4")
                println("Montando ${"%.1f".format(direction.script.seconds)} s de película…")
                VideoRenderer(input, style, backup, File(work, "video"), Fonts.extract(style, File(work, "video")), animated).render(direction.script, music, movie)
                times["video"] = since(t)
                report["pelicula"] = movie.name
                report["pelicula_segundos"] = direction.script.seconds
                report["pelicula_mb"] = movie.length() / 1_048_576.0
                println("Película: ${movie.path}")
            }
            Product.ALBUM -> {
                val t = System.nanoTime()
                val album = File(outDir, "album.pdf")
                println("Componiendo el álbum…")
                AlbumRenderer(input, style, backup, File(work, "album")).render(album)
                times["album"] = since(t)
                report["album"] = album.name
                report["album_mb"] = album.length() / 1_048_576.0
                println("Álbum: ${album.path}")
            }
        }
    }
    times["total"] = since(started)
    report["cobro"] = if (Billing.ENABLED) "activado" else "desactivado (pruebas)"
    report["estilo"] = style.id
    report["experiencia"] = entry.experience.title
    report["gpu"] = Tools.usesGpu
    report["tiempos_s"] = times
    report["memoria_max_mb"] = ManagementFactory.getMemoryPoolMXBeans().sumOf { it.peakUsage.used } / 1_048_576
    File(outDir, "informe.json").writeText(toJson(report).toString())
    println("Hecho en ${"%.1f".format(times["total"])} s. Informe: ${File(outDir, "informe.json").path}")
    if ("conservar-trabajo" !in options) work.deleteRecursively()
}

/** Una copia en zip se descomprime en la carpeta de trabajo; una carpeta se usa tal cual. */
private fun openBackup(source: File, work: File): File {
    require(source.exists()) { "No existe ${source.path}" }
    if (source.isDirectory) return source
    val dir = File(work, "copia").apply { mkdirs() }
    ZipFile(source).use { zip ->
        zip.entries().asSequence().filterNot { it.isDirectory }.forEach { entry ->
            val target = File(dir, entry.name).canonicalFile
            require(target.path.startsWith(dir.canonicalPath)) { "Ruta no válida en la copia: ${entry.name}" }
            target.parentFile.mkdirs()
            zip.getInputStream(entry).use { s -> target.outputStream().use { s.copyTo(it) } }
        }
    }
    return dir
}

private fun sha256(text: String) =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

private fun toJson(value: Any?): kotlinx.serialization.json.JsonElement = when (value) {
    null -> kotlinx.serialization.json.JsonNull
    is Map<*, *> -> buildJsonObject { value.forEach { (k, v) -> put(k.toString(), toJson(v)) } }
    is List<*> -> JsonArray(value.map(::toJson))
    is Number -> JsonPrimitive(if (value is Double) Math.round(value * 100) / 100.0 else value)
    is Boolean -> JsonPrimitive(value)
    else -> JsonPrimitive(value.toString())
}
