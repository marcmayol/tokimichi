package com.marcmayol.tokimichi

import androidx.compose.ui.graphics.ImageBitmap

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.todayIn
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import tokimichi.composeapp.generated.resources.Res
import tokimichi.composeapp.generated.resources.alemania
import tokimichi.composeapp.generated.resources.egipto
import tokimichi.composeapp.generated.resources.escapada
import tokimichi.composeapp.generated.resources.excursion
import tokimichi.composeapp.generated.resources.cumpleanos
import tokimichi.composeapp.generated.resources.fiesta
import tokimichi.composeapp.generated.resources.quedada
import tokimichi.composeapp.generated.resources.estados_unidos
import tokimichi.composeapp.generated.resources.generica
import tokimichi.composeapp.generated.resources.japon
import tokimichi.composeapp.generated.resources.madrid

/** Lo que depende de cada plataforma. Android lo implementa en MainActivity. */
interface Platform {
    /** Ruta local que entienden los componentes de imagen. */
    fun fileUri(relativePath: String): String

    /** Todo devuelve los archivos ya copiados a la carpeta privada de la app. */
    /** Hasta 100 de una vez: [onCopying] avisa de cuántas se están copiando, antes de [onPicked]. */
    fun pickFromGallery(onCopying: (Int) -> Unit, onPicked: (List<NewAttachment>) -> Unit)
    fun takePhoto(onPicked: (List<NewAttachment>) -> Unit)
    fun recordVideo(onPicked: (List<NewAttachment>) -> Unit)

    /** Sube desde el dispositivo a una experiencia: cada archivo va a su día, sin pasar por un borrador. */
    fun importVisual(experienceId: String)
    fun importAudio(experienceId: String)
    fun importStatus(): ImportStatus?
    fun clearImportStatus()

    /** Pide el micrófono si hace falta. [onStarted] recibe false si no se puede grabar. */
    fun startVoice(onStarted: (Boolean) -> Unit)
    fun pauseVoice()
    fun resumeVoice()

    /** Termina la grabación y la guarda. */
    fun stopVoice(): NewAttachment?
    fun discardVoice()

    /** Volumen desde la última consulta, de 0 a 1. */
    fun voiceLevel(): Float

    /** Reproduce una nota de voz, o la reanuda si estaba en pausa. Solo suena una a la vez. */
    fun playVoice(relativePath: String)
    fun pausePlayback()
    fun stopPlayback()
    fun playbackState(): Playback?
    fun playVideo(relativePath: String)

    /** Abre el mapa del móvil en ese punto. [label] es el nombre que pone en la chincheta. */
    fun openMap(place: GeoPoint, label: String)
    /**
     * Comparte la foto o el vídeo en sí, con [label] (la fecha) y, si se sabe, el enlace al mapa de [place].
     */
    fun shareMedia(relativePath: String, kind: AttachmentKind, place: GeoPoint?, label: String)

    /** La app con la que se mandan momentos y días («WhatsApp»), o null si se elige en el menú de compartir. */
    val shareApp: String?
    /**
     * Manda [text] con estos archivos por [shareApp] o, si no hay, con el menú de compartir. Si hay
     * [card], va delante como foto. [then] corre al volver a la app, para encadenar otro envío.
     */
    fun shareFiles(text: String, files: List<Attachment>, card: ImageBitmap? = null, then: (() -> Unit)? = null)
    /**
     * Guarda la diapositiva [index] de un montaje como JPEG en la carpeta temporal de montajes y
     * devuelve su ruta (null si no se puede). La 0 empieza una tanda nueva y borra la anterior. Se
     * guardan una a una para no tener todas en memoria: un álbum con todas las fotos puede tener cientos.
     */
    fun slideFile(image: ImageBitmap, index: Int): String?
    /** Manda estas diapositivas (rutas de [slideFile]), en orden, con el menú de compartir. */
    fun shareSlides(paths: List<String>)
    /** Manda un archivo hecho en la app (el PDF del álbum, junto a las diapositivas) con el menú de compartir. */
    fun shareFile(path: String, mime: String)
    /** Si se pueden guardar imágenes en la galería del móvil sin pedir permiso. */
    val canSaveImages: Boolean get() = false
    /** Copia estas diapositivas (rutas de [slideFile]) a la galería, al álbum «Tokimichi», y llama a [done] con cuántas se han guardado (0 si no hay permiso). */
    fun saveSlides(paths: List<String>, done: (Int) -> Unit) = done(0)
    /**
     * Si las plantillas Premium se pueden usar. Mientras la app está en pruebas, todas para todos.
     * Cuando haya cuentas, dependerá de la cuenta (con pagos y rol Premium; la de Marc, siempre).
     */
    val premiumUnlocked: Boolean get() = true
    /** Cómo firmas lo que mandas: «Marc te manda…». Vacío, el de [accountName]. Se guarda entre arranques. */
    var senderName: String
    /**
     * El nombre de la cuenta con la que se ha iniciado sesión (hoy, la de Google de la copia en Drive;
     * más adelante, la que sea). Null si no hay ninguna o no lo dice.
     */
    val accountName: String? get() = null

