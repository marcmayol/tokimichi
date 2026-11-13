package com.marcmayol.tokimichi

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Copia automática de todo en un archivo que el usuario elige, normalmente en su Google Drive, con el
 * selector de archivos del sistema. Así no hace falta cuenta ni permiso de Google aparte: el permiso es
 * el de escribir en ese archivo, que se da al elegirlo y se quita al desactivar la copia en Ajustes.
 * Las fotos van en WebP, a 2048 px de lado como mucho, para que la copia pese poco; vídeos y audios,
 * tal cual. Solo se escribe cuando algo ha cambiado desde la última copia.
 */
object DriveCopy {
    private const val PREFS = "copia_drive"
    private const val KEY_URI = "uri"
    private const val KEY_NAME = "nombre"
    private const val KEY_LAST_AT = "ultima"
    private const val KEY_LAST_SIZE = "tamano"
    private const val KEY_SIGNATURE = "firma"
    private const val KEY_FAILURE = "fallo"
    private const val WORK_NIGHTLY = "copia_drive_diaria"
    private const val WORK_SOON = "copia_drive_pronto"

    private const val MAX_SIDE = 2048
    private const val WEBP_QUALITY = 80

    private val _status = MutableStateFlow(DriveCopyStatus())
    val status: StateFlow<DriveCopyStatus> = _status
    private val running = Mutex()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Lee lo guardado. Llamar al arrancar, antes de pintar Ajustes. */
    fun load(context: Context) {
        val p = prefs(context)
        _status.value = DriveCopyStatus(
            fileName = p.getString(KEY_URI, null)?.let { p.getString(KEY_NAME, null) ?: "" },
            running = running.isLocked,
            lastCopyAt = p.getLong(KEY_LAST_AT, 0L).takeIf { it > 0 }?.let(Instant::fromEpochMilliseconds),
            lastSizeBytes = p.getLong(KEY_LAST_SIZE, 0L).takeIf { it > 0 },
            failed = p.getString(KEY_FAILURE, null)?.let { name -> DriveCopyFailure.entries.firstOrNull { it.name == name } },
        )
    }

    /** El archivo recién elegido: se guarda el permiso para poder escribir en él siempre, y se copia ya. */
    fun enable(context: Context, uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        prefs(context).edit()
            .putString(KEY_URI, uri.toString())
            .putString(KEY_NAME, name ?: T.backupFileName)
            .remove(KEY_SIGNATURE)
            .remove(KEY_FAILURE)
            .remove(KEY_LAST_AT)
            .remove(KEY_LAST_SIZE)
            .apply()
        load(context)
        schedule(context)
        copySoon(context, delayMinutes = 0)
    }

