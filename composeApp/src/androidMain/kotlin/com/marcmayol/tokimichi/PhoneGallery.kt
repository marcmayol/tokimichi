package com.marcmayol.tokimichi

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.ExifInterface
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlin.math.abs

/**
 * Copia en la galería del móvil, en el álbum «Tokimichi», lo hecho con la cámara de la app. Así se
 * puede compartir desde cualquier app. Las fotos llevan dentro dónde se hicieron.
 */
object PhoneGallery {
    /** Desde Android 10 no hace falta permiso para guardar lo propio; antes se deja estar. */
    val available: Boolean get() = Build.VERSION.SDK_INT >= 29

    fun save(context: Context, file: File, kind: AttachmentKind, place: GeoPoint?) {
        if (!available || kind == AttachmentKind.AUDIO || !file.exists()) return
        runCatching {
            val source = if (kind == AttachmentKind.PHOTO && place != null) withGps(context, file, place) else file
            try {
                insert(context, source, kind, file.name)
            } finally {
                if (source != file) source.delete()
            }
        }.onFailure { AppLog.e("galeria", "No se pudo guardar en la galería", it) }
    }

    /** Una imagen hecha en la app (las diapositivas de un montaje), como JPEG en «Pictures/Tokimichi». */
    fun saveImage(context: Context, image: android.graphics.Bitmap, name: String): Boolean {
        if (!available) return false
        val resolver = context.contentResolver
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Tokimichi")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: error("La galería no ha dado sitio")
            try {
                resolver.openOutputStream(uri)?.use { image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } ?: error("Sin salida")
                resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        }.onFailure { AppLog.e("galeria", "No se pudo guardar el montaje", it) }.isSuccess
    }

    private fun insert(context: Context, source: File, kind: AttachmentKind, name: String) {
        val resolver = context.contentResolver
        val photo = kind == AttachmentKind.PHOTO
        val collection = if (photo) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Tokimichi_$name")
            put(MediaStore.MediaColumns.MIME_TYPE, if (photo) "image/jpeg" else "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, if (photo) "Pictures/Tokimichi" else "Movies/Tokimichi")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("La galería no ha dado sitio")
        try {
            resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } } ?: error("Sin salida")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    /** Una copia de la foto con el GPS en el EXIF; la de la app se queda como está. */
    private fun withGps(context: Context, file: File, place: GeoPoint): File {
        val copy = File(context.cacheDir, "galeria-${file.name}")
        file.copyTo(copy, overwrite = true)
        runCatching {
            val exif = ExifInterface(copy.path)
            exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE, dms(place.latitude))
            exif.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, if (place.latitude >= 0) "N" else "S")
            exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, dms(place.longitude))
            exif.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, if (place.longitude >= 0) "E" else "W")
            exif.saveAttributes()
        }.onFailure { AppLog.w("galeria", "No se pudo poner la ubicación en la foto: ${it.message}") }
        return copy
    }

    /** Grados, minutos y segundos como los quiere el EXIF: «39/1,46/1,12/1». */
    private fun dms(value: Double): String {
        val v = abs(value)
        val degrees = v.toInt()
        val minutesFull = (v - degrees) * 60
        val minutes = minutesFull.toInt()
        val seconds = Math.round((minutesFull - minutes) * 60 * 10_000)
        return "$degrees/1,$minutes/1,$seconds/10000"
    }
}

/** Lo que otra app ha compartido con Tokimichi (un sitio de Google Maps), hasta que lo recoge un momento. */
object SharedInbox {
    var text by mutableStateOf<String?>(null)
}

/**
 * Recibe lo compartido desde otra app y vuelve a Tokimichi tal como estaba. Si abriera la app aquí
 * mismo, quedaría una segunda copia dentro de Maps, sin el momento que se estaba escribiendo.
 */
class ShareReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.takeIf { it.action == Intent.ACTION_SEND }?.let {
            listOfNotNull(it.getStringExtra(Intent.EXTRA_SUBJECT), it.getStringExtra(Intent.EXTRA_TEXT)).joinToString("\n")
        }
        if (!text.isNullOrBlank()) SharedInbox.text = text
        startActivity(
            Intent(this, MainActivity::class.java)
                // CLEAR_TOP con SINGLE_TOP: reutiliza la pantalla que ya estaba abierta, con su momento a medias.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