    /**
     * Si las fotos y vídeos hechos con la cámara de la app se guardan también en la galería del móvil.
     * Estado de Compose: Ajustes se repinta cuando cambia.
     */
    var saveToGallery: Boolean

    /** Dónde está el móvil ahora, pidiendo el permiso si hace falta. Null si no se sabe. */
    fun currentPlace(onResult: (GeoPoint?) -> Unit)
    /** Busca sitios por nombre o dirección con el buscador del móvil (Geocoder en Android, MapKit en iOS). */
    suspend fun searchPlaces(query: String): List<PlaceHit>
    /** Abre un enlace (los cortos de Maps) y devuelve adónde lleva y el principio de la página. */
    suspend fun fetchLink(url: String): LinkPage?
    /**
     * Texto que otra app ha compartido con Tokimichi, como un sitio desde Google Maps. Estado de Compose;
     * quien lo use lo retira con [consumeSharedText]. Siempre null donde no se puede compartir con la app.
     */
    val sharedText: String? get() = null
    fun consumeSharedText() {}
    /** Si desde Maps se puede compartir un sitio con Tokimichi (en Android sí; en iOS se pega el enlace). */
    val acceptsSharedText: Boolean get() = false

    /**
     * Si las fotos, vídeos y notas de voz hechos en la app guardan dónde estabas. Solo es true con
     * permiso de ubicación. Estado de Compose: Ajustes se repinta cuando cambia.
     */
    val capturePlace: Boolean
    /** Si las fotos y vídeos de la galería llegan con su ubicación. En Android no: el selector se la quita. */
    val galleryKeepsPlace: Boolean get() = true
    /** Encenderlo pide el permiso de ubicación si hace falta; sin permiso se queda apagado. */
    fun setCapturePlace(on: Boolean)

    /** Recalcula el siguiente aviso. Llamar cuando cambie cualquier experiencia o su configuración. */
    fun rescheduleCheckIns()
    fun requestNotifications()

    /** Abre el correo (o el menú de compartir) con el registro de la app adjunto, para [SUPPORT_EMAIL]. */
    fun sendLog()

    /** Pregunta dónde guardar y crea un zip con todo. */
    fun exportBackup(onDone: (Boolean) -> Unit)

    /** Si esta plataforma tiene copia en Google Drive. En iOS aún no: Ajustes no enseña la sección. */
    val hasDriveCopy: Boolean get() = true

    /** La copia automática en Google Drive. Estado de Compose: Ajustes se repinta cuando cambia. */
    fun driveCopy(): DriveCopyStatus
    /** Inicia sesión con Google, pide permiso para Drive y activa la copia. */
    fun enableDriveCopy()
    /** Cierra la sesión de Google y deja de copiar. */
    fun disableDriveCopy()
    fun copyToDriveNow()

    /** Cómo va la actualización de la app, o null donde no se actualiza sola, como en debug o en iOS. */
    fun updateStatus(): AppUpdate?
    fun checkForUpdates()
    fun installUpdate()
    val appVersion: String

    /** Tema elegido en Ajustes. Se guarda entre arranques y debe ser estado de Compose: cambiarlo repinta al momento. */
    var themeMode: ThemeMode

    /** Idioma elegido en Ajustes. Cambiarlo vuelve a abrir la pantalla en el idioma nuevo. */
    var language: AppLanguage
}

sealed interface AppUpdate {
    data object Idle : AppUpdate
    data object Checking : AppUpdate
    data object UpToDate : AppUpdate
    data class Available(val version: String, val notes: String) : AppUpdate
    data class Downloading(val percent: Int) : AppUpdate
    data object Verifying : AppUpdate
    data object NeedsPermission : AppUpdate
    data object Installing : AppUpdate
    data class Failed(val message: String) : AppUpdate
}

