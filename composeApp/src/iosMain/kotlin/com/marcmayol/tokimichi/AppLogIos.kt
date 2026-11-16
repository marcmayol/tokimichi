package com.marcmayol.tokimichi

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.closeFile
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.seekToEndOfFile
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeData
import platform.Foundation.writeToFile
import platform.Foundation.NSLog
import kotlin.concurrent.AtomicInt

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual object LogFiles {
    private val fm get() = NSFileManager.defaultManager

    actual fun append(path: String, text: String) {
        val data = NSString.create(string = text).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        if (!fm.fileExistsAtPath(path)) {
            fm.createFileAtPath(path, data, null)
            return
        }
        val handle = NSFileHandle.fileHandleForWritingAtPath(path) ?: return
        handle.seekToEndOfFile()
        handle.writeData(data)
        handle.closeFile()
    }

    actual fun write(path: String, text: String) {
        NSString.create(string = text).writeToFile(path, true, NSUTF8StringEncoding, null)
    }

    actual fun read(path: String): String =
        NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null) ?: ""

    actual fun size(path: String): Long =
        (fm.attributesOfItemAtPath(path, null)?.get(NSFileSize) as? NSNumber)?.longLongValue ?: 0L

    actual fun exists(path: String): Boolean = fm.fileExistsAtPath(path)

    actual fun delete(path: String) {
        fm.removeItemAtPath(path, null)
    }
}

internal actual fun platformLog(level: String, tag: String, message: String, error: Throwable?) {
    // NSLog toma el texto como formato: los % se doblan. (Pasar un String de Kotlin como argumento de "%@" revienta.)
    val text = "Tokimichi $level/$tag: $message" + (error?.let { "\n" + it.stackTraceToString() } ?: "")
    NSLog(text.replace("%", "%%"))
}

private val spin = AtomicInt(0)

/** Un cerrojo mínimo: el registro escribe poco y rápido. */
internal actual inline fun <R> synchronizedLog(lock: Any, block: () -> R): R {
    while (!spinLock()) { /* espera */ }
    try {
        return block()
    } finally {
        spinUnlock()
    }
}

@PublishedApi internal fun spinLock(): Boolean = spin.compareAndSet(0, 1)

@PublishedApi internal fun spinUnlock() {
    spin.value = 0
}
