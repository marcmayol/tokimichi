package com.marcmayol.tokimichi

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.roundToLong

/** Una foto o un vídeo que se puede ver en grande, con cuándo y dónde se hizo si se sabe. */
data class ViewerItem(
    val relativePath: String,
    val kind: AttachmentKind,
    val place: GeoPoint?,
    val time: PlaceTime?,
)

// Lo que no sabe dónde se hizo (lo de la galería en Android) toma la ubicación del momento.
internal fun Moment.viewerItems(): List<ViewerItem> =
    attachments.filter { it.kind != AttachmentKind.AUDIO }.map { ViewerItem(it.relativePath, it.kind, it.place ?: place?.point, time) }

/**
 * Las fotos y los vídeos a pantalla completa. Se pasa de uno a otro deslizando y las fotos se amplían
 * con dos dedos o con dos toques. Abajo, cuándo y dónde, con el mapa a un toque.
 */
@Composable
internal fun MediaViewer(items: List<ViewerItem>, start: Int, platform: Platform, state: AppState, onClose: () -> Unit) {
    if (items.isEmpty()) return
    // El botón atrás del sistema cierra el visor, no la pantalla de debajo.
    DisposableEffect(Unit) {
        state.backInterceptor = {
            onClose()
            true
        }
        onDispose { state.backInterceptor = null }
    }
    val pager = rememberPagerState(initialPage = start.coerceIn(0, items.lastIndex)) { items.size }
    var zoomed by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { items[it].relativePath }) { page ->
            val item = items[page]
            if (item.kind == AttachmentKind.VIDEO) {
                VideoPage(item, platform)
            } else {
                ZoomableImage(platform.fileUri(item.relativePath), active = page == pager.currentPage) { zoomed = it }
            }
        }
        val item = items[pager.currentPage]
        Row(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f))
                    .clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = T.close, tint = Color.White)
            }
            Spacer(Modifier.weight(1f))
            if (items.size > 1) {
                Text(
                    T.position(pager.currentPage + 1, items.size),
                    Modifier.clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = 0.5f)).padding(14.dp, 8.dp),
                    style = MaterialTheme.typography.labelLarge, color = Color.White,
                )
            }
        }
        if (!zoomed) {
            InfoPanel(item, platform, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun InfoPanel(item: ViewerItem, platform: Platform, modifier: Modifier) {
    Column(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)
            .clip(RoundedCornerShape(24.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(18.dp, 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item.time?.let { time ->
            Text("${T.dateWithYear(time.local.date)}, ${time.clock()}", style = MaterialTheme.typography.titleMedium, color = Color.White)
        }
        val place = item.place
        val pin = item.time?.let { "${T.dateWithYear(it.local.date)}, ${it.clock()}" } ?: "Tokimichi"
        // Discreto sobre la foto: el sitio es el botón del mapa (Maps o la app de navegación) y al lado,
        // solo el icono de compartir, que manda la foto o el vídeo. Los botones grandes de colores tapaban la foto.
        val glass = Color.White.copy(alpha = 0.16f)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (place == null) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(T.noPlace, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.75f))
                    if (!platform.galleryKeepsPlace) {
                        Text(T.galleryNoPlace, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.6f))
                    }
                }
            } else {
                Row(
                    Modifier.weight(1f, fill = false).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(glass)
                        .clickable(role = Role.Button, onClickLabel = T.openMap) { platform.openMap(place, pin) }
                        .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Place, contentDescription = null, Modifier.size(20.dp), tint = Gold)
                    Text(place.label(), style = MaterialTheme.typography.bodyMedium, color = Color.White)
                }
            }
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(glass)
                    .clickable(role = Role.Button) { platform.shareMedia(item.relativePath, item.kind, place, pin) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Share, contentDescription = T.sharePlace, Modifier.size(20.dp), tint = Color.White)
            }
        }
    }
}

@Composable
private fun VideoPage(item: ViewerItem, platform: Platform) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        AsyncImage(platform.fileUri(item.relativePath), contentDescription = T.video, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(palette.primary)
                .clickable(role = Role.Button) { platform.playVideo(item.relativePath) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = T.playVideo, Modifier.size(52.dp), tint = palette.onPrimary)
        }
    }
}

/**
 * Una foto que se amplía con dos dedos o con dos toques. Con la foto ampliada, un dedo la mueve; sin
 * ampliar, deslizar pasa a la siguiente (por eso solo se consumen los gestos de zoom).
 */
@Composable
private fun ZoomableImage(uri: String, active: Boolean, onZoomed: (Boolean) -> Unit) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    fun clamp(o: Offset, s: Float): Offset {
        val maxX = size.width * (s - 1f) / 2f
        val maxY = size.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }
    // Al pasar a otra foto, la anterior vuelve a su tamaño.
    LaunchedEffect(active) {
        if (!active) {
            scale = 1f
            offset = Offset.Zero
        }
    }
    LaunchedEffect(scale > 1f, active) { if (active) onZoomed(scale > 1f) }
    Box(
        Modifier.fillMaxSize().clipToBounds().onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { tap ->
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                        // Se acerca al punto tocado.
                        val center = Offset(size.width / 2f, size.height / 2f)
                        offset = clamp((center - tap) * (scale - 1f), scale)
                    }
                })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, 5f)
                            offset = if (scale <= 1f) Offset.Zero else clamp(offset + event.calculatePan(), scale)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    // Casi sin ampliar es sin ampliar: si no, el panel no vuelve y no se puede pasar de foto.
                    if (scale < 1.15f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            uri, contentDescription = T.photoLabel,
            Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
            contentScale = ContentScale.Fit,
        )
    }
}

/** «39,56960° N · 2,65020° E»: con cinco decimales se llega a un metro, de sobra para volver. */
internal fun GeoPoint.label(): String =
    "${degrees(latitude)} ${if (latitude >= 0) T.north else T.south} · ${degrees(longitude)} ${if (longitude >= 0) T.east else T.west}"

private fun degrees(value: Double): String = "${decimal(abs(value), T.decimalSeparator)}°"

/** Sin notación científica: Double.toString daría «1.0E-5» cerca del ecuador o de Greenwich. */
private fun decimal(value: Double, separator: String): String {
    val scaled = (abs(value) * 100_000).roundToLong()
    val sign = if (value < 0 && scaled != 0L) "-" else ""
    return "$sign${scaled / 100_000}$separator${(scaled % 100_000).toString().padStart(5, '0')}"
}

/** «39.56960,2.65020», como lo entienden los mapas. */
fun GeoPoint.query(): String = "${decimal(latitude, ".")},${decimal(longitude, ".")}"

/** Un enlace que abre el punto en cualquier móvil u ordenador, tenga la app de mapas que tenga. */
fun GeoPoint.mapsLink(): String = "https://www.google.com/maps/search/?api=1&query=${query()}"
