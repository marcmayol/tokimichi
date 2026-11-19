package com.marcmayol.tokimichi

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import platform.AVFoundation.AVMetadataCommonKeyLocation
import platform.AVFoundation.AVMetadataItem
import platform.AVFoundation.AVURLAsset
import platform.AVFoundation.commonMetadata
import platform.AVFoundation.commonKey
import platform.AVFoundation.stringValue
import platform.CoreLocation.CLLocation
import platform.CoreLocation.CLLocationManager
import platform.CoreLocation.CLLocationManagerDelegateProtocol
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedAlways
import platform.CoreLocation.kCLAuthorizationStatusAuthorizedWhenInUse
import platform.CoreLocation.kCLAuthorizationStatusNotDetermined
import platform.CoreLocation.kCLLocationAccuracyBest
import platform.Foundation.NSDate
import platform.Foundation.NSDictionary
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.timeIntervalSinceDate
import platform.darwin.NSObject

/**
 * Dónde está el iPhone ahora, para lo que se hace desde la app, y dónde se hizo lo que llega de la
 * galería, leído del propio archivo. Todo en el hilo principal, como pide CoreLocation.
 */
@OptIn(ExperimentalForeignApi::class)
object IosPlace {
    // Perezoso: leer la ubicación de un archivo (desde otro hilo) no debe crear el gestor fuera del principal.
    private val manager by lazy {
        CLLocationManager().also {
            it.delegate = delegate
            it.desiredAccuracy = kCLLocationAccuracyBest
        }
    }
    private var waiting = mutableListOf<CompletableDeferred<GeoPoint?>>()
    private var onAuthorization: ((Boolean) -> Unit)? = null

    private val delegate = object : NSObject(), CLLocationManagerDelegateProtocol {
        override fun locationManager(manager: CLLocationManager, didUpdateLocations: List<*>) {
            val point = (didUpdateLocations.lastOrNull() as? CLLocation)?.toPoint()
            finish(point)
        }

        override fun locationManager(manager: CLLocationManager, didFailWithError: NSError) {
            AppLog.w("ubicacion", "No llegó la ubicación: ${didFailWithError.localizedDescription}")
            finish(null)
        }

        override fun locationManagerDidChangeAuthorization(manager: CLLocationManager) {
            if (manager.authorizationStatus == kCLAuthorizationStatusNotDetermined) return
            val callback = onAuthorization ?: return
            onAuthorization = null
            callback(granted)
        }
    }

    val granted: Boolean
        get() = manager.authorizationStatus.let { it == kCLAuthorizationStatusAuthorizedWhenInUse || it == kCLAuthorizationStatusAuthorizedAlways }

    val undecided: Boolean
        get() = manager.authorizationStatus == kCLAuthorizationStatusNotDetermined

    /** Pregunta si hace falta. [then] recibe si hay permiso, ya sin el diálogo delante. */
    fun ask(then: (Boolean) -> Unit) {
        if (!undecided) {
            then(granted)
            return
        }
        onAuthorization = then
        manager.requestWhenInUseAuthorization()
    }

    /** Null sin permiso o si no llega en unos segundos: lo hecho se guarda igual. */
    suspend fun current(): GeoPoint? {
        if (!granted) return null
        // Una posición de hace un par de minutos vale: quien hace una foto no se ha ido lejos.
        manager.location?.takeIf { -(it.timestamp.timeIntervalSinceDate(NSDate())) < 120.0 }?.toPoint()?.let { return it }
        val result = CompletableDeferred<GeoPoint?>()
        waiting += result
        manager.requestLocation()
        return withTimeoutOrNull(10_000) { result.await() }
    }

    private fun finish(point: GeoPoint?) {
        val all = waiting
        waiting = mutableListOf()
        all.forEach { it.complete(point) }
    }

    private fun CLLocation.toPoint(): GeoPoint? =
        if (horizontalAccuracy < 0) null else coordinate.useContents { GeoPoint.of(latitude, longitude) }

    /** El GPS del EXIF: grados sin signo y una letra que dice el hemisferio. */
    fun fromPhotoProperties(props: NSDictionary?): GeoPoint? {
        val gps = props?.objectForKey("{GPS}") as? NSDictionary ?: return null
        val lat = (gps.objectForKey("Latitude") as? NSNumber)?.doubleValue ?: return null
        val lon = (gps.objectForKey("Longitude") as? NSNumber)?.doubleValue ?: return null
        val south = (gps.objectForKey("LatitudeRef") as? String) == "S"
        val west = (gps.objectForKey("LongitudeRef") as? String) == "W"
        return GeoPoint.of(if (south) -lat else lat, if (west) -lon else lon)
    }

    /** Los vídeos del iPhone guardan la ubicación como texto ISO 6709 en sus metadatos. */
    fun fromVideo(path: String): GeoPoint? = runCatching {
        val asset = AVURLAsset(uRL = NSURL.fileURLWithPath(path), options = null)
        val item = asset.commonMetadata.filterIsInstance<AVMetadataItem>().firstOrNull { it.commonKey == AVMetadataCommonKeyLocation }
        GeoPoint.parseIso6709(item?.stringValue)
    }.getOrNull()
}