    /** Deja de copiar y suelta el permiso. El archivo se queda donde estaba. */
    fun disable(context: Context) {
        val p = prefs(context)
        p.getString(KEY_URI, null)?.let { stored ->
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(stored), flags) }
        }
        p.edit().clear().apply()
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NIGHTLY)
        WorkManager.getInstance(context).cancelUniqueWork(WORK_SOON)
        load(context)
    }

    /** Una vez al día, aunque no se abra la app. Si ya estaba programada, no se toca. */
    fun schedule(context: Context) {
        if (prefs(context).getString(KEY_URI, null) == null) return
        val request = PeriodicWorkRequestBuilder<DriveCopyWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NIGHTLY, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * Al salir de la app o al terminar una subida: una copia en unos minutos, por si se ha guardado algo.
     * Si no ha cambiado nada, no escribe.
     */
    fun copySoon(context: Context, delayMinutes: Long = 2) {
        if (prefs(context).getString(KEY_URI, null) == null) return
        val request = OneTimeWorkRequestBuilder<DriveCopyWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .build()
        val policy = if (delayMinutes == 0L) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_SOON, policy, request)
    }

    /** «Copiar ahora»: escribe aunque no haya cambios. */
    fun copyNow(context: Context) {
        if (prefs(context).getString(KEY_URI, null) == null) return
        prefs(context).edit().remove(KEY_SIGNATURE).apply()
        copySoon(context, delayMinutes = 0)
    }

    /** Hace la copia si hace falta. Devuelve false solo si hay que reintentar más tarde. */
    suspend fun run(context: Context): Boolean = running.withLock {
        val p = prefs(context)
        val target = p.getString(KEY_URI, null)?.let(Uri::parse) ?: return@withLock true
        val repo = Graph.repository(context)
        val media = Graph.media(context)
        _status.value = _status.value.copy(running = true)
        try {
            withContext(Dispatchers.IO) {
                val photos = repo.photoPaths()
                val name = { a: Attachment -> if (a.relativePath in photos) webpName(a.relativePath) else a.relativePath }
                val files = media.all().sortedBy { it.name }
                val signature = signature(repo.exportJson(exportedAt = null, fileName = name), files)
                if (signature == p.getString(KEY_SIGNATURE, null) && p.getString(KEY_FAILURE, null) == null) {
                    return@withContext true
                }
                // Primero un zip completo en el móvil; solo entonces se sobrescribe el de Drive.
                // Así un fallo a medias nunca deja una copia rota en lugar de la buena.
                val tmp = File(context.cacheDir, "copia_drive.zip")
                try {
                    tmp.outputStream().use { out ->
                        writeZip(out, repo.exportJson(fileName = name), files) { file ->
                            // Una foto que no se puede convertir va tal cual: mejor pesada que perdida.
                            val webp = if (file.name in photos) runCatching { webpBytes(file) }.getOrNull() else null
                            if (webp != null) webpName(file.name) to webp else file.name to null
                        }
                    }
                    val written = try {
                        val out = context.contentResolver.openOutputStream(target, "wt")
                            ?: context.contentResolver.openOutputStream(target, "w")
                        out?.use { o -> tmp.inputStream().use { it.copyTo(o) } } != null
                    } catch (_: SecurityException) {
                        fail(context, DriveCopyFailure.NO_ACCESS)
                        return@withContext true
                    } catch (_: java.io.FileNotFoundException) {
                        // El archivo se ha borrado o movido en Drive: hay que volver a elegirlo.
                        fail(context, DriveCopyFailure.NO_ACCESS)
                        return@withContext true
                    }
                    if (!written) {
                        fail(context, DriveCopyFailure.WRITE)
                        return@withContext false
                    }
                    p.edit()
                        .putString(KEY_SIGNATURE, signature)
                        .putLong(KEY_LAST_AT, System.currentTimeMillis())
                        .putLong(KEY_LAST_SIZE, tmp.length())
                        .remove(KEY_FAILURE)
                        .apply()
                    true
                } finally {
                    tmp.delete()
                }
            }
        } catch (_: Exception) {
            fail(context, DriveCopyFailure.WRITE)
            false
        } finally {
            // Aún dentro del cerrojo: load() lo vería cogido y diría que sigue copiando.
            load(context)
            _status.value = _status.value.copy(running = false)
        }
    }

    private fun fail(context: Context, failure: DriveCopyFailure) {
        prefs(context).edit().putString(KEY_FAILURE, failure.name).apply()
    }

    private fun webpName(name: String) = name.substringBeforeLast('.') + ".webp"

    /** Lo que se copia: el contenido de la base de datos y cada archivo con su tamaño y su fecha. */
    private fun signature(json: String, files: List<File>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(json.toByteArray())
        files.forEach { digest.update("${it.name}|${it.length()}|${it.lastModified()}\n".toByteArray()) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * El mismo formato que «Guardar una copia»: experiencias.json y la carpeta media/. Compresión rápida:
     * fotos, vídeos y audios ya van comprimidos y apretar más solo gasta batería.
     */
    fun writeZip(
        out: OutputStream,
        json: String,
        files: List<File>,
        entry: (File) -> Pair<String, ByteArray?> = { it.name to null },
    ) {
        ZipOutputStream(out.buffered()).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry("experiencias.json"))
            zip.write(json.toByteArray())
            zip.closeEntry()
            files.forEach { file ->
                // [entry] da el nombre y, si cambia, el contenido; si no, el archivo va tal cual.
                val (name, bytes) = entry(file)
                zip.putNextEntry(ZipEntry("media/$name"))
                if (bytes != null) zip.write(bytes) else file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** La foto girada como se ve, a [MAX_SIDE] px de lado como mucho, en WebP. */
    fun webpBytes(file: File): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "No es una imagen" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("No se pudo leer la foto")
        val matrix = Matrix()
        val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        if (scale < 1f) matrix.postScale(scale, scale)
        val rotation = runCatching {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (rotation != 0f) matrix.postRotate(rotation)
        val bitmap = if (matrix.isIdentity) decoded else
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        try {
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
            else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            val out = java.io.ByteArrayOutputStream()
            check(bitmap.compress(format, WEBP_QUALITY, out)) { "No se pudo pasar a WebP" }
            return out.toByteArray()
        } finally {
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
        }
    }
}

class DriveCopyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        if (DriveCopy.run(applicationContext)) Result.success() else Result.retry()
}
