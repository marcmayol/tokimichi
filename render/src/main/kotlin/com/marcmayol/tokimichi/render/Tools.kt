package com.marcmayol.tokimichi.render

import java.io.File
import java.util.concurrent.TimeUnit

/** Los programas externos: FFmpeg para el vídeo y Typst para el álbum. */
object Tools {
    val ffmpeg: String by lazy { find("TOKIMICHI_FFMPEG", "ffmpeg") }
    val ffprobe: String by lazy { find("TOKIMICHI_FFPROBE", "ffprobe") }
    val typst: String by lazy { find("TOKIMICHI_TYPST", "typst") }

    /** H.264 con la tarjeta gráfica si la hay; si no, con el procesador. */
    val videoEncoder: List<String> by lazy {
        val probe = runCatching {
            run(listOf(ffmpeg, "-hide_banner", "-f", "lavfi", "-i", "color=c=black:s=256x256:d=0.1", "-c:v", "h264_nvenc", "-f", "null", "-"))
        }
        if (probe.isSuccess) listOf("-c:v", "h264_nvenc", "-preset", "p5", "-rc", "vbr", "-cq", "23", "-b:v", "0", "-maxrate", "6M", "-bufsize", "12M")
        else listOf("-c:v", "libx264", "-preset", "medium", "-crf", "22", "-maxrate", "6M", "-bufsize", "12M")
    }

    val usesGpu: Boolean get() = "h264_nvenc" in videoEncoder

    private fun find(env: String, name: String): String {
        System.getenv(env)?.takeIf { File(it).isFile }?.let { return it }
        val exe = if (System.getProperty("os.name").startsWith("Windows")) "$name.exe" else name
        System.getenv("PATH").orEmpty().split(File.pathSeparator).map { File(it, exe) }.firstOrNull { it.isFile }?.let { return it.path }
        // winget instala en su carpeta de paquetes y la consola actual aún no lo tiene en el PATH.
        val winget = File(System.getenv("LOCALAPPDATA").orEmpty(), "Microsoft/WinGet/Packages")
        winget.walkTopDown().maxDepth(3).firstOrNull { it.name.equals(exe, ignoreCase = true) }?.let { return it.path }
        error("No encuentro $name. Instálalo o pon su ruta en $env.")
    }

    /** Ejecuta y devuelve la salida estándar. Si falla, el error lleva el final de lo que dijo el programa. */
    fun run(cmd: List<String>, cwd: File? = null, timeoutMinutes: Long = 20): String {
        val process = ProcessBuilder(cmd).directory(cwd).redirectErrorStream(false).start()
        val err = StringBuilder()
        val errThread = Thread { process.errorStream.bufferedReader().forEachLine { synchronized(err) { err.appendLine(it) } } }.apply { start() }
        val out = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(timeoutMinutes, TimeUnit.MINUTES)) {
            process.destroyForcibly()
            error("${cmd.first()} no terminó en $timeoutMinutes minutos")
        }
        errThread.join()
        if (process.exitValue() != 0) {
            val tail = synchronized(err) { err.lines().takeLast(15).joinToString("\n") }
            error("Falló ${File(cmd.first()).name} (${process.exitValue()}):\n$tail")
        }
        return out
    }

    /** Duración en segundos y si tiene sonido. */
    fun probe(file: File): Pair<Double?, Boolean> {
        val out = run(listOf(ffprobe, "-v", "error", "-show_entries", "format=duration:stream=codec_type", "-of", "default=nw=1", file.path))
        val duration = Regex("duration=([0-9.]+)").find(out)?.groupValues?.get(1)?.toDoubleOrNull()
        return duration to out.contains("codec_type=audio")
    }
}
