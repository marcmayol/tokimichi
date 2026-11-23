package com.marcmayol.tokimichi

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/** Cuánto mide la vista previa frente a la imagen de verdad: basta para verla y pesa poco. */
private const val PREVIEW = 0.45f

/** Una foto cargada a [size] píxeles de ancho, lista para pintarla en el lienzo; null si no se puede. */
private suspend fun slidePainter(context: PlatformContext, uri: Any, size: Int): Painter? = runCatching {
    val request = ImageRequest.Builder(context).data(uri).size(size).forCardCanvas().build()
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.asPainter(context)
}.getOrNull()

/**
 * El montaje: arriba las diapositivas como quedarán, debajo las plantillas y el botón de compartir.
 * Las plantillas Premium se pueden ver, pero no compartir hasta que se desbloqueen.
 */
@Composable
fun CarouselSheet(request: CarouselRequest, platform: Platform, onDone: () -> Unit) {
    val colors = palette
    val measurer = rememberTextMeasurer()
    val family = MaterialTheme.typography.bodyLarge.fontFamily
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    var template by remember { mutableStateOf(CarouselTemplate.CLASSIC) }
    var askPremium by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    // Lo que se dice tras guardar; se va solo a los pocos segundos.
    var notice by remember { mutableStateOf<String?>(null) }
    val previews = remember { mutableStateListOf<ImageBitmap>() }
    var total by remember { mutableStateOf(0) }
    val small = remember { mutableMapOf<String, Painter?>() }
    // El formato: diapositivas sueltas o álbum continuo. El estilo ([template]) vale para los dos.
    var continuous by remember { mutableStateOf(request.album) }
    // El álbum continuo: la tira (cada estilo pone sus huecos), qué foto va en cada uno y cuál se está cambiando.
    val album = remember(template) { AlbumPlanner.plan(request, template) }
    val choices = remember { mutableStateListOf<AlbumPhoto?>() }
    var picking by remember { mutableStateOf<Int?>(null) }
    val smallSize = (CarouselArt.WIDTH * PREVIEW * 1.5f).toInt()

    /** Carga en [into] las fotos de [photos] que falten; [size] dice a cuántos píxeles, según el hueco. */
    suspend fun load(into: MutableMap<String, Painter?>, photos: List<AlbumPhoto?>, size: (Int) -> Int) {
        photos.forEachIndexed { i, p ->
            val path = p?.attachment?.relativePath ?: return@forEachIndexed
            if (path !in into) into[path] = slidePainter(context, platform.fileUri(path), size(i))
        }
    }

    fun albumPage(page: Int, painters: Map<String, Painter?>, scale: Float, editing: Boolean): ImageBitmap =
        runCatching { AlbumArt.draw(page, album, template, choices.toList(), painters, measurer, family, colors, scale, editing) }
            .recoverCatching { AlbumArt.draw(page, album, template, choices.toList(), emptyMap(), measurer, family, colors, scale, editing) }
            .getOrElse { ImageBitmap(1, 1) }

    /** Pone [photo] en el hueco [slot] (o lo vacía) y vuelve a pintar las diapositivas que toca. */
    fun choose(slot: Int, photo: AlbumPhoto?) {
        choices[slot] = photo
        scope.launch {
            load(small, listOf(photo)) { smallSize }
            album.layout.slots[slot].pages().forEach { p -> if (p < previews.size) previews[p] = albumPage(p, small, PREVIEW, editing = true) }
        }
    }

    LaunchedEffect(template, colors, continuous) {
        previews.clear()
        if (continuous) {
            // Al cambiar de estilo se quedan las fotos elegidas si caben las mismas; si no, se reparten de nuevo.
            if (choices.size != album.layout.slots.size) { choices.clear(); choices.addAll(album.choices) }
            total = album.layout.pages
            load(small, choices.toList()) { smallSize }
            for (page in 0 until album.layout.pages) { previews += albumPage(page, small, PREVIEW, editing = true); yield() }
            return@LaunchedEffect
        }
        val slides = CarouselPlanner.plan(request, template)
        total = slides.size
        for (slide in slides) {
            slide.photos.forEach { p ->
                val path = p.attachment.relativePath
                if (path !in small) small[path] = slidePainter(context, platform.fileUri(path), (CarouselArt.WIDTH * PREVIEW * 1.5f).toInt())
            }
            previews += runCatching { CarouselArt.draw(slide, template, small, measurer, family, colors, PREVIEW) }
                .recoverCatching { CarouselArt.draw(slide, template, emptyMap(), measurer, family, colors, PREVIEW) }
                .getOrElse { ImageBitmap(1, 1) }
            yield()
        }
    }

    /** Las diapositivas a tamaño real y, con ellas, [then]: compartirlas o guardarlas. */
    fun render(then: (List<ImageBitmap>) -> Unit) {
        if (!template.free && !platform.premiumUnlocked) { askPremium = true; return }
        sharing = true
        scope.launch {
            if (continuous) {
                // Cada foto, al tamaño de su hueco: así no se cargan todas a lo grande.
                val full = mutableMapOf<String, Painter?>()
                val chosen = choices.toList()
                load(full, chosen) { i -> album.layout.slots[i].let { maxOf(it.width, it.height) }.toInt().coerceAtMost(CarouselArt.HEIGHT) }
                val images = (0 until album.layout.pages).map { yield(); albumPage(it, full, 1f, editing = false) }
                sharing = false
                then(images)
                return@launch
            }
            val slides = CarouselPlanner.plan(request, template)
            val full = mutableMapOf<String, Painter?>()
            val images = slides.map { slide ->
                slide.photos.forEach { p ->
                    val path = p.attachment.relativePath
                    if (path !in full) full[path] = slidePainter(context, platform.fileUri(path), CarouselArt.WIDTH)
                }
                yield()
                runCatching { CarouselArt.draw(slide, template, full, measurer, family, colors) }
                    .recoverCatching { CarouselArt.draw(slide, template, emptyMap(), measurer, family, colors) }
                    .getOrNull()
            }.filterNotNull()
            sharing = false
            then(images)
        }
    }

    fun save() = render { images ->
        platform.saveImages(images) { saved ->
            notice = if (saved > 0) T.montageSaved(saved) else T.montageNotSaved
            scope.launch { delay(3500); notice = null }
        }
    }

    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (continuous) T.album else T.montage, style = MaterialTheme.typography.headlineSmall)
                    Text(if (continuous) T.albumCount(total) else T.montageCount(total), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                }
                RoundIconButton(Icons.Rounded.Close, T.cancel, onClick = onDone)
            }

            // Las diapositivas, deslizando como en el carrusel de verdad.
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                LazyRow(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 22.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (continuous) 0.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(previews) { index, bitmap ->
                        Box(
                            Modifier.fillParentMaxWidth(0.8f).aspectRatio(4f / 5f)
                                .then(if (continuous) Modifier else Modifier.clip(RoundedCornerShape(14.dp))),
                        ) {
                            Image(
                                bitmap, contentDescription = "${index + 1} / $total",
                                Modifier.fillMaxSize().then(
                                    if (!continuous) Modifier
                                    else Modifier.pointerInput(index, album) {
                                        detectTapGestures { at ->
                                            val x = (index + at.x / size.width) * AlbumPlanner.W
                                            val y = at.y / size.height * AlbumPlanner.H
                                            album.layout.slotAt(x, y)?.let { picking = it }
                                        }
                                    },
                                ),
                            )
                            // Dónde se corta la tira de una diapositiva a la siguiente.
                            if (continuous && index > 0) {
                                Box(Modifier.align(Alignment.CenterStart).width(1.dp).fillMaxHeight().background(colors.ink.copy(alpha = 0.3f)))
                            }
                        }
                    }
                }
                if (previews.isEmpty()) CircularProgressIndicator(color = colors.ink)
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FormatChip(T.formatSlides, selected = !continuous) { continuous = false }
                FormatChip(T.formatAlbum, selected = continuous) { continuous = true }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CarouselTemplate.entries.forEach { option ->
                    TemplateChip(option, selected = option == template, locked = !option.free && !platform.premiumUnlocked) {
                        template = option
                    }
                }
            }

            if (continuous) {
                Text(T.albumHint, Modifier.fillMaxWidth().padding(horizontal = 22.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
            notice?.let {
                Text(it, Modifier.fillMaxWidth().padding(horizontal = 22.dp), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
            val locked = !template.free && !platform.premiumUnlocked
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (platform.canSaveImages) {
                    PillButton(
                        T.montageSave, Modifier.fillMaxHeight(), primary = false,
                        icon = if (locked) Icons.Rounded.Lock else Icons.Rounded.Download,
                    ) { if (!sharing) save() }
                }
                PillButton(
                    if (sharing) T.montagePreparing else if (continuous) T.albumShare else T.montageShare, Modifier.weight(1f).fillMaxHeight(),
                    icon = if (locked) Icons.Rounded.Lock else Icons.Rounded.Share,
                ) { if (!sharing) render { platform.shareImages(it) } }
            }
        }
    }

    picking?.let { slot ->
        AlbumPicker(album.all, choices.getOrNull(slot), platform, onDismiss = { picking = null }) { photo ->
            picking = null
            choose(slot, photo)
        }
    }

    if (askPremium) {
        AlertDialog(
            onDismissRequest = { askPremium = false },
            containerColor = colors.card,
            title = { Text(T.premiumSoonTitle, style = MaterialTheme.typography.titleMedium) },
            text = { Text(T.premiumSoon, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = { TextButton({ askPremium = false }) { Text(T.done, style = MaterialTheme.typography.labelLarge) } },
        )
    }
}

/** Para cambiar la foto de un hueco del álbum: todas las del montaje y, si ya tiene una, la opción de vaciarlo. */
@Composable
private fun AlbumPicker(all: List<AlbumPhoto>, current: AlbumPhoto?, platform: Platform, onDismiss: () -> Unit, onPick: (AlbumPhoto?) -> Unit) {
    val colors = palette
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(T.albumPick, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                RoundIconButton(Icons.Rounded.Close, T.cancel, onClick = onDismiss)
            }
            LazyVerticalGrid(
                GridCells.Adaptive(104.dp), Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(all) { photo ->
                    val shape = RoundedCornerShape(8.dp)
                    AsyncImage(
                        platform.fileUri(photo.attachment.relativePath), contentDescription = listOfNotNull(photo.title, photo.detail).joinToString(", "),
                        Modifier.aspectRatio(1f).clip(shape)
                            .then(if (photo.attachment == current?.attachment) Modifier.border(4.dp, colors.primary, shape) else Modifier)
                            .clickable(role = Role.Button) { onPick(photo) },
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            if (current != null) {
                PillButton(T.albumEmpty, Modifier.fillMaxWidth().padding(horizontal = 22.dp), primary = false) { onPick(null) }
            }
        }
    }
}

/** Diapositivas o álbum continuo: un botón con borde, relleno cuando está elegido. */
@Composable
private fun FormatChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = palette
    Text(
        text,
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp))
            .background(if (selected) colors.ink else colors.background)
            .border(1.5.dp, if (selected) colors.ink else colors.line, RoundedCornerShape(22.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        style = MaterialTheme.typography.labelLarge, color = if (selected) colors.background else colors.ink,
    )
}

/** Una plantilla para elegir: su nombre y, si es de Premium y no está desbloqueada, el candado. */
@Composable
private fun TemplateChip(template: CarouselTemplate, selected: Boolean, locked: Boolean, onClick: () -> Unit) {
    val colors = palette
    Row(
        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp))
            .background(if (selected) colors.primary else colors.card)
            .border(1.5.dp, if (selected) colors.primary else colors.line, RoundedCornerShape(24.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(T.template(template), style = MaterialTheme.typography.labelLarge, color = if (selected) colors.onPrimary else colors.ink)
        if (!template.free) {
            Spacer(Modifier.width(8.dp))
            if (locked) Icon(Icons.Rounded.Lock, T.premium, Modifier.size(18.dp), tint = if (selected) colors.onPrimary else colors.muted)
            else Text(T.premium, style = MaterialTheme.typography.labelSmall, color = if (selected) colors.onPrimary else colors.muted)
        }
    }
}
