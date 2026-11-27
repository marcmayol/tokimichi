package com.marcmayol.tokimichi

import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material.icons.rounded.FileUpload
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate

@Composable
fun ExperienceScreen(repo: Repository, state: AppState, platform: Platform, snackbar: SnackbarHostState, padding: PaddingValues, experienceId: String) {
    val stack = state.stack
    var version by remember { mutableStateOf(0) }
    val experience = remember(stack, version) { repo.experience(experienceId) } ?: return
    val moments = remember(stack, version) { repo.moments(experienceId) }
    val closed = remember(stack, version) { repo.closedDays(experienceId) }
    val cover = remember(stack, version) { repo.coverPhoto(experience) }
    // La app puede pasar la noche abierta: el día se vuelve a mirar mientras la pantalla sigue viva.
    var today by remember(experience.kind) { mutableStateOf(currentDay()) }
    LaunchedEffect(experience.kind) {
        while (true) {
            today = currentDay()
            delay(30_000)
        }
    }
    val keepsakes = remember(stack, version) { repo.keepsakes(experienceId) }
    val scope = rememberCoroutineScope()
    var confirmFinish by remember { mutableStateOf(false) }
    // Lo que se está viendo en grande: todas las fotos y vídeos del día abierto, y por cuál se empezó.
    var viewer by remember { mutableStateOf<Pair<List<ViewerItem>, Int>?>(null) }
    var sharing by remember { mutableStateOf<ShareRequest?>(null) }
    var montage by remember { mutableStateOf<CarouselRequest?>(null) }
    val hasVisuals = moments.any { m -> m.attachments.any { it.kind != AttachmentKind.AUDIO } }
    val notYet: () -> Unit = { scope.launch { snackbar.showSnackbar(T.comingSoon) } }
    val finished = experience.status == ExperienceStatus.COMPLETED
    val subtitle = if (finished) {
        T.finishedSummary(experience.startMonth(), experience.durationDays(), moments.size)
    } else {
        experience.progress(today)
    }
    // Preparada para otro día: no hay «hoy» que enseñar ni día que finalizar hasta que empiece.
    val notStarted = experience.notStartedYet(today)
    // Mientras se vive importa lo último: hoy arriba. Al releerlo, del primer día al último.
    val days = remember(moments, finished, today, notStarted) {
        val grouped = groupByDay(moments, experience.kind)
        if (finished) {
            grouped.reversed()
        } else if (experience.kind.continuous && grouped.isNotEmpty()) {
            grouped
        } else if (!notStarted && grouped.none { it.date == today }) {
            listOf(ExperienceDay(today, emptyList())) + grouped
        } else {
            grouped
        }
    }
    // Solo un día abierto a la vez. "" significa que los has cerrado todos.
    var openDay by rememberSaveable { mutableStateOf<String?>(null) }
    val open = when (openDay) {
        null -> days.firstOrNull()?.date
        "" -> null
        else -> LocalDate.parse(openDay!!)
    }
    // Al salir de la experiencia, el audio se calla.
    DisposableEffect(Unit) { onDispose { platform.stopPlayback() } }

    val upload = platform.importStatus()
    LaunchedEffect(upload?.finished, upload?.experienceId) {
        if (upload?.finished == true && upload.experienceId == experienceId) {
            platform.clearImportStatus()
            openDay = null
            version++
            // Desde el scope de la pantalla: al limpiar el estado, este efecto se reinicia.
            scope.launch { snackbar.showSnackbar(T.imported(upload.added, upload.failed, upload.undated)) }
        }
    }
    // Con la experiencia terminada, subir lo que ya está en el móvil va en una fila bajo la película y el álbum.
    val uploadButtons: @Composable () -> Unit = {
        if (upload != null && !upload.finished) {
            Text(T.importing(upload.done, upload.total), style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(T.importLead, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
                // La misma altura aunque uno salte de línea con la letra grande.
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(T.importVisualShort, Modifier.weight(1f).fillMaxHeight(), primary = false, icon = Icons.Rounded.PhotoLibrary) {
                        platform.importVisual(experienceId)
                    }
                    PillButton(T.importAudioShort, Modifier.weight(1f).fillMaxHeight(), primary = false, icon = Icons.Rounded.AudioFile) {
                        platform.importAudio(experienceId)
                    }
                }
            }
        }
    }
    // Finalizar va en el menú, con confirmación: al lado de «Añadir un momento» se pulsaba sin querer.
    val menu: @Composable () -> Unit = {
        ExperienceScreenMenu(
            experience.title, canFinish = !finished,
            onEdit = { state.go("editExperience|$experienceId") },
        ) { confirmFinish = true }
    }
    // La próxima pregunta, solo si llega hoy: la de mañana no ayuda a saber qué hacer ahora.
    val nextQuestion = remember(version, today) {
        val zone = TimeZone.currentSystemDefault()
        repo.checkIn(experienceId)
            ?.next(Clock.System.now(), zone, closed, experience.plannedLastDay(), experience.startDate())
            ?.at?.let { PlaceTime.at(it, zone) }
            ?.takeIf { it.local.date == today }
            ?.clock()
    }
    val todayCount = moments.count { it.time.local.date == today }

    // Todo lo que hay hasta ahora, como se manda un día o en un carrusel; también a mitad de viaje.
    val montageButton: @Composable () -> Unit = {
        if (moments.isNotEmpty()) {
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(T.sendWhole, Modifier.weight(1f).fillMaxHeight(), primary = false, icon = Icons.Rounded.Share) {
                    sharing = MomentShare.whole(experience, moments)
                }
                if (hasVisuals) {
                    PillButton(T.montageWhole, Modifier.weight(1f).fillMaxHeight(), primary = false, icon = Icons.Rounded.AutoAwesomeMosaic) {
                        montage = CarouselRequest(experience, moments, CarouselScope.Whole)
                    }
                }
            }
        }
    }
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
        ExperienceHeader(experience, cover, platform, subtitle, padding, menu) { state.back() }
        val direction = LocalLayoutDirection.current
        Column(
            Modifier.fillMaxWidth().padding(
                start = padding.calculateStartPadding(direction) + 22.dp,
                end = padding.calculateEndPadding(direction) + 22.dp,
                top = 16.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (finished) {
                // La película y el álbum solo tienen sentido con la experiencia terminada.
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val hasMovie = keepsakes.any { it.kind == KeepsakeKind.VIDEO }
                    val hasAlbum = keepsakes.any { it.kind == KeepsakeKind.ALBUM }
                    PillButton(if (hasMovie) T.seeMovie else T.createMovie, Modifier.weight(1f).fillMaxHeight(), onClick = notYet)
                    // El álbum, por ahora el continuo de toda la experiencia; guardarlo en la cuenta vendrá después.
                    val visuals = moments.any { m -> m.attachments.any { it.kind != AttachmentKind.AUDIO } }
                    PillButton(if (hasAlbum) T.seeAlbum else T.createAlbum, Modifier.weight(1f).fillMaxHeight(), primary = false) {
                        if (visuals) montage = CarouselRequest(experience, moments, CarouselScope.Whole, album = true)
                        else scope.launch { snackbar.showSnackbar(T.albumNeedsPhotos) }
                    }
                }
                montageButton()
                uploadButtons()
            } else {
                TodayCard(
                    summary = if (notStarted) AnnotatedString(experience.progress(today)) else T.todaySummary(todayCount, nextQuestion),
                    importing = upload?.takeIf { !it.finished }?.let { T.importing(it.done, it.total) },
                    onVisual = { platform.importVisual(experienceId) },
                    onAudio = { platform.importAudio(experienceId) },
                ) {
                    // Al volver se ve hoy abierto: lo recién guardado no queda escondido.
                    openDay = if (experience.kind.continuous) null else currentDay().toString()
                    state.go("moment|$experienceId|-|")
                }
                montageButton()
            }
            Column {
                days.forEach { day ->
                    val isOpen = day.date == open
                    DayHeader(
                        label = experience.dayLabel(day.date, today),
                        detail = T.moments(day.moments.size),
                        isClosed = day.date in closed,
                        isOpen = isOpen,
                    ) {
                        platform.stopPlayback()
                        openDay = if (isOpen) "" else day.date.toString()
                    }
                    if (isOpen) {
                        Timeline(
                            day.moments, platform,
                            onVisual = { items, index -> viewer = items to index },
                            onSend = { moment -> sharing = MomentShare.moment(experience.title, moment) },
                            onMontage = { moment ->
                                montage = CarouselRequest(experience, listOf(moment), CarouselScope.OneMoment(moment.time.local.date, moment.time.clock()))
                            },
                            onAddMore = { moment -> state.go("edit|$experienceId|${moment.id}|media") },
                        ) { moment ->
                            state.go("edit|$experienceId|${moment.id}")
                        }
                        // El día entero, también el de hoy con lo que lleva.
                        if (day.moments.isNotEmpty()) {
                            // Una raya fina: lo de arriba es de los momentos y lo de abajo, del día entero.
                            HorizontalDivider(Modifier.padding(top = 6.dp, bottom = 14.dp), thickness = 1.dp, color = palette.line)
                            val dayVisuals = day.moments.any { m -> m.attachments.any { it.kind != AttachmentKind.AUDIO } }
                            Row(Modifier.height(IntrinsicSize.Min).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PillButton(T.sendDay, Modifier.weight(1f).fillMaxHeight(), primary = false, icon = Icons.Rounded.Share) {
                                    sharing = MomentShare.day(experience.title, day.date, day.moments)
                                }
                                if (dayVisuals) {
                                    PillButton(T.montage, Modifier.weight(1f).fillMaxHeight(), primary = false, icon = Icons.Rounded.AutoAwesomeMosaic) {
                                        montage = CarouselRequest(experience, day.moments, CarouselScope.Day(day.date))
                                    }
                                }
                            }
                        }
                        // «Finalizar día», junto al día de hoy: es lo que cierra. Solo en lo que dura varios días.
                        val canCloseToday = !finished && !experience.kind.continuous && !notStarted && day.date == today
                        Row(Modifier.height(IntrinsicSize.Min).padding(top = 4.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillButton(if (experience.kind.continuous) T.addMore else T.addToDay, Modifier.weight(1f).fillMaxHeight(), primary = false) {
                                state.go("moment|$experienceId|-|${day.date}")
                            }
                            if (canCloseToday) {
                                val todayClosed = today in closed
                                PillButton(if (todayClosed) T.reopenToday else T.finishDay, Modifier.weight(1f).fillMaxHeight(), primary = false) {
                                    // La fecha del momento de pulsar, no la que había al pintar la pantalla.
                                    val now = currentDay()
                                    today = now
                                    if (now in closed) {
                                        repo.reopenDay(experienceId, now)
                                    } else {
                                        repo.closeDay(experienceId, now)
                                        scope.launch { snackbar.showSnackbar(T.dayFinishedMessage) }
                                    }
                                    platform.rescheduleCheckIns()
                                    version++
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.5.dp, color = palette.line)
                }
            }
            if (!finished) CheckInSection(repo, platform, experienceId, experience.plannedLastDay() == experience.startDate(), version) { version++ }
        }
    }

    // La foto puede ir bajo la barra de estado; el título y lo que sigue, no.
    if (with(LocalDensity.current) { scroll.value.toDp() } >= 268.dp) StatusBarScrim(padding)

    viewer?.let { (items, index) ->
        MediaViewer(items, index, platform, state) { viewer = null }
    }
    sharing?.let { request -> ShareDialog(request, platform) { sharing = null } }
    montage?.let { request -> CarouselSheet(request, platform) { montage = null } }

    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            containerColor = palette.card,
            title = { Text(T.confirmFinish, style = MaterialTheme.typography.titleMedium) },
            text = { Text(T.confirmFinishBody, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton({
                    repo.completeExperience(experienceId)
                    platform.rescheduleCheckIns()
                    confirmFinish = false
                    openDay = null
                    version++
                }) { Text(T.finishWhole, style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton({ confirmFinish = false }) { Text(T.keepGoing, style = MaterialTheme.typography.labelLarge) }
            },
        )
    }
}

/**
 * Lo de hoy, en una tarjeta: cuánto llevas, cuándo llega la próxima pregunta y cómo añadir más.
 * Subir lo que ya está en el móvil va en el botón redondo: es lo secundario.
 */
@Composable
private fun TodayCard(
    summary: AnnotatedString, importing: String?, onVisual: () -> Unit, onAudio: () -> Unit, onAdd: () -> Unit,
) {
    val colors = palette
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.soft).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(summary, style = MaterialTheme.typography.bodyLarge, color = colors.onSoft)
        if (importing != null) Text(importing, style = MaterialTheme.typography.bodyMedium, color = colors.onSoft)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(T.addMoment, Modifier.weight(1f), icon = Icons.Rounded.Add, onClick = onAdd)
            var open by remember { mutableStateOf(false) }
            Box {
                Box(
                    Modifier.size(54.dp).clip(CircleShape).background(colors.card).clickable(role = Role.Button) { open = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.FileUpload, T.uploadFromPhone, Modifier.size(24.dp), tint = colors.ink)
                }
                DropdownMenu(open, { open = false }, containerColor = colors.card) {
                    DropdownMenuItem(
                        text = { Text(T.importVisual, style = MaterialTheme.typography.bodyLarge) },
                        leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, null, tint = colors.ink) },
                        onClick = { open = false; onVisual() },
                    )
                    DropdownMenuItem(
                        text = { Text(T.importAudio, style = MaterialTheme.typography.bodyLarge) },
                        leadingIcon = { Icon(Icons.Rounded.AudioFile, null, tint = colors.ink) },
                        onClick = { open = false; onAudio() },
                    )
                }
            }
        }
    }
}