// La ruta va la última: es lo único que podría llevar algo raro. Los borradores antiguos tenían 4 partes.
internal fun NewAttachment.encode() =
    "${kind.name}|${mimeType.orEmpty()}|${durationMs ?: ""}|${place?.latitude ?: ""}|${place?.longitude ?: ""}|$relativePath"

internal fun decodeAttachment(s: String): NewAttachment {
    val p = s.split("|", limit = 6)
    if (p.size < 6) {
        val old = s.split("|", limit = 4)
        return NewAttachment(old[3], AttachmentKind.valueOf(old[0]), old[1].ifEmpty { null }, null, old[2].toLongOrNull())
    }
    return NewAttachment(
        p[5], AttachmentKind.valueOf(p[0]), p[1].ifEmpty { null }, null, p[2].toLongOrNull(),
        GeoPoint.of(p[3].toDoubleOrNull(), p[4].toDoubleOrNull()),
    )
}

private fun formatMinute(m: Int) = "${(m / 60).toString().padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}"

/** La pila de pantallas, como texto para que sobreviva a que el sistema mate la app. */
class AppState(initial: List<String>) {
    var stack by mutableStateOf(initial)
        private set
    val current: String get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    fun go(route: String) { stack = stack + route }

    /** Una pantalla superpuesta, como la de grabar, puede quedarse con el gesto de volver. */
    var backInterceptor: (() -> Boolean)? = null

    fun back() {
        if (backInterceptor?.invoke() == true) return
        if (canGoBack) stack = stack.dropLast(1)
    }
    fun replace(route: String) { stack = stack.dropLast(1) + route }

    /** Desde un aviso: el momento se abre sobre su experiencia, y al guardar se vuelve a su día. */
    fun openOver(parent: String, route: String) {
        stack = listOf(stack.first(), parent, route)
    }
}

@Composable
fun rememberAppState(initial: List<String> = listOf("home")): AppState = rememberSaveable(
    saver = listSaver(save = { it.stack.toList() }, restore = { AppState(it) }),
) { AppState(initial) }

@Composable
fun App(state: AppState, repo: Repository, platform: Platform) {
    TokimichiTheme(platform.themeMode) {
        val snackbar = remember { SnackbarHostState() }
        // Si la última vez se cerró de golpe, se ofrece mandar el informe. Solo se pregunta una vez.
        var crashed by rememberSaveable { mutableStateOf(AppLog.takeCrash()) }
        if (crashed) {
            AlertDialog(
                onDismissRequest = { crashed = false },
                containerColor = palette.card,
                title = { Text(T.crashTitle, style = MaterialTheme.typography.titleMedium) },
                text = { Text(T.crashBody, style = MaterialTheme.typography.bodyLarge) },
                confirmButton = {
                    TextButton({
                        crashed = false
                        platform.sendLog()
                    }) { Text(T.crashSend, style = MaterialTheme.typography.labelLarge) }
                },
                dismissButton = { TextButton({ crashed = false }) { Text(T.crashLater, style = MaterialTheme.typography.labelLarge) } },
            )
        }
        val holder = rememberSaveableStateHolder()
        // Una pantalla cerrada olvida su estado: si no, un momento nuevo saldría con el texto del anterior.
        val known = remember { mutableListOf<String>() }
        androidx.compose.runtime.LaunchedEffect(state.stack) {
            (known - state.stack.toSet()).forEach(holder::removeState)
            known.clear()
            known.addAll(state.stack)
        }
        // safeDrawing incluye el teclado: las pantallas y los mensajes suben con él.
        Scaffold(
            // La tipografía del tema ya lleva color: sin indicarlo, el texto saldría con el del fondo.
            snackbarHost = {
                SnackbarHost(snackbar) { data ->
                    Snackbar(containerColor = palette.ink) {
                        Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium, color = palette.background)
                    }
                }
            },
            containerColor = palette.background,
            contentColor = palette.ink,
            contentWindowInsets = WindowInsets.safeDrawing,
        ) { padding ->
            Box(Modifier.fillMaxSize()) {
                val route = state.current.split("|")
                // Conserva el día abierto, lo escrito y el scroll de cada pantalla al volver a ella.
                holder.SaveableStateProvider(state.current) {
                    when (route[0]) {
                        "home" -> HomeScreen(repo, state, platform, snackbar, padding)
                        "new" -> NewExperienceScreen(repo, state, platform, padding)
                        "settings" -> SettingsScreen(state, platform, snackbar, padding)
                        "editExperience" -> EditExperienceScreen(repo, state, platform, padding, route[1])
                        "experience" -> ExperienceScreen(repo, state, platform, snackbar, padding, route[1])
                        "moment" -> MomentScreen(
                            repo, state, platform, snackbar, padding, route[1],
                            promptIndex = route.getOrNull(2)?.toIntOrNull(),
                            day = route.getOrNull(3)?.takeIf { it.isNotEmpty() }?.let(LocalDate::parse),
                        )
                        "edit" -> MomentScreen(repo, state, platform, snackbar, padding, route[1], momentId = route[2], toMedia = route.getOrNull(3) == "media")
                    }
                }
                // Los formularios no pasan de los márgenes y la experiencia decide cuándo taparla.
                if (route[0] == "home") StatusBarScrim(padding)
            }
        }
    }
}

