package com.marcmayol.tokimichi

import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.toInstant

/** Un modo de añadir: un círculo con su icono y el nombre debajo. */
@Composable
private fun CaptureTile(text: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val colors = palette
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(colors.soft), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, Modifier.size(26.dp), tint = colors.onSoft)
        }
        Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

/** Una fila de lista: el nombre a la izquierda, el valor a la derecha y la flecha, o una cruz para quitarlo. */
@Composable
private fun ListRow(label: String, value: String, onRemove: (() -> Unit)? = null, onClick: () -> Unit) {
    val colors = palette
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Text(
            value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = colors.muted,
            textAlign = TextAlign.End, maxLines = 2,
        )
        if (onRemove != null) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRemove), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, T.removePlace, Modifier.size(20.dp), tint = colors.muted)
            }
        } else {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.padding(end = 6.dp).size(22.dp), tint = colors.muted)
        }
    }
}

/**
 * Guardar un momento nuevo o editar uno que ya existe.
 * [momentId]: el que se edita. [day]: añadir a un día concreto, que puede ser pasado.
 */
@Composable
fun MomentScreen(
    repo: Repository, state: AppState, platform: Platform, snackbar: SnackbarHostState, padding: PaddingValues,
    experienceId: String, promptIndex: Int? = null, day: LocalDate? = null, momentId: String? = null,
    /** Al abrirse, baja hasta los botones de foto, galería, vídeo y voz: para añadir más a un momento. */
    toMedia: Boolean = false,
) {
    val colors = palette
    val existing = remember(momentId) { momentId?.let(repo::moment) }
    if (momentId != null && existing == null) return
    val prompt = existing?.prompt ?: promptIndex?.let { CHECK_IN_PROMPTS.getOrNull(it) }
    val zone = remember { TimeZone.currentSystemDefault() }
    val today = remember { currentDay(zone = zone) }
    // La hora siempre se puede elegir: lo de la comida se apunta a menudo cuando ya ha pasado.
    val pastDay = day?.takeIf { it != today }
    val base: PlaceTime = remember(momentId, day) {
        existing?.time ?: pastDay?.let { date ->
            val sameDay = repo.moments(experienceId).firstOrNull { it.time.local.date == date }?.time
            val reference = sameDay ?: PlaceTime.at(Clock.System.now(), zone)
            PlaceTime(
                LocalDateTime(date.year, date.monthNumber, date.dayOfMonth, 12, 0).toInstant(
                    UtcOffset(hours = reference.utcOffsetMinutes / 60, minutes = reference.utcOffsetMinutes % 60),
                ),
                reference.timeZoneId, reference.utcOffsetMinutes,
            )
        } ?: PlaceTime.at(Clock.System.now(), zone)
    }
    // Hoy y sin tocar la hora: se guarda la del momento de pulsar Guardar.
    val nowByDefault = existing == null && pastDay == null
    var body by rememberSaveable { mutableStateOf(existing?.body.orEmpty()) }
    // Como texto: lo escrito y lo grabado sobreviven si el sistema cierra la app.
    var drafts by rememberSaveable {
        mutableStateOf(
            existing?.attachments.orEmpty().map {
                NewAttachment(it.relativePath, it.kind, it.mimeType, it.sizeBytes, it.durationMs, it.place).encode()
            },
        )
    }
    val startHour = base.local.hour
    val startMinute = base.local.minute
    var hour by rememberSaveable { mutableStateOf(startHour) }
    var minute by rememberSaveable { mutableStateOf(startMinute) }
    var recording by remember { mutableStateOf(false) }
    // Cuántas fotos y vídeos de la galería se están copiando aún (0 = ninguna).
    var copying by remember { mutableStateOf(0) }
    var confirmDelete by remember { mutableStateOf(false) }
    // Dónde pasó, puesto a mano. En partes sueltas para que sobreviva si el sistema cierra la app.
    var placeLat by rememberSaveable { mutableStateOf(existing?.place?.point?.latitude) }
    var placeLon by rememberSaveable { mutableStateOf(existing?.place?.point?.longitude) }
    var placeName by rememberSaveable { mutableStateOf(existing?.place?.name) }
    val place = GeoPoint.of(placeLat, placeLon)?.let { MomentPlace(it, placeName) }
    val setPlace: (MomentPlace?) -> Unit = {
        placeLat = it?.point?.latitude
        placeLon = it?.point?.longitude
        placeName = it?.name
    }
    var pickingPlace by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    val files = drafts.map(::decodeAttachment)
    val alreadySaved = remember(momentId) { existing?.attachments.orEmpty().map { it.relativePath }.toSet() }
    val scope = rememberCoroutineScope()
    val add: (List<NewAttachment>) -> Unit = { picked -> drafts = drafts + picked.map { it.encode() } }

    // Un sitio compartido desde Google Maps a Tokimichi va al momento que está abierto.
    // Se recoge en un flujo: si dependiera del texto, retirarlo cancelaría la búsqueda del enlace corto a medias.
    LaunchedEffect(Unit) {
        snapshotFlow { platform.sharedText }.filterNotNull().collect { shared ->
            platform.consumeSharedText()
            val found = resolvePlace(platform, shared)
            if (found != null) {
                setPlace(found)
                pickingPlace = false
            }
            launch { snackbar.showSnackbar(if (found != null) T.placeArrived else T.placeNotFound) }
        }
    }

    // Al cerrar, el audio se calla y no se deja el micrófono abierto.
    DisposableEffect(Unit) {
        onDispose {
            platform.stopPlayback()
            platform.discardVoice()
        }
    }

    val save: () -> Unit = {
        if (copying == 0 && (body.isNotBlank() || files.isNotEmpty() || place != null)) {
            val untouched = hour == startHour && minute == startMinute
            val chosen = if (nowByDefault && untouched) null else base.atClock(hour, minute)
            if (existing != null) {
                repo.updateMoment(existing.id, body, base.atClock(hour, minute).instant, files, place)
            } else {
                repo.addMoment(experienceId, body, null, prompt, files, zone, chosen, place)
            }
            state.back()
        }
    }
    // «Japón · Hoy, 21 de noviembre»: a qué experiencia y a qué día va lo que escribes.
    val context = remember(experienceId) {
        listOfNotNull(repo.experience(experienceId)?.title, T.relativeDate(base.local.date, today)).joinToString(" · ")
    }
    var pickingTime by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    // Dónde quedan los botones de añadir, para bajar hasta ellos si se viene a eso.
    var mediaTop by remember { mutableStateOf<Int?>(null) }
    val gap = with(LocalDensity.current) { 16.dp.roundToPx() }
    LaunchedEffect(mediaTop) {
        val top = mediaTop
        if (toMedia && top != null) scroll.animateScrollTo((top - gap).coerceAtLeast(0))
    }

    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(scroll)
            // Mientras se graba, los lectores de pantalla no deben llegar a lo que queda debajo.
            .then(if (recording) Modifier.clearAndSetSemantics { } else Modifier)
            .padding(24.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // La barra: cerrar, dónde va esto y Guardar, siempre a mano aunque el texto sea largo.
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(Icons.Rounded.Close, T.close) { state.back() }
            Text(
                context, Modifier.weight(1f).padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 2,
            )
            // Mientras se copian, Guardar esperaría: lo copiado quedaría fuera del momento.
            PillButton(T.save, wide = true, onClick = save)
        }
        ScreenTitle(prompt ?: if (existing != null) T.editMoment else T.momentQuestion)
        OutlinedTextField(
            body, { body = it }, Modifier.fillMaxWidth(), minLines = 6,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = { Text(T.momentHint, style = MaterialTheme.typography.bodyLarge, color = colors.muted) },
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.card, unfocusedContainerColor = colors.card,
                focusedBorderColor = colors.line, unfocusedBorderColor = colors.card,
                cursorColor = colors.ink,
            ),
        )
        // Los cuatro modos de añadir, en una fila de círculos con su nombre debajo.
        Row(Modifier.fillMaxWidth().onGloballyPositioned { if (mediaTop == null) mediaTop = it.positionInParent().y.toInt() }) {
            CaptureTile(T.takePhoto, Icons.Rounded.PhotoCamera, Modifier.weight(1f)) { platform.takePhoto(add) }
            CaptureTile(T.fromGallery, Icons.Rounded.PhotoLibrary, Modifier.weight(1f)) {
                platform.pickFromGallery({ copying = it }) { picked ->
                    copying = 0
                    add(picked)
                }
            }
            CaptureTile(T.recordVideo, Icons.Rounded.Videocam, Modifier.weight(1f)) { platform.recordVideo(add) }
            CaptureTile(T.recordVoice, Icons.Rounded.Mic, Modifier.weight(1f)) {
                platform.stopPlayback()
                platform.startVoice { ok ->
                    recording = ok
                    if (!ok) scope.launch { snackbar.showSnackbar(T.needMicrophone) }
                }
            }
        }
        if (copying > 0) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(24.dp), color = colors.ink, strokeWidth = 3.dp)
                Text(T.copying(copying), style = MaterialTheme.typography.bodyLarge)
            }
        }
        files.forEach { file ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.card).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (file.kind == AttachmentKind.AUDIO) {
                    VoicePlayerRow(file.relativePath, file.durationMs, platform, Modifier.weight(1f))
                } else {
                    AsyncImage(
                        platform.fileUri(file.relativePath), contentDescription = null,
                        Modifier.size(72.dp).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button) {
                            viewing = files.filter { it.kind != AttachmentKind.AUDIO }.indexOfFirst { it.relativePath == file.relativePath }
                        },
                        contentScale = ContentScale.Crop,
                    )
                    Text(if (file.kind == AttachmentKind.VIDEO) T.recordVideo else T.takePhoto, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                }
                QuietButton(T.remove) {
                    drafts = drafts.filterNot { decodeAttachment(it).relativePath == file.relativePath }
                    // Lo que ya estaba guardado no se borra hasta pulsar Guardar: se puede cancelar.
                    if (file.relativePath !in alreadySaved) repo.discardFile(file.relativePath)
                }
            }
        }
        // La hora y el sitio, como filas de lista: se tocan para cambiarlos.
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(colors.card)) {
            ListRow(T.time, "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}") { pickingTime = true }
            HorizontalDivider(Modifier.padding(start = 16.dp), color = colors.line)
            if (place == null) {
                ListRow(T.placeShort, T.add) { pickingPlace = true }
            } else {
                ListRow(T.placeShort, place.shownName(), onRemove = { setPlace(null) }) { platform.openMap(place.point, place.title()) }
            }
        }
        if (existing != null) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                QuietButton(T.deleteMoment) { confirmDelete = true }
            }
        }
    }
    if (recording) {
        RecorderOverlay(state, platform, padding) { file ->
            recording = false
            file?.let { add(listOf(it)) }
        }
    }
    viewing?.let { index ->
        val items = files.filter { it.kind != AttachmentKind.AUDIO }.map { ViewerItem(it.relativePath, it.kind, it.place, null) }
        MediaViewer(items, index, platform, state) { viewing = null }
    }
    if (pickingTime) {
        AlertDialog(
            onDismissRequest = { pickingTime = false },
            containerColor = colors.card,
            title = { Text(T.time, style = MaterialTheme.typography.titleMedium) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("−", false, Modifier.width(44.dp), container = colors.background) { hour = (hour + 23) % 24 }
                    Text(hour.toString().padStart(2, '0'), style = MaterialTheme.typography.titleMedium)
                    Chip("+", false, Modifier.width(44.dp), container = colors.background) { hour = (hour + 1) % 24 }
                    Text(":", style = MaterialTheme.typography.titleMedium)
                    Chip("−", false, Modifier.width(44.dp), container = colors.background) { minute = (minute + 55) % 60 }
                    Text(minute.toString().padStart(2, '0'), style = MaterialTheme.typography.titleMedium)
                    Chip("+", false, Modifier.width(44.dp), container = colors.background) { minute = (minute + 5) % 60 }
                }
            },
            confirmButton = { TextButton({ pickingTime = false }) { Text(T.done, style = MaterialTheme.typography.labelLarge) } },
        )
    }
    if (pickingPlace) {
        PlacePicker(platform, onPicked = { setPlace(it); pickingPlace = false }) { pickingPlace = false }
    }
    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = colors.card,
            title = { Text(T.confirmDelete, style = MaterialTheme.typography.titleMedium) },
            text = { Text(T.confirmDeleteBody, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton({
                    repo.deleteMoment(existing.id)
                    confirmDelete = false
                    state.back()
                }) { Text(T.delete, style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton({ confirmDelete = false }) { Text(T.cancel, style = MaterialTheme.typography.labelLarge) }
            },
        )
    }
}