/** Los tres puntos de la cabecera. Van sobre la foto en el tema oscuro: llevan fondo para verse. */
@Composable
private fun ExperienceScreenMenu(title: String, canFinish: Boolean, onEdit: () -> Unit, onFinish: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(palette.card).clickable(role = Role.Button) { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.MoreVert, T.experienceOptions(title), tint = palette.ink)
        }
        DropdownMenu(open, { open = false }, containerColor = palette.card) {
            DropdownMenuItem(
                text = { Text(T.edit, style = MaterialTheme.typography.bodyLarge) },
                onClick = { open = false; onEdit() },
            )
            if (canFinish) {
                DropdownMenuItem(
                    text = { Text(T.finishWhole, style = MaterialTheme.typography.bodyLarge) },
                    onClick = { open = false; onFinish() },
                )
            }
        }
    }
}

@Composable
private fun DayHeader(label: String, detail: String, isClosed: Boolean, isOpen: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
        if (isClosed) {
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(22.dp).clip(CircleShape).background(palette.soft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = T.dayFinished, Modifier.size(16.dp), tint = palette.onSoft)
            }
        }
        Spacer(Modifier.weight(1f))
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        Spacer(Modifier.width(6.dp))
        Icon(
            if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null, tint = palette.muted,
        )
    }
}