/** Lo que se desplaza no debe montarse con la hora y la batería. */
@Composable
internal fun StatusBarScrim(padding: PaddingValues) {
    Box(Modifier.fillMaxWidth().height(padding.calculateTopPadding()).background(palette.background))
}

private fun PlaceTheme.photo(): DrawableResource = when (this) {
    PlaceTheme.JAPAN -> Res.drawable.japon
    PlaceTheme.GERMANY -> Res.drawable.alemania
    PlaceTheme.EGYPT -> Res.drawable.egipto
    PlaceTheme.MADRID -> Res.drawable.madrid
    PlaceTheme.USA -> Res.drawable.estados_unidos
    PlaceTheme.BIRTHDAY -> Res.drawable.cumpleanos
    PlaceTheme.PARTY -> Res.drawable.fiesta
    PlaceTheme.MEETUP -> Res.drawable.quedada
    PlaceTheme.EXCURSION -> Res.drawable.excursion
    PlaceTheme.GETAWAY -> Res.drawable.escapada
    PlaceTheme.GENERIC -> Res.drawable.generica
}

@Composable
internal fun PillButton(
    text: String, modifier: Modifier = Modifier, primary: Boolean = true, icon: ImageVector? = null,
    /** Del ancho de su texto en vez de a todo lo ancho: lleva más margen a los lados. */
    wide: Boolean = false, onClick: () -> Unit,
) {
    val colors = palette
    val bg = if (primary) colors.primary else colors.soft
    val fg = if (primary) colors.onPrimary else colors.onSoft
    Row(
        modifier.heightIn(min = 54.dp).clip(RoundedCornerShape(27.dp)).background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = if (wide) 18.dp else 14.dp, end = if (wide) 24.dp else 14.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, Modifier.size(24.dp), tint = fg)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = fg, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun QuietButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
    }
}

/** Un botón redondo solo con icono, sobre fondo de tarjeta: Atrás y Cerrar en las cabeceras. */
@Composable
internal fun RoundIconButton(icon: ImageVector, description: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).clip(CircleShape).background(palette.card).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, Modifier.size(22.dp), tint = palette.ink)
    }
}

/** «Atrás» con aspecto de botón: en los formularios, como texto suelto no parecía que se pudiera pulsar. */
@Composable
internal fun BackButton(
    modifier: Modifier = Modifier, text: String = T.back,
    icon: ImageVector = Icons.AutoMirrored.Rounded.ArrowBack, onClick: () -> Unit,
) {
    Row(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(palette.card)
            .clickable(role = Role.Button, onClick = onClick).padding(start = 12.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(22.dp), tint = palette.ink)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** El título de una pantalla: el mayor de la escala, en tinta y marcado como encabezado. */
@Composable
internal fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
}

/** Si lo que se pinta va dentro de una tarjeta: los chips y campos toman entonces el color del fondo para verse. */
internal val LocalOnCard = compositionLocalOf { false }

/** El icono de una sección, en un círculo verde suave. */
@Composable
internal fun IconBadge(icon: ImageVector) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(palette.soft), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = palette.onSoft)
    }
}

/**
 * Un bloque blanco con su título (y, si lo hay, su icono) dentro. Lo que va dentro sabe que está sobre
 * una tarjeta: ver [LocalOnCard].
 */
@Composable
internal fun SectionCard(
    title: String?, modifier: Modifier = Modifier, icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(palette.card).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (icon != null) IconBadge(icon)
                SectionTitle(title, Modifier.weight(1f))
            }
        }
        CompositionLocalProvider(LocalOnCard provides true) { content() }
    }
}

