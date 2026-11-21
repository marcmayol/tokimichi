package com.marcmayol.tokimichi

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.MapKit.MKLocalSearch
import platform.MapKit.MKLocalSearchRequest
import platform.MapKit.MKMapItem
import kotlin.coroutines.resume

/** Busca sitios por nombre o dirección con MapKit: el buscador de Mapas de Apple, sin claves. */
internal object IosPlaceSearch {
    @OptIn(ExperimentalForeignApi::class)
    suspend fun find(query: String): List<PlaceHit> = withTimeoutOrNull(10_000) {
        suspendCancellableCoroutine { cont ->
            val request = MKLocalSearchRequest().apply { naturalLanguageQuery = query }
            val search = MKLocalSearch(request)
            search.startWithCompletionHandler { response, error ->
                if (error != null) AppLog.w("mapa", "El buscador no ha respondido: ${error.localizedDescription}")
                val hits = response?.mapItems.orEmpty().take(5).mapNotNull { item ->
                    val mapItem = item as? MKMapItem ?: return@mapNotNull null
                    val placemark = mapItem.placemark
                    val point = placemark.coordinate.useContents { GeoPoint.of(latitude, longitude) } ?: return@mapNotNull null
                    val detail = listOfNotNull(placemark.thoroughfare, placemark.locality, placemark.country)
                        .joinToString(", ").takeIf { it.isNotEmpty() }
                    PlaceHit(MomentPlace(point, (mapItem.name ?: placemark.locality)?.take(80)), detail)
                }
                if (cont.isActive) cont.resume(hits)
            }
            cont.invokeOnCancellation { search.cancel() }
        }
    }.orEmpty()
}
