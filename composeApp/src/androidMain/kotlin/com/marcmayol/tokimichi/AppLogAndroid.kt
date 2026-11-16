package com.marcmayol.tokimichi

import android.util.Log
import java.io.File

actual object LogFiles {
    actual fun append(path: String, text: String) = File(path).appendText(text)
    actual fun write(path: String, text: String) = File(path).writeText(text)
    actual fun read(path: String): String = File(path).takeIf { it.exists() }?.readText().orEmpty()
    actual fun size(path: String): Long = File(path).length()
    actual fun exists(path: String): Boolean = File(path).exists()
    actual fun delete(path: String) {
        File(path).delete()
    }
}

internal actual fun platformLog(level: String, tag: String, message: String, error: Throwable?) {
    val t = "Tokimichi/$tag"
    when (level) {
        "I" -> Log.i(t, message, error)
        "W" -> Log.w(t, message, error)
        else -> Log.e(t, message, error)
    }
}

internal actual inline fun <R> synchronizedLog(lock: Any, block: () -> R): R = synchronized(lock, block)