/** Encabeza un grupo: en tinta y mayor que lo que lleva debajo, para que se lea como título. */
@Composable
internal fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

// ---------- Tus experiencias ----------

@Composable
private fun HomeScreen(repo: Repository, state: AppState, platform: Platform, snackbar: SnackbarHostState, padding: PaddingValues) {
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf(0) }
    val experiences = remember(state.stack, version) { repo.experiences() }
    var deleting by remember { mutableStateOf<Experience?>(null) }
    deleting?.let { experience ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = palette.card,
            title = { Text(T.confirmDeleteExperience(experience.title), style = MaterialTheme.typography.titleMedium) },
            text = { Text(T.confirmDeleteExperienceBody, style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                TextButton({
                    repo.deleteExperience(experience.id)
                    platform.rescheduleCheckIns()
                    deleting = null
                    version++
                    scope.launch { snackbar.showSnackbar(T.experienceDeleted) }
                }) { Text(T.delete, style = MaterialTheme.typography.labelLarge) }
            },
            dismissButton = {
                TextButton({ deleting = null }) { Text(T.cancel, style = MaterialTheme.typography.labelLarge) }
            },
        )
    }
    val direction = LocalLayoutDirection.current
    val update = platform.updateStatus()
    val menuFor: (Experience) -> @Composable () -> Unit = { experience ->
        { ExperienceMenu(experience, { state.go("editExperience|${experience.id}") }) { deleting = experience } }
    }
    // La estantería: un filtro por tipo, lo que estás viviendo en grande y lo demás en portadas de dos en dos.
    val kinds = experiences.map { it.kind }.distinct().sortedBy { it.ordinal }
    var filterName by rememberSaveable { mutableStateOf<String?>(null) }
    val filter = filterName?.let(ExperienceKind::fromStored)?.takeIf { it in kinds }
    val shown = if (filter == null) experiences else experiences.filter { it.kind == filter }
    val current = shown.filter { it.status == ExperienceStatus.IN_PROGRESS }
    val rest = shown.filter { it.status != ExperienceStatus.IN_PROGRESS }
    val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
    // Un recuerdo con foto que cambia cada día: arriba si no estás viviendo nada, y si no, al final.
    val memory = remember(version, state.stack) {
        HomeMemories.pick(experiences, repo::moments, Clock.System.todayIn(TimeZone.currentSystemDefault()))
    }
    val memoryCard: @Composable () -> Unit = {
        memory?.let { m -> MemoryCard(m, platform) { state.go("experience|${m.experience.id}") } }
    }
    val memoryOnTop = experiences.none { it.status == ExperienceStatus.IN_PROGRESS }
    LazyVerticalGrid(
        GridCells.Fixed(2),
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = padding.calculateStartPadding(direction) + 20.dp,
            end = padding.calculateEndPadding(direction) + 20.dp,
            top = padding.calculateTopPadding() + 12.dp,
            bottom = padding.calculateBottomPadding() + 32.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "brand", span = full) { HomeBrand { state.go("settings") } }
        if (memory != null && memoryOnTop) item(key = "memory", span = full) { memoryCard() }
        item(key = "title", span = full) {
            Text(
                T.yourExperiences, Modifier.padding(top = 10.dp).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        update?.let { status ->
            if (status.inProgressOrAvailable()) {
                item(key = "update", span = full) { UpdateCard(status) { platform.installUpdate() } }
            }
        }
        // El filtro solo tiene sentido con más de un tipo guardado.
        if (kinds.size > 1) {
            item(key = "filter", span = full) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { Chip(T.all, filter == null) { filterName = null } }
                    items(kinds, key = { it.name }) { kind ->
                        Chip(T.kindGroup(kind), kind == filter) { filterName = kind.name }
                    }
                }
            }
        }
        if (experiences.isEmpty()) {
            item(key = "empty", span = full) { EmptyHome() }
        }
        gridItems(current, key = { it.id }, span = { full() }) { experience ->
            CurrentShelfCard(experience, repo.coverPhoto(experience), platform, menuFor(experience)) {
                state.go("experience|${experience.id}")
            }
        }
        // Empezar otra va en la estantería, como una casilla más: arriba del todo se leía como un aviso.
        item(key = "new") { NewExperienceTile { state.go("new") } }
        gridItems(rest, key = { it.id }) { experience ->
            ShelfCard(experience, repo.coverPhoto(experience), platform, menuFor(experience)) {
                state.go("experience|${experience.id}")
            }
        }
        if (memory != null && !memoryOnTop) item(key = "memory", span = full) { Box(Modifier.padding(top = 12.dp)) { memoryCard() } }
        // Abajo del todo, discreta: qué versión llevas, para saber si ya tienes la última.
        item(key = "version", span = full) {
            Text(
                "Tokimichi ${platform.appVersion}", Modifier.fillMaxWidth().padding(top = 20.dp),
                style = MaterialTheme.typography.bodyMedium, color = palette.muted, textAlign = TextAlign.Center,
            )
        }
    }
}

