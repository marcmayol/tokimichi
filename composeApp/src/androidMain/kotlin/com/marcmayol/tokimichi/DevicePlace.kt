package com.marcmayol.tokimichi

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.coroutines.resume

/** Dónde está el móvil ahora, para las fotos, vídeos y notas de voz hechos desde la app. */
object DevicePlace {
    fun granted(context: Context): Boolean =
        listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION).any {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }

    /** Null sin permiso, con la ubicación apagada o si no llega en unos segundos: el archivo se guarda igual. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context): GeoPoint? {
        if (!granted(context)) return null
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        if (!LocationManagerCompat.isLocationEnabled(manager)) return null
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= 31 && manager.hasProvider(LocationManager.FUSED_PROVIDER)) add(LocationManager.FUSED_PROVIDER)
            if (manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }
        // Una posición de hace un par de minutos vale: quien hace una foto no se ha ido lejos.
        val recent = providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .filter { ageMillis(it) < 2 * 60_000 }
            .minByOrNull { it.accuracy }
        if (recent != null) return recent.toPoint()
        if (providers.isEmpty()) return null
        // Se pregunta a todos a la vez y gana el primero que contesta con algo. El fusionado solo
        // devuelve vacío en unos segundos si no hay wifi ni red móvil: entonces responde el GPS.
        val fresh = withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine { cont ->
                val signals = providers.map { CancellationSignal() }
                var pending = providers.size
                fun finish(location: Location?) {
                    if (!cont.isActive) return
                    pending--
                    if (location != null || pending == 0) {
                        signals.forEach { it.cancel() }
                        cont.resume(location)
                    }
                }
                cont.invokeOnCancellation { signals.forEach { it.cancel() } }
                providers.forEachIndexed { i, provider ->
                    runCatching {
                        LocationManagerCompat.getCurrentLocation(manager, provider, signals[i], ContextCompat.getMainExecutor(context), ::finish)
                    }.onFailure { finish(null) }
                }
            }
        }
        // Si no hay una nueva, la última conocida aunque sea vieja es mejor que nada... salvo que sea de otro día.
        return (fresh ?: providers.mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .filter { ageMillis(it) < 60 * 60_000 }
            .minByOrNull { it.accuracy })?.toPoint()
    }

    private fun ageMillis(location: Location): Long =
        (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000

    private fun Location.toPoint() = GeoPoint.of(latitude, longitude)

    /** Lo que dice el propio archivo: el GPS del EXIF en las fotos y la etiqueta de ubicación en los vídeos. */
    fun fromFile(file: File, kind: AttachmentKind): GeoPoint? = runCatching {
        when (kind) {
            AttachmentKind.PHOTO -> {
                val latLong = FloatArray(2)
                if (ExifInterface(file.path).getLatLong(latLong)) GeoPoint.of(latLong[0].toDouble(), latLong[1].toDouble()) else null
            }
            AttachmentKind.VIDEO -> MediaMetadataRetriever().run {
                try {
                    setDataSource(file.path)
                    GeoPoint.parseIso6709(extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION))
                } finally {
                    release()
                }
            }
            AttachmentKind.AUDIO -> null
        }
    }.getOrNull()
}