/** Una bolita por momento, unidas por una barra que baja de la mañana a la noche. */
@Composable
private fun Timeline(
    moments: List<Moment>, platform: Platform, onVisual: (List<ViewerItem>, Int) -> Unit, onSend: (Moment) -> Unit,
    onMontage: (Moment) -> Unit, onAddMore: (Moment) -> Unit, onEdit: (Moment) -> Unit,
) {
    if (moments.isEmpty()) {
        Text(T.noMoments, Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        return
    }
    // Un evento largo es un solo bloque: sin la fecha, dos «21:00» de días distintos no se distinguen.
    val severalDays = moments.distinctBy { it.time.local.date }.size > 1
    // En grande se pasa de una a otra por todo el día, no solo por las del mismo momento.
    val items = remember(moments) { moments.flatMap { it.viewerItems() } }
    val onPhoto: (String) -> Unit = { path -> onVisual(items, items.indexOfFirst { it.relativePath == path }.coerceAtLeast(0)) }
    Column(Modifier.padding(top = 4.dp)) {
        moments.forEachIndexed { index, moment ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Column(Modifier.width(26.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.size(14.dp).clip(CircleShape).background(palette.primary))
                    if (index < moments.lastIndex) {
                        Box(Modifier.width(3.dp).weight(1f).background(palette.primary))
                    }
                }
                Spacer(Modifier.width(10.dp))
                TimelineEntry(
                    moment, severalDays, platform, onPhoto, { onSend(moment) }, { onMontage(moment) },
                    // Al último, el que se acaba de añadir, se le suele sumar algo más: un atajo a sus fotos y vídeos.
                    onAddMore = if (index == moments.lastIndex) ({ onAddMore(moment) }) else null,
                    Modifier.weight(1f).padding(bottom = 18.dp),
                ) { onEdit(moment) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimelineEntry(
    moment: Moment, showDate: Boolean, platform: Platform, onPhoto: (String) -> Unit, onSend: () -> Unit, onMontage: () -> Unit,
    onAddMore: (() -> Unit)?, modifier: Modifier, onEdit: () -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (showDate) "${T.date(moment.time.local.date)}, ${moment.time.clock()}" else moment.time.clock(),
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            Box(
                Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Share, contentDescription = T.sendMoment, Modifier.size(20.dp), tint = palette.muted)
            }
            // El collage, solo si hay fotos o vídeos que montar.
            if (moment.attachments.any { it.kind != AttachmentKind.AUDIO }) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onMontage),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesomeMosaic, contentDescription = T.montageMoment, Modifier.size(20.dp), tint = palette.muted)
                }
            }
            QuietButton(T.edit, onClick = onEdit)
        }
        moment.prompt?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = palette.muted) }
        moment.body?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        moment.place?.let { place ->
            Row(
                Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = T.openMap) { platform.openMap(place.point, place.title()) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Rounded.Place, contentDescription = null, Modifier.size(18.dp), tint = palette.muted)
                Text(place.shownName(), style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            }
        }
        val visuals = moment.attachments.filter { it.kind != AttachmentKind.AUDIO }
        if (visuals.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visuals.forEach { file ->
                    val isVideo = file.kind == AttachmentKind.VIDEO
                    Box(
                        Modifier.size(84.dp).clip(RoundedCornerShape(20.dp)).background(palette.card)
                            .clickable(role = Role.Button) {
                                onPhoto(file.relativePath)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        AsyncImage(
                            platform.fileUri(file.relativePath),
                            contentDescription = if (isVideo) T.video else T.photoLabel,
                            Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                        )
                        if (isVideo) {
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(palette.primary),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, Modifier.size(22.dp), tint = palette.onPrimary)
                            }
                        }
                    }
                }
            }
        }
        moment.attachments.filter { it.kind == AttachmentKind.AUDIO }.forEach { file ->
            VoicePlayerRow(file.relativePath, file.durationMs, platform)
            file.place?.let { place ->
                QuietButton(T.voicePlace) { platform.openMap(place, "${T.date(moment.time.local.date)}, ${moment.time.clock()}") }
            }
        }
        if (onAddMore != null) {
            PillButton(T.addMoreToMoment, Modifier.padding(top = 6.dp), primary = false, icon = Icons.Rounded.AddPhotoAlternate, wide = true, onClick = onAddMore)
        }
    }
}