/** Sin experiencias: la grulla y una frase. La casilla de empezar va justo debajo. */
@Composable
private fun EmptyHome() {
    Column(
        Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        AppLogo(96.dp)
        Text(
            T.noExperiences, Modifier.widthIn(max = 300.dp), style = MaterialTheme.typography.bodyLarge,
            color = palette.muted, textAlign = TextAlign.Center,
        )
    }
}

/** Cuándo se enseña la tarjeta de actualización: hay versión nueva o una instalación en marcha. */
internal fun AppUpdate.inProgressOrAvailable() =
    this is AppUpdate.Available || this is AppUpdate.Downloading || this is AppUpdate.Verifying ||
        this is AppUpdate.NeedsPermission || this is AppUpdate.Installing

/** Aviso que no bloquea nada: solo sale con una versión nueva o una instalación en marcha. */
@Composable
internal fun UpdateCard(
    status: AppUpdate, modifier: Modifier = Modifier, container: Color = palette.card, onUpdate: () -> Unit,
) {
    val colors = palette
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(container).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (status) {
            is AppUpdate.Available -> {
                Text(T.updateAvailable(status.version), style = MaterialTheme.typography.labelLarge)
                if (status.notes.isNotBlank()) Text(status.notes, style = MaterialTheme.typography.bodyMedium, color = colors.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                PillButton(T.updateNow, Modifier.fillMaxWidth(), onClick = onUpdate)
            }
            is AppUpdate.Downloading -> {
                Text(T.updateDownloading(status.percent), style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(
                    progress = { status.percent / 100f }, Modifier.fillMaxWidth(),
                    color = colors.ink, trackColor = colors.line,
                )
            }
            else -> {
                Text(
                    when (status) {
                        AppUpdate.NeedsPermission -> T.updatePermission
                        AppUpdate.Installing -> T.updateInstalling
                        else -> T.updateVerifying
                    },
                    style = MaterialTheme.typography.labelLarge,
                )
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.ink, trackColor = colors.line)
            }
        }
    }
}

/** La primera foto propia si la hay y la experiencia no es de un destino reconocido; si no, la de partida. */
@Composable
private fun Cover(experience: Experience, cover: String?, platform: Platform, modifier: Modifier) {
    if (cover != null) {
        AsyncImage(platform.fileUri(cover), contentDescription = null, modifier, contentScale = ContentScale.Crop)
    } else {
        Image(painterResource(experience.placeTheme.photo()), contentDescription = null, modifier, contentScale = ContentScale.Crop)
    }
}

/** Lo que estás viviendo: la portada a todo lo ancho, con el nombre en una tarjeta encima. */
@Composable
private fun CurrentShelfCard(
    experience: Experience, cover: String?, platform: Platform, menu: @Composable () -> Unit, onClick: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(palette.card).clickable(onClick = onClick)) {
        Cover(experience, cover, platform, Modifier.fillMaxWidth().height(250.dp))
        Text(
            T.ongoing, Modifier.padding(14.dp).clip(RoundedCornerShape(16.dp)).background(palette.soft)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium, color = palette.onSoft,
        )
        // Abajo, sobre la foto: con letra grande crece hacia arriba y nunca se sale.
        Row(
            Modifier.align(Alignment.BottomCenter).padding(10.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(palette.card).padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(experience.title, style = MaterialTheme.typography.titleMedium)
                Text(experience.progress(), style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            }
            menu()
        }
    }
}

