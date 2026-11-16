package com.marcmayol.tokimichi

import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/** Adónde llegan los informes que mandan los usuarios. */
const val SUPPORT_EMAIL = "marcmayolorell@gmail.com"

/**
 * El registro de la app: qué ha pasado y qué ha fallado, para que un usuario pueda mandarlo si algo va mal.
 *
 * Se queda en el móvil y solo sale si el usuario lo envía. Por eso NUNCA se apunta lo que escribe
 * (títulos, notas, lugares) ni sus fotos: solo qué se hizo, identificadores, tamaños y errores.
 */
object AppLog {
    private const val MAX_BYTES = 256 * 1024
    private var file: String? = null
    private var crashMarker: String? = null
    private val lock = Any()

    /** Lo llama cada plataforma al arrancar, con su carpeta privada. */
    fun init(directory: String) {
        file = "$directory/registro.txt"
        crashMarker = "$directory/cierre_inesperado"
    }

    fun i(tag: String, message: String) = write("I", tag, message, null)

    fun w(tag: String, message: String, error: Throwable? = null) = write("W", tag, message, error)

    fun e(tag: String, message: String, error: Throwable? = null) = write("E", tag, message, error)

    /** Lo último antes de que la app se cierre de golpe. Al volver a abrirla se ofrece mandar el informe. */
    fun crash(error: Throwable) {
        write("F", "cierre", "La app se ha cerrado por un error", error)
        crashMarker?.let { LogFiles.write(it, "1") }
    }

    /** Si la última vez la app se cerró de golpe. Se consulta una vez: después se olvida. */
    fun takeCrash(): Boolean {
        val marker = crashMarker ?: return false
        val crashed = LogFiles.exists(marker)
        if (crashed) LogFiles.delete(marker)
        return crashed
    }

    /** El informe que se manda: datos del móvil y de la app y, debajo, el registro. */
    fun report(header: String): String = buildString {
        appendLine("Tokimichi · $header")
        appendLine("Generado: ${now()}")
        appendLine()
        append(file?.let(LogFiles::read).orEmpty().ifEmpty { "(registro vacío)" })
    }

    private fun write(level: String, tag: String, message: String, error: Throwable?) {
        platformLog(level, tag, message, error)
        val path = file ?: return
        val line = buildString {
            append(now()).append(' ').append(level).append(' ').append(tag).append(": ").append(message)
            if (error != null) append('\n').append(error.stackTraceToString().lines().take(25).joinToString("\n"))
            append('\n')
        }
        runCatching {
            synchronizedLog(lock) {
                // Cuando crece demasiado se queda con la segunda mitad: lo reciente es lo que importa.
                if (LogFiles.size(path) > MAX_BYTES) {
                    val text = LogFiles.read(path)
                    LogFiles.write(path, text.substring(text.length / 2).substringAfter('\n'))
                }
                LogFiles.append(path, line)
            }
        }
    }

    private fun now(): String {
        val t = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        fun two(n: Int) = n.toString().padStart(2, '0')
        return "${t.year}-${two(t.monthNumber)}-${two(t.dayOfMonth)} ${two(t.hour)}:${two(t.minute)}:${two(t.second)}"
    }
}

/** Lo justo de ficheros para el registro; cada plataforma usa lo suyo. */
expect object LogFiles {
    fun append(path: String, text: String)
    fun write(path: String, text: String)
    fun read(path: String): String
    fun size(path: String): Long
    fun exists(path: String): Boolean
    fun delete(path: String)
}

/** Además del fichero, a la consola del sistema (logcat en Android, el registro de iOS). */
internal expect fun platformLog(level: String, tag: String, message: String, error: Throwable?)

internal expect inline fun <R> synchronizedLog(lock: Any, block: () -> R): R
