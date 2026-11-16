package com.marcmayol.tokimichi

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.posix.FILE
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fwrite
import platform.zlib.crc32
import kotlinx.cinterop.CPointer

/**
 * Un zip sin comprimir, igual por dentro que la copia de Android: experiencias.json y media/.
 * Las fotos y los vídeos ya van comprimidos; comprimirlos otra vez solo gastaría batería.
 */
@OptIn(ExperimentalForeignApi::class)
class ZipWriter(path: String) {
    private val out: CPointer<FILE> = fopen(path, "wb") ?: error("No se puede escribir $path")
    private var offset = 0L
    private val central = mutableListOf<ByteArray>()
    private val buffer = ByteArray(256 * 1024)

    fun add(name: String, bytes: ByteArray) {
        val crc = crcOf(bytes, bytes.size)
        header(name, crc, bytes.size.toLong())
        write(bytes, bytes.size)
    }

    fun addFile(name: String, path: String) {
        // Primera pasada para el CRC y el tamaño: así la cabecera va completa y cualquier programa lo abre.
        var crc = 0UL
        var size = 0L
        readAll(path) { n -> crc = crcOf(buffer, n, crc); size += n }
        header(name, crc, size)
        readAll(path) { n -> write(buffer, n) }
    }

    fun close() {
        val start = offset
        central.forEach { write(it, it.size) }
        val end = Bytes().apply {
            int(0x06054b50); short(0); short(0); short(central.size); short(central.size)
            int((offset - start).toInt()); int(start.toInt()); short(0)
        }.toByteArray()
        write(end, end.size)
        fclose(out)
    }

    private fun header(name: String, crc: ULong, size: Long) {
        require(offset + size < 0xFFFF_FFFFL) { "La copia no cabe en un zip normal (4 GB)" }
        val nameBytes = name.encodeToByteArray()
        val local = Bytes().apply {
            int(0x04034b50); short(10); short(0x0800); short(0); short(0); short(0x21)
            int(crc.toInt()); int(size.toInt()); int(size.toInt()); short(nameBytes.size); short(0)
            bytes(nameBytes)
        }.toByteArray()
        central += Bytes().apply {
            int(0x02014b50); short(20); short(10); short(0x0800); short(0); short(0); short(0x21)
            int(crc.toInt()); int(size.toInt()); int(size.toInt()); short(nameBytes.size); short(0); short(0)
            short(0); short(0); int(0); int(offset.toInt())
            bytes(nameBytes)
        }.toByteArray()
        write(local, local.size)
    }

    private fun readAll(path: String, onChunk: (Int) -> Unit) {
        val f = fopen(path, "rb") ?: error("No se puede leer $path")
        try {
            while (true) {
                val n = buffer.usePinned { fread(it.addressOf(0), 1u, buffer.size.convert(), f) }.toInt()
                if (n <= 0) break
                onChunk(n)
            }
        } finally {
            fclose(f)
        }
    }

    private fun write(bytes: ByteArray, n: Int) {
        if (n == 0) return
        val written = bytes.usePinned { fwrite(it.addressOf(0), 1u, n.convert(), out) }.toLong()
        check(written == n.toLong()) { "No se pudo escribir la copia" }
        offset += n
    }

    private fun crcOf(bytes: ByteArray, n: Int, start: ULong = 0UL): ULong =
        if (n == 0) start else bytes.usePinned { crc32(start.convert(), it.addressOf(0).reinterpret<UByteVar>(), n.convert()).convert() }

    private class Bytes {
        private val list = ArrayList<Byte>()
        fun short(v: Int) { list += (v and 0xFF).toByte(); list += ((v shr 8) and 0xFF).toByte() }
        fun int(v: Int) { short(v and 0xFFFF); short((v ushr 16) and 0xFFFF) }
        fun bytes(b: ByteArray) { b.forEach { list += it } }
        fun toByteArray() = list.toByteArray()
    }
}