/** Una casilla de la estantería, con el borde punteado, para empezar otra experiencia. */
@Composable
private fun NewExperienceTile(onClick: () -> Unit) {
    val colors = palette
    Column(
        Modifier.fillMaxWidth().heightIn(min = 196.dp).clip(RoundedCornerShape(24.dp))
            .drawBehind {
                drawRoundRect(
                    colors.line, cornerRadius = CornerRadius(24.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Add, contentDescription = null, Modifier.size(28.dp), tint = colors.onPrimary)
        }
        Text(T.newExperience, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/** Una experiencia terminada o preparada: su portada y, debajo, el nombre con el tipo y el mes. */
@Composable
private fun ShelfCard(experience: Experience, cover: String?, platform: Platform, menu: @Composable () -> Unit, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(palette.card).clickable(onClick = onClick)) {
        Cover(experience, cover, platform, Modifier.fillMaxWidth().height(128.dp))
        Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp)) {
            Column(Modifier.weight(1f).padding(top = 4.dp)) {
                Text(experience.title, style = MaterialTheme.typography.titleSmall)
                Text(T.kindAndMonth(experience.kind, experience.startMonth()), style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            }
            menu()
        }
    }
}

/** Los tres puntos de cada experiencia: editarla o borrarla sin tener que entrar. */
@Composable
private fun ExperienceMenu(experience: Experience, onEdit: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button) { open = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.MoreVert, T.experienceOptions(experience.title), tint = palette.muted)
        }
        DropdownMenu(open, { open = false }, containerColor = palette.card) {
            DropdownMenuItem(
                text = { Text(T.edit, style = MaterialTheme.typography.bodyLarge) },
                onClick = { open = false; onEdit() },
            )
            DropdownMenuItem(
                text = { Text(T.delete, style = MaterialTheme.typography.bodyLarge) },
                onClick = { open = false; onDelete() },
            )
        }
    }
}

// ---------- Nueva experiencia ----------

@Composable
internal fun Field(label: String, value: String, placeholder: String, minLines: Int = 1, onChange: (String) -> Unit) {
    val colors = palette
    val fill = if (LocalOnCard.current) colors.background else colors.card
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value, onChange, Modifier.fillMaxWidth(), minLines = minLines,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.muted) },
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = fill, unfocusedContainerColor = fill,
                focusedBorderColor = colors.muted, unfocusedBorderColor = colors.line,
                cursorColor = colors.ink,
            ),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewExperienceScreen(repo: Repository, state: AppState, platform: Platform, padding: PaddingValues) {
    var kindName by rememberSaveable { mutableStateOf(ExperienceKind.TRIP.name) }
    val kind = ExperienceKind.fromStored(kindName)
    var title by rememberSaveable { mutableStateOf("") }
    var origin by rememberSaveable { mutableStateOf("") }
    var goal by rememberSaveable { mutableStateOf("") }
    val today = remember { currentDay() }
    // Como texto para que sobreviva a que el sistema mate la app. Fin null = hasta que lo finalice.
    var startText by rememberSaveable { mutableStateOf(today.toString()) }
    var endText by rememberSaveable { mutableStateOf<String?>(null) }
    val start = LocalDate.parse(startText)
    val end = endText?.let(LocalDate::parse)
    var count by rememberSaveable { mutableStateOf(ExperienceKind.TRIP.defaultCheckIns) }
    var startHour by rememberSaveable { mutableStateOf(DEFAULT_WINDOW_START / 60) }
    var endHour by rememberSaveable { mutableStateOf(DEFAULT_WINDOW_END / 60) }
    val zone = remember { TimeZone.currentSystemDefault() }
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BackButton { state.back() }
        ScreenTitle(T.newExperience)
        // Por bloques, como Ajustes: qué es, cómo se llama, cuándo y cuántas preguntas.
        SectionCard(T.kindQuestion) {
            // De dos en dos, del mismo ancho: se encuentran antes que en una fila que salta.
            ExperienceKind.entries.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { option ->
                        Chip(T.kind(option), option == kind, Modifier.weight(1f).fillMaxHeight()) {
                            // Un evento suele acabar el mismo día; un viaje, cuando lo finalices. Se puede cambiar.
                            if (option.continuous != kind.continuous) endText = if (option.continuous) startText else null
                            kindName = option.name
                            count = option.defaultCheckIns
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        SectionCard(null) {
            Field(T.titleLabel(kind), title, T.titleHint(kind)) { title = it }
            if (kind.hasOrigin) Field(T.whereFrom, origin, T.optional) { origin = it }
            Field(T.goal, goal, T.optional, minLines = 2) { goal = it }
        }
        SectionCard(T.whenTitle) {
            DateStepper(T.startQuestion, start, today, canGoBack = true, canGoForward = true) {
                startText = it.toString()
                // Si se mueve el principio, el final va con él: misma duración.
                if (end != null) endText = end.plus(DatePeriod(days = it.toEpochDays() - start.toEpochDays())).toString()
            }
            EndPicker(end, start, if (kind.continuous) start else start.plus(DatePeriod(days = 6)), today) { endText = it?.toString() }
            if (!kind.continuous && end != null) {
                Text(T.days(end.toEpochDays() - start.toEpochDays() + 1), style = MaterialTheme.typography.bodyLarge, color = palette.muted)
            }
        }
        SectionCard(null) {
            CheckInPicker(count, startHour, endHour, end == start, { count = it }, { startHour = it }, { endHour = it })
        }
        PillButton(if (start > today) T.getReady else T.startExperience, Modifier.fillMaxWidth()) {
            if (title.isNotBlank()) {
                val experience = repo.startExperience(
                    title.trim(), origin.trim().ifEmpty { null }.takeIf { kind.hasOrigin }, goal.trim().ifEmpty { null },
                    end?.atTime(23, 59)?.toInstant(zone), zone, kind, start,
                )
                if (count > 0) {
                    repo.saveCheckIn(CheckInConfig(experience.id, count, startHour * 60, endHour * 60, true))
                    platform.requestNotifications()
                    platform.rescheduleCheckIns()
                }
                state.replace("experience|${experience.id}")
            }
        }
    }
}

@Composable
internal fun Chip(
    text: String, selected: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true,
    /** El fondo sin elegir. Sobre una tarjeta blanca va el del fondo, o no se vería. */
    container: Color = if (LocalOnCard.current) palette.background else palette.card, onClick: () -> Unit,
) {
    val colors = palette
    Box(
        modifier.heightIn(min = 48.dp).alpha(if (enabled) 1f else 0.35f).clip(RoundedCornerShape(24.dp))
            .background(if (selected) colors.primary else container)
            .clickable(enabled = enabled, role = Role.RadioButton, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
            color = if (selected) colors.onPrimary else colors.ink,
        )
    }
}

@Composable
private fun HourStepper(label: String, hour: Int, onChange: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Chip("−", false, Modifier.width(48.dp)) { onChange((hour + 23) % 24) }
            Text(formatMinute(hour * 60), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelLarge)
            Chip("+", false, Modifier.width(48.dp)) { onChange((hour + 1) % 24) }
        }
    }
}