/** Los avisos se pueden cambiar, pero recogidos: no son lo importante de la pantalla. */
@Composable
private fun CheckInSection(repo: Repository, platform: Platform, experienceId: String, singleDay: Boolean, version: Int, onChanged: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val config = remember(version) { repo.checkIn(experienceId) }
    val shown = if (config?.enabled == true) config.dailyCount else 0
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (shown == 0) T.checkInsSummaryNone else T.checkInsSummary(shown, singleDay),
                Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = palette.muted,
            )
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = palette.muted)
        }
        if (expanded) {
            val save: (CheckInConfig) -> Unit = {
                repo.saveCheckIn(it)
                platform.rescheduleCheckIns()
                onChanged()
            }
            val base = config ?: CheckInConfig(experienceId, 1, DEFAULT_WINDOW_START, DEFAULT_WINDOW_END, false)
            CheckInPicker(
                shown, base.windowStartMinute / 60, base.windowEndMinute / 60, singleDay,
                onCount = { n ->
                    if (n > 0) platform.requestNotifications()
                    save(base.copy(dailyCount = if (n == 0) base.dailyCount else n, enabled = n > 0))
                },
                onStart = { h -> save(base.copy(windowStartMinute = h * 60)) },
                onEnd = { h -> save(base.copy(windowEndMinute = h * 60)) },
            )
        }
    }
}
