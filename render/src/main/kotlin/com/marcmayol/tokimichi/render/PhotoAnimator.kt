package com.marcmayol.tokimichi.render

import com.marcmayol.tokimichi.montage.Clip
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Convierte fotos en planos de vídeo con Wan 2.2 (animar.py, en el Python de TOKIMICHI_ANIMADOR).
 * Guarda cada plano en una caché por foto y texto: repetir una película no vuelve a gastar gráfica.
 */
class PhotoAnimator(private val python: File, private val modelHome: File, private val cache: File) {

    /** Devuelve el vídeo de cada foto (por su id en la copia). Las que fallen no salen en el mapa. */
    fun animate(clips: List<Clip>, backup: File, language: String, work: File): Map<String, File> {
        cache.mkdirs()
        work.mkdirs()
        val wanted = clips.distinctBy { it.attachmentId }.associate { clip ->
            val image = File(backup, clip.attachmentId)
            val prompt = prompt(clip.body, language)
            clip.attachmentId to Triple(image, prompt, File(cache, key(image, prompt) + ".mp4"))
        }
        val missing = wanted.values.filter { !it.third.isFile }
        if (missing.isNotEmpty()) {
            println("Animando ${missing.size} fotos con IA (unos 12 min cada una; ${wanted.size - missing.size} ya estaban hechas)…")
            val jobs = File(work, "trabajos.json")
            jobs.writeText(buildJsonArray {
                missing.forEach { (image, prompt, out) ->
                    add(buildJsonObject {
                        put("imagen", JsonPrimitive(image.absolutePath))
                        put("texto", JsonPrimitive(prompt))
                        put("salida", JsonPrimitive(out.absolutePath))
                    })
                }
            }.toString())
            val script = File(work, "animar.py").apply { writeText(PhotoAnimator::class.java.getResource("/animar.py")!!.readText()) }
            val process = ProcessBuilder(python.path, "-u", script.path, jobs.path)
                .directory(work).inheritIO()
                .apply {
                    environment()["HF_HOME"] = modelHome.path
                    environment()["HF_HUB_OFFLINE"] = "1"
                    environment()["PYTHONIOENCODING"] = "utf-8"
                }.start()
            if (!process.waitFor(20L * missing.size + 10, TimeUnit.MINUTES)) {
                process.destroyForcibly()
                println("El animador no terminó a tiempo: las fotos que falten van sin animar.")
            } else if (process.exitValue() != 0) {
                println("El animador falló (${process.exitValue()}): las fotos que falten van sin animar.")
            }
        }
        return wanted.mapNotNull { (id, t) -> t.third.takeIf { it.isFile }?.let { id to it } }.toMap()
    }

    /**
     * Lo que se le pide al modelo: lo que escribió el usuario (el codificador entiende español) y
     * cómo debe moverse la escena.
     */
    private fun prompt(body: String?, language: String): String {
        // Sin hablar de móviles ni de grabar: si no, el modelo mete una mano con un teléfono en el plano.
        val motion = "The scene comes alive: people walk and move naturally, water, leaves, clouds, lights and traffic move, " +
            "the camera glides slowly forward. Realistic travel documentary shot, lively, cinematic."
        val text = body?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()?.take(200)
        return if (text == null) motion else "$text. $motion"
    }

    private fun key(image: File, prompt: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(image.readBytes())
        md.update("$VERSION|$prompt".toByteArray())
        return md.digest().take(16).joinToString("") { "%02x".format(it) }
    }

    companion object {
        /** Sube al cambiar el modelo o los ajustes de animar.py, para no reutilizar planos viejos. */
        private const val VERSION = 2

        /** El animador, si está instalado: TOKIMICHI_ANIMADOR apunta a su carpeta (por defecto D:/Tokimichi-video). */
        fun fromEnvironment(): PhotoAnimator? {
            val home = File(System.getenv("TOKIMICHI_ANIMADOR") ?: "D:/Tokimichi-video")
            val python = listOf(File(home, ".venv/Scripts/python.exe"), File(home, ".venv/bin/python")).firstOrNull { it.isFile } ?: return null
            val models = File(home, "hf")
            if (!models.isDirectory) return null
            return PhotoAnimator(python, models, File(home, "cache"))
        }
    }
}