@Composable
internal fun CheckInPicker(
    count: Int, startHour: Int, endHour: Int, singleDay: Boolean,
    onCount: (Int) -> Unit, onStart: (Int) -> Unit, onEnd: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (singleDay) T.checkInsTitleOnce else T.checkInsTitle, style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(T.none, count == 0, Modifier.weight(1.6f)) { onCount(0) }
            listOf(1, 2, 3).forEach { n -> Chip("$n", count == n, Modifier.weight(1f)) { onCount(n) } }
        }
        if (count > 0) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                HourStepper(T.from, startHour, onStart)
                HourStepper(T.until, endHour, onEnd)
            }
        }
    }
}

// ---------- Viaje ----------

/**
 * La foto a todo lo ancho, con Atrás y el menú encima, y el nombre en una hoja que sube sobre ella.
 * Igual en los dos temas: antes el claro llevaba la foto en una ventana y la grulla asomando.
 */
@Composable
internal fun ExperienceHeader(
    experience: Experience, cover: String?, platform: Platform, subtitle: String, padding: PaddingValues,
    menu: @Composable () -> Unit, onBack: () -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val start = padding.calculateStartPadding(direction)
    val end = padding.calculateEndPadding(direction)
    Box(Modifier.fillMaxWidth()) {
        Cover(experience, cover, platform, Modifier.fillMaxWidth().height(300.dp))
        Row(
            Modifier.fillMaxWidth().padding(start = start + 16.dp, end = end + 16.dp, top = padding.calculateTopPadding() + 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(palette.card).clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, T.back, Modifier.size(22.dp), tint = palette.ink)
            }
            Spacer(Modifier.weight(1f))
            menu()
        }
        Column(
            Modifier.padding(top = 268.dp).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(palette.background)
                .padding(start = start + 22.dp, end = end + 22.dp, top = 22.dp),
        ) { ExperienceTitle(experience, subtitle) }
    }
}

@Composable
private fun ExperienceTitle(experience: Experience, subtitle: String) {
    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
    ScreenTitle(experience.title, Modifier.padding(top = 2.dp))
    experience.objective?.let { goal ->
        Text(
            "«$goal»", Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic), color = palette.muted,
        )
    }
}
