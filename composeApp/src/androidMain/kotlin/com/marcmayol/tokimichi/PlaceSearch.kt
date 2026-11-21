package com.marcmayol.tokimichi

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/** Busca sitios por nombre o dirección con el Geocoder del móvil: sin claves ni servicios de pago. */
object PlaceSearch {
    suspend fun find(context: Context, query: String): List<PlaceHit> {
        if (!Geocoder.isPresent()) return emptyList()
        val geocoder = Geocoder(context, Locale.getDefault())
        val found = withTimeoutOrNull(10_000) {
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(query, 5, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) { if (cont.isActive) cont.resume(addresses.toList()) }
                            override fun onError(errorMessage: String?) {
                                AppLog.w("mapa", "El buscador no ha respondido: $errorMessage")
                                if (cont.isActive) cont.resume(emptyList())
                            }
                        })
                    }
                } else {
                    @Suppress("DEPRECATION")
                    withContext(Dispatchers.IO) { geocoder.getFromLocationName(query, 5).orEmpty() }
                }
            }.onFailure { AppLog.w("mapa", "No se ha podido buscar el sitio: ${it.message}") }.getOrNull()
        }.orEmpty()
        return found.mapNotNull { it.hit() }.distinctBy { it.place.point }
    }

    private fun Address.hit(): PlaceHit? {
        val point = GeoPoint.of(latitude.takeIf { hasLatitude() }, longitude.takeIf { hasLongitude() }) ?: return null
        val line = getAddressLine(0)
        // featureName a veces es solo el número del portal: entonces vale más el barrio o la ciudad.
        val name = featureName?.takeIf { f -> f.any { it.isLetter() } }
            ?: subLocality ?: locality ?: line?.substringBefore(',')
        return PlaceHit(MomentPlace(point, name?.trim()?.take(80)), line)
    }
}
