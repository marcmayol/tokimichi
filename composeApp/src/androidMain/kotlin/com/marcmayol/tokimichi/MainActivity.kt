package com.marcmayol.tokimichi

import androidx.compose.ui.graphics.asAndroidBitmap

import androidx.compose.ui.graphics.ImageBitmap

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.marcm.actualizador.Actualizador
import com.marcm.actualizador.EstadoActualizacion
import com.marcm.actualizador.Modo
import com.marcm.actualizador.TipoError
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.video.VideoFrameDecoder
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import java.io.File
import java.util.UUID

/** Los archivos viven en la carpeta privada de la app; en la base de datos solo su ruta relativa. */
class AndroidMediaStore(private val context: Context) : MediaStore {
    private val root = File(context.filesDir, "media").apply { mkdirs() }

    override fun listAll(): List<String> =
        root.listFiles().orEmpty().filter { it.isFile }.map { it.name }

    override fun delete(relativePath: String) {
        File(root, relativePath).delete()
    }

    fun file(relativePath: String) = File(root, relativePath)

    fun all(): List<File> = root.listFiles().orEmpty().filter { it.isFile }

    /** Copia a un temporal y renombra: un archivo a medias nunca parece un archivo terminado. */
    fun import(uri: Uri, fallbackMime: String = "image/jpeg"): NewAttachment? {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: fallbackMime
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        val kind = when {
            mime.startsWith("video/") -> AttachmentKind.VIDEO
            mime.startsWith("audio/") -> AttachmentKind.AUDIO
            else -> AttachmentKind.PHOTO
        }
        val tmp = File(context.cacheDir, UUID.randomUUID().toString() + ".tmp")
        return try {
            resolver.openInputStream(uri)?.use { input -> tmp.outputStream().use { input.copyTo(it) } } ?: return null
            adopt(tmp, extension, mime, kind)
        } catch (_: Exception) {
            tmp.delete()
            null
        }
    }

    /** Copia el archivo y busca cuándo se hizo: primero en él mismo y, si no lo dice, en el sistema. */
    fun importWithDate(uri: Uri, fallbackMime: String, zone: TimeZone): ImportedFile? {
        val attachment = import(uri, fallbackMime) ?: return null
        val copied = file(attachment.relativePath)
        val own = when (attachment.kind) {
            AttachmentKind.PHOTO -> runCatching {
                val exif = ExifInterface(copied.path)
                exifTime(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL), exif.getAttribute("OffsetTimeOriginal"), zone)
            }.getOrNull()
            else -> runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(copied.path)
                    videoTime(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE), zone)
                } finally {
                    retriever.release()
                }
            }.getOrNull()
        }
        return ImportedFile(attachment, own ?: systemTime(uri, attachment.kind, zone))
    }

    /** Las columnas cambian según quién da el archivo: se pide todo y se mira cuáles trae. */
    private fun systemTime(uri: Uri, kind: AttachmentKind, zone: TimeZone): PlaceTime? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            fun millis(column: String): Long? = cursor.getColumnIndex(column).takeIf { it >= 0 }
                ?.takeUnless(cursor::isNull)?.let(cursor::getLong)?.takeIf { it > 0 }
            // Una foto reenviada solo tiene la fecha en que llegó: es lo mejor que hay, y se avisa si no hay nada.
            val taken = millis("datetaken")
            val modified = millis("last_modified") ?: millis("date_modified")?.times(1000)
            (taken ?: modified)?.let { PlaceTime.at(Instant.fromEpochMilliseconds(it), zone) }
        }
    }.getOrNull()

    fun adopt(tmp: File, extension: String, mime: String, kind: AttachmentKind): NewAttachment {
        val target = file(UUID.randomUUID().toString() + "." + extension)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target)
            tmp.delete()
        }
        val duration = if (kind == AttachmentKind.PHOTO) null else durationOf(target)
        return NewAttachment(target.name, kind, mime, target.length(), duration, DevicePlace.fromFile(target, kind))
    }

    private fun durationOf(file: File): Long? = try {
        MediaMetadataRetriever().run {
            setDataSource(file.path)
            extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull().also { release() }
        }
    } catch (_: Exception) {
        null
    }
}

private fun EstadoActualizacion.toAppUpdate(): AppUpdate = when (this) {
    EstadoActualizacion.Inactivo -> AppUpdate.Idle
    EstadoActualizacion.Comprobando -> AppUpdate.Checking
    EstadoActualizacion.AlDia -> AppUpdate.UpToDate
    is EstadoActualizacion.Disponible -> AppUpdate.Available(info.versionName, info.notas)
    is EstadoActualizacion.Descargando -> AppUpdate.Downloading(porcentaje)
    EstadoActualizacion.Verificando -> AppUpdate.Verifying
    EstadoActualizacion.PidiendoPermiso -> AppUpdate.NeedsPermission
    EstadoActualizacion.Instalando -> AppUpdate.Installing
    is EstadoActualizacion.Error -> AppUpdate.Failed(
        when (tipo) {
            TipoError.SIN_RED -> T.updateNoConnection
            TipoError.HTTP, TipoError.MANIFIESTO -> T.updateNoInfo
            TipoError.DESCARGA -> T.updateNoDownload
            TipoError.HASH -> T.updateBadFile
            TipoError.INSTALACION -> mensaje ?: T.updateNoInstall
        },
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainActivity : ComponentActivity() {
    private var updater: Actualizador? = null
    private var updateState by mutableStateOf<AppUpdate>(AppUpdate.Idle)
    private lateinit var media: AndroidMediaStore
    private lateinit var repo: Repository
    private var onMedia: ((List<NewAttachment>) -> Unit)? = null
    private var onMicrophone: ((Boolean) -> Unit)? = null
    private var onBackup: ((Boolean) -> Unit)? = null
    private var captureFile: File? = null
    private var captureUri: Uri? = null
    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var player: MediaPlayer? = null
    private var playingPath: String? = null
    private var pendingRoute by mutableStateOf<String?>(null)
    private val settings by lazy { getSharedPreferences(PREFS_SETTINGS, MODE_PRIVATE) }
    // Estado de Compose: al cambiarlo en Ajustes, el tema se repinta en el acto.
    private var themeMode by mutableStateOf(ThemeMode.SYSTEM)
    private var language by mutableStateOf(AppLanguage.SYSTEM)
    private var driveCopy by mutableStateOf(DriveCopyStatus())
    // Dónde estabas al hacer la foto, el vídeo o la nota de voz: se pide al empezar y se espera al guardar.
    private var placeJob: Deferred<GeoPoint?>? = null
    private var capturePlace by mutableStateOf(false)
    private var saveToGallery by mutableStateOf(true)
    private var senderName by mutableStateOf("")
    private var afterPlacePermission: (() -> Unit)? = null
    private val placePermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        capturePlace = placeWanted() && DevicePlace.granted(this)
        val next = afterPlacePermission
        afterPlacePermission = null
        next?.invoke()
    }

    private fun placeWanted() = settings.getBoolean(KEY_PLACE, true)

    private fun askPlace(then: (() -> Unit)?) {
        afterPlacePermission = then
        settings.edit().putBoolean(KEY_PLACE_ASKED, true).apply()
        placePermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    /** La primera foto o el primer vídeo preguntan por la ubicación; después ya no, se cambia en Ajustes. */
    private fun withPlace(then: () -> Unit) {
        if (placeWanted() && !DevicePlace.granted(this) && !settings.getBoolean(KEY_PLACE_ASKED, false)) {
            askPlace { startPlace(); then() }
        } else {
            startPlace()
            then()
        }
    }

    private fun startPlace() {
        placeJob?.cancel()
        placeJob = if (placeWanted() && DevicePlace.granted(this)) lifecycleScope.async { DevicePlace.current(this@MainActivity) } else null
    }

    /** Lo que dice el archivo manda; si no dice nada, dónde estaba el móvil. */
    private suspend fun NewAttachment.located(): NewAttachment {
        if (place != null) return this
        val job = placeJob ?: return this
        return copy(place = withTimeoutOrNull(6_000) { job.await() })
    }

    private fun storedThemeMode(): ThemeMode =
        settings.getString(KEY_THEME, null)?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.SYSTEM

    /**
     * Iconos de las barras legibles sobre el tema que se ve, no sobre el del sistema: con «Claro» en un
     * teléfono oscuro, la hora saldría blanca sobre crema. [dark] null deja que lo decida el sistema.
     */
    private fun applySystemBars(dark: Boolean?) {
        when (dark) {
            null -> enableEdgeToEdge()
            true -> enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(SCRIM_DARK),
            )
            false -> enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.light(SCRIM_LIGHT, SCRIM_DARK),
            )
        }
    }

    // Hasta 100 de golpe, como WhatsApp (antes eran 10). No puede pasar del máximo del sistema o el selector falla.
    private var onCopying: ((Int) -> Unit)? = null
    private val gallery = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(GALLERY_LIMIT)) { uris ->
        if (uris.isNotEmpty() && onMedia != null) onCopying?.invoke(uris.size)
        deliver { uris.mapNotNull(media::import) }
    }
    // A qué experiencia va lo que se está eligiendo. Se guarda: el selector puede hacer que Android cierre la app.
    private var pendingImport: String? = null
    private val importVisual = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        pendingImport?.let { MediaImport.start(this, it, uris, "image/jpeg") }
    }
    private val importAudio = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        pendingImport?.let { MediaImport.start(this, it, uris, "audio/mp4") }
    }
    private val camera = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = captureFile
        deliver { if (ok && file != null) listOf(media.adopt(file, "jpg", "image/jpeg", AttachmentKind.PHOTO).located().alsoInGallery()) else emptyList() }
    }
    private val video = registerForActivityResult(ActivityResultContracts.CaptureVideo()) { ok ->
        val file = captureFile
        deliver { if (ok && file != null) listOf(media.adopt(file, "mp4", "video/mp4", AttachmentKind.VIDEO).located().alsoInGallery()) else emptyList() }
    }

    /** Lo hecho con la cámara, también en la galería del móvil si así está en Ajustes. */
    private fun NewAttachment.alsoInGallery(): NewAttachment {
        if (saveToGallery) PhoneGallery.save(this@MainActivity, media.file(relativePath), kind, place)
        return this
    }

    /** La tarjeta del envío, como JPEG en la caché; cada envío pisa la anterior. */
    private fun saveCard(card: ImageBitmap): Uri? = runCatching {
        val dir = java.io.File(cacheDir, "compartir").apply { mkdirs() }
        val file = java.io.File(dir, "tokimichi-${System.currentTimeMillis()}.jpg")
        dir.listFiles()?.forEach { it.delete() }
        file.outputStream().use { card.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
        FileProvider.getUriForFile(this, "$packageName.files", file)
    }.onFailure { AppLog.e("compartir", "No se pudo hacer la tarjeta", it) }.getOrNull()

    /** Lo que toca al volver de mandar algo: el siguiente envío, si lo hay. */
    private var afterShare: (() -> Unit)? = null
    private val shareFlow = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val next = afterShare
        afterShare = null
        next?.invoke()
    }

    /** El menú de compartir sin Tokimichi: mandarse un momento a sí misma no tiene sentido. */
    private fun chooser(send: Intent): Intent = Intent.createChooser(send, null).putExtra(
        Intent.EXTRA_EXCLUDE_COMPONENTS,
        arrayOf(android.content.ComponentName(this, ShareReceiverActivity::class.java)),
    )

    /** Abre un enlace siguiendo las redirecciones a mano: en cuanto una lleva coordenadas, basta. */
    private fun fetch(url: String): LinkPage? {
        var current = url
        repeat(6) {
            val conn = (java.net.URL(current).openConnection() as java.net.HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}) Tokimichi")
                setRequestProperty("Accept-Language", if (T.english) "en" else "es")
                // Sin esto, en Europa Google manda antes a su página de cookies y no se llega al sitio.
                setRequestProperty("Cookie", "SOCS=CAI; CONSENT=YES+")
            }
            try {
                val code = conn.responseCode
                if (code in 300..399) {
                    val location = conn.getHeaderField("Location") ?: return LinkPage(current, "")
                    current = java.net.URL(java.net.URL(current), location).toString()
                    if (PlaceLinks.pointInLink(current) != null) return LinkPage(current, "")
                } else {
                    val stream = if (code >= 400) conn.errorStream else conn.inputStream
                    val body = stream?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(16 * 1024)
                        while (out.size() < 600_000) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                        out.toString("UTF-8")
                    }.orEmpty()
                    return LinkPage(current, body)
                }
            } finally {
                conn.disconnect()
            }
        }
        return LinkPage(current, "")
    }
    private val microphone = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) beginRecording() else onMicrophone?.invoke(false)
    }
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    // Vuelta de la pantalla de Google donde se elige la cuenta y se da permiso para Drive.
    private val driveAuth = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        runCatching { Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(result.data) }
            .onSuccess { DriveCopy.connected(this, it) }
            .onFailure { DriveCopy.signInFailed(this) }
    }

    private fun connectDrive() {
        Identity.getAuthorizationClient(this).authorize(DriveCopy.request(null, signIn = true))
            .addOnSuccessListener { result ->
                val pending = result.pendingIntent
                if (result.hasResolution() && pending != null) {
                    driveAuth.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                } else {
                    DriveCopy.connected(this, result)
                }
            }
            .addOnFailureListener { DriveCopy.signInFailed(this) }
    }

    private val backup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val done = onBackup
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { writeBackup(uri) }
            done?.invoke(ok)
        }
    }

    private fun stopPlayback() {
        player?.release()
        player = null
        playingPath = null
    }

    /** Si sales de la app o se apaga la pantalla, el audio no sigue sonando. */
    override fun onStop() {
        stopPlayback()
        // Al salir de la app, por si se ha guardado algo: si no ha cambiado nada, no escribe.
        DriveCopy.copySoon(this)
        super.onStop()
    }

    /** Sin app de cámara (o desactivada) Android lanza ActivityNotFoundException: se avisa en el registro, sin cerrar la app. */
    private fun launchCapture(onPicked: (List<NewAttachment>) -> Unit, launch: () -> Unit) {
        try {
            launch()
        } catch (e: ActivityNotFoundException) {
            AppLog.w("camara", "No hay ninguna app de cámara para hacer la foto o el vídeo")
            onPicked(emptyList())
        }
    }

    private fun deliver(work: suspend () -> List<NewAttachment>) {
        val callback = onMedia ?: return
        lifecycleScope.launch { callback(withContext(Dispatchers.IO) { work() }) }
    }

    private fun newCapture(extension: String): Uri {
        val dir = File(cacheDir, "captura").apply { mkdirs() }
        val file = File(dir, UUID.randomUUID().toString() + "." + extension)
        captureFile = file
        return FileProvider.getUriForFile(this, "$packageName.files", file).also { captureUri = it }
    }

    private fun beginRecording() {
        try {
            val file = File(cacheDir, UUID.randomUUID().toString() + ".tmp")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(file.path)
            r.prepare()
            r.start()
            startPlace()
            recorder = r
            recordingFile = file
            // Que la pantalla no se apague a mitad: en segundo plano Android puede cortar el micrófono.
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onMicrophone?.invoke(true)
        } catch (e: Exception) {
            AppLog.e("voz", "No se pudo empezar a grabar", e)
            recorder = null
            onMicrophone?.invoke(false)
        }
    }

    private fun writeBackup(uri: Uri): Boolean = try {
        contentResolver.openOutputStream(uri)?.use { out ->
            // Esta copia lleva las fotos originales; la de Drive, en WebP.
            DriveCopy.writeZip(out, repo.exportJson(), media.all())
        } != null
    } catch (e: Exception) {
        AppLog.e("copia", "No se pudo guardar la copia", e)
        false
    }.also { if (it) AppLog.i("copia", "Copia guardada con ${media.all().size} archivos") }

    /** El registro va como archivo adjunto: el correo lo pone en [SUPPORT_EMAIL] y se puede cambiar de app. */
    private fun sendLogReport() {
        val header = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Android ${Build.VERSION.RELEASE} (${Build.VERSION.SDK_INT}) · " +
            "${Build.MANUFACTURER} ${Build.MODEL} · ${if (T.english) "en" else "es"}"
        val dir = File(cacheDir, "captura").apply { mkdirs() }
        val file = File(dir, "tokimichi-registro.txt").apply { writeText(AppLog.report(header)) }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, "${T.logSubject} ${BuildConfig.VERSION_NAME}")
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(send, T.sendLog)) }
            .onFailure { AppLog.e("registro", "No hay app para mandar el registro", it) }
    }

    private fun routeFrom(intent: Intent?): String? {
        val experience = intent?.getStringExtra(CheckInScheduler.EXTRA_EXPERIENCE) ?: return null
        val prompt = intent.getIntExtra(CheckInScheduler.EXTRA_PROMPT, CHECK_IN_PROMPTS.lastIndex)
        intent.removeExtra(CheckInScheduler.EXTRA_EXPERIENCE)
        // Al abrir el aviso ya se ha atendido: no debe quedarse en la barra.
        NotificationManagerCompat.from(this).cancel(CheckInScheduler.NOTIFICATION_ID)
        return "moment|$experience|$prompt"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        routeFrom(intent)?.let { pendingRoute = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        language = storedLanguage(this)
        useAppLanguage(this)
        themeMode = storedThemeMode()
        saveToGallery = settings.getBoolean(KEY_GALLERY, true)
        senderName = settings.getString(KEY_SENDER, null).orEmpty()
        // Ya desde el primer fotograma, antes de que Compose pinte nada.
        applySystemBars(
            when (themeMode) {
                ThemeMode.SYSTEM -> null
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            },
        )
        super.onCreate(savedInstanceState)
        Graph.startLog(this)
        media = Graph.media(this)
        repo = Graph.repository(this)
        pendingImport = savedInstanceState?.getString(STATE_PENDING_IMPORT)
        // Solo en un arranque limpio: si se restaura un borrador, sus archivos siguen siendo suyos.
        if (savedInstanceState == null) {
            // Lo que una subida en marcha está copiando aún no tiene fila: no es un huérfano.
            if (!MediaImport.running) repo.sweepOrphans()
            CheckInScheduler.reschedule(this)
            pendingRoute = routeFrom(intent)
        }
        DriveCopy.load(this)
        DriveCopy.schedule(this)
        lifecycleScope.launch { DriveCopy.status.collect { driveCopy = it } }

        val platform = object : Platform {
            override fun fileUri(relativePath: String) = Uri.fromFile(media.file(relativePath)).toString()

            override fun pickFromGallery(onCopying: (Int) -> Unit, onPicked: (List<NewAttachment>) -> Unit) {
                onMedia = onPicked
                this@MainActivity.onCopying = onCopying
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }

            override fun importVisual(experienceId: String) {
                pendingImport = experienceId
                importVisual.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }

            override fun importAudio(experienceId: String) {
                pendingImport = experienceId
                importAudio.launch(arrayOf("audio/*"))
            }

            override fun importStatus(): ImportStatus? = MediaImport.status

            override fun clearImportStatus() = MediaImport.clear()

            override fun takePhoto(onPicked: (List<NewAttachment>) -> Unit) {
                onMedia = onPicked
                withPlace { launchCapture(onPicked) { camera.launch(newCapture("jpg")) } }
            }

            override fun recordVideo(onPicked: (List<NewAttachment>) -> Unit) {
                onMedia = onPicked
                withPlace { launchCapture(onPicked) { video.launch(newCapture("mp4")) } }
            }

            override fun startVoice(onStarted: (Boolean) -> Unit) {
                onMicrophone = onStarted
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                    beginRecording()
                } else {
                    microphone.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            override fun stopVoice(): NewAttachment? {
                val r = recorder ?: return null
                val file = recordingFile
                recorder = null
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                return try {
                    r.stop()
                    r.release()
                    // La nota se guarda al momento: si la ubicación aún no ha llegado, va sin ella.
                    val here = placeJob?.takeIf { it.isCompleted && !it.isCancelled }?.getCompleted()
                    file?.let { media.adopt(it, "m4a", "audio/mp4", AttachmentKind.AUDIO).copy(place = here) }
                } catch (_: Exception) {
                    // Una grabación demasiado corta no tiene audio que guardar.
                    r.release()
                    file?.delete()
                    null
                }
            }

            override fun pauseVoice() {
                runCatching { recorder?.pause() }
            }

            override fun resumeVoice() {
                runCatching { recorder?.resume() }
            }

            override fun discardVoice() {
                val r = recorder ?: return
                recorder = null
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                runCatching { r.stop() }
                r.release()
                recordingFile?.delete()
            }

            override fun voiceLevel(): Float =
                runCatching { (recorder?.maxAmplitude ?: 0) / 32767f }.getOrDefault(0f)

            override fun playVoice(relativePath: String) {
                val current = player
                if (current != null && playingPath == relativePath) {
                    current.start()
                    return
                }
                stopPlayback()
                try {
                    player = MediaPlayer().apply {
                        setDataSource(media.file(relativePath).path)
                        setOnCompletionListener { stopPlayback() }
                        prepare()
                        start()
                    }
                    playingPath = relativePath
                } catch (_: Exception) {
                    stopPlayback()
                }
            }

            override fun pausePlayback() {
                runCatching { player?.pause() }
            }

            override fun stopPlayback() = this@MainActivity.stopPlayback()

            override fun playbackState(): Playback? {
                val p = player ?: return null
                val path = playingPath ?: return null
                return runCatching {
                    Playback(path, p.isPlaying, p.currentPosition.toLong(), p.duration.toLong())
                }.getOrNull()
            }

            override fun playVideo(relativePath: String) {
                startActivity(Intent(this@MainActivity, VideoActivity::class.java).putExtra(VideoActivity.EXTRA_PATH, relativePath))
            }

            override fun openMap(place: GeoPoint, label: String) {
                val geo = Uri.parse("geo:${place.query()}?q=${place.query()}(${Uri.encode(label)})")
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, geo))
                } catch (_: ActivityNotFoundException) {
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(place.mapsLink()))) }
                }
            }

            override fun shareMedia(relativePath: String, kind: AttachmentKind, place: GeoPoint?, label: String) {
                val file = media.file(relativePath)
                if (!file.exists()) return
                val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = if (kind == AttachmentKind.VIDEO) "video/*" else "image/*"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_TEXT, if (place != null) "$label\n${place.mapsLink()}" else label)
                    // Sin el ClipData, el menú de compartir no enseña la vista previa de la foto.
                    clipData = android.content.ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { startActivity(chooser(send)) }
                    .onFailure { AppLog.e("compartir", "No hay app para compartir", it) }
            }

            // Siempre el menú de compartir: así se elige WhatsApp, LINE o lo que toque cada vez.
            override val shareApp: String? get() = null

            private var slideStamp = 0L

            override fun slideFile(image: ImageBitmap, index: Int): String? = runCatching {
                val dir = java.io.File(cacheDir, "montaje").apply { mkdirs() }
                if (index == 0) {
                    dir.listFiles()?.forEach { it.delete() }
                    slideStamp = System.currentTimeMillis()
                }
                val file = java.io.File(dir, "montaje_$slideStamp-${(index + 1).toString().padStart(3, '0')}.jpg")
                file.outputStream().use { image.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                file.absolutePath
            }.onFailure { AppLog.e("montaje", "No se pudo guardar una diapositiva", it) }.getOrNull()

            override fun shareFile(path: String, mime: String) {
                val uri = runCatching { FileProvider.getUriForFile(this@MainActivity, "$packageName.files", java.io.File(path)) }
                    .onFailure { AppLog.e("montaje", "No se pudo compartir el archivo", it) }.getOrNull() ?: return
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = android.content.ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { startActivity(chooser(send)) }.onFailure { AppLog.e("montaje", "No hay app para mandar el archivo", it) }
            }

            override fun shareSlides(paths: List<String>) {
                val uris = ArrayList(
                    paths.mapNotNull { path ->
                        runCatching { FileProvider.getUriForFile(this@MainActivity, "$packageName.files", java.io.File(path)) }
                            .onFailure { AppLog.e("montaje", "No se pudo compartir una diapositiva", it) }.getOrNull()
                    },
                )
                if (uris.isEmpty()) return
                val send = Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                send.type = "image/jpeg"
                send.clipData = android.content.ClipData.newRawUri(null, uris[0]).also { clip ->
                    uris.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) }
                }
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { startActivity(chooser(send)) }.onFailure { AppLog.e("montaje", "No hay app para mandar el montaje", it) }
            }

            override val canSaveImages: Boolean get() = PhoneGallery.available

            override fun saveSlides(paths: List<String>, done: (Int) -> Unit) {
                done(paths.count { PhoneGallery.saveSlide(this@MainActivity, java.io.File(it)) })
            }


            override fun shareFiles(text: String, files: List<Attachment>, card: ImageBitmap?, then: (() -> Unit)?) {
                val cardUri = card?.let { saveCard(it) }
                val uris = ArrayList(
                    listOfNotNull(cardUri) + files.mapNotNull { a ->
                        media.file(a.relativePath).takeIf { it.exists() }
                            ?.let { FileProvider.getUriForFile(this@MainActivity, "$packageName.files", it) }
                    },
                )
                val onlyVideos = cardUri == null && files.isNotEmpty() && files.all { it.kind == AttachmentKind.VIDEO }
                val send = if (uris.size > 1) {
                    Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                } else {
                    Intent(Intent.ACTION_SEND).apply { uris.firstOrNull()?.let { putExtra(Intent.EXTRA_STREAM, it) } }
                }
                send.type = when {
                    uris.isEmpty() -> "text/plain"
                    onlyVideos -> "video/*"
                    else -> "image/*"
                }
                // Sin texto, nada: con varias fotos el mensaje va en la tarjeta.
                if (text.isNotBlank()) send.putExtra(Intent.EXTRA_TEXT, text)
                if (uris.isNotEmpty()) {
                    send.clipData = android.content.ClipData.newRawUri(null, uris[0]).also { clip ->
                        uris.drop(1).forEach { clip.addItem(android.content.ClipData.Item(it)) }
                    }
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                afterShare = then
                runCatching { shareFlow.launch(chooser(send)) }
                    .onFailure {
                        afterShare = null
                        AppLog.e("compartir", "No hay app para mandar el momento", it)
                    }
            }

            override val accountName: String? get() = driveCopy.name

            override var senderName: String
                get() = this@MainActivity.senderName
                set(value) {
                    this@MainActivity.senderName = value
                    settings.edit().putString(KEY_SENDER, value).apply()
                }

            override var saveToGallery: Boolean
                get() = this@MainActivity.saveToGallery && PhoneGallery.available
                set(value) {
                    this@MainActivity.saveToGallery = value
                    settings.edit().putBoolean(KEY_GALLERY, value).apply()
                }

            override fun currentPlace(onResult: (GeoPoint?) -> Unit) {
                val go = {
                    if (DevicePlace.granted(this@MainActivity)) {
                        lifecycleScope.launch { onResult(DevicePlace.current(this@MainActivity)) }
                    } else {
                        onResult(null)
                    }
                }
                if (DevicePlace.granted(this@MainActivity)) go() else askPlace { go() }
            }

            override suspend fun searchPlaces(query: String): List<PlaceHit> = PlaceSearch.find(this@MainActivity, query)

            override suspend fun fetchLink(url: String): LinkPage? = withContext(Dispatchers.IO) {
                runCatching { fetch(url) }.onFailure { AppLog.w("mapa", "No se pudo abrir el enlace: ${it.message}") }.getOrNull()
            }

            override val sharedText: String? get() = SharedInbox.text
            override fun consumeSharedText() {
                SharedInbox.text = null
            }
            override val acceptsSharedText: Boolean get() = true

            override val capturePlace: Boolean
                get() = this@MainActivity.capturePlace

            override fun setCapturePlace(on: Boolean) {
                settings.edit().putBoolean(KEY_PLACE, on).apply()
                if (!on) {
                    this@MainActivity.capturePlace = false
                } else if (DevicePlace.granted(this@MainActivity)) {
                    this@MainActivity.capturePlace = true
                } else if (settings.getBoolean(KEY_PLACE_ASKED, false) &&
                    !shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)
                ) {
                    // Tras dos «No permitir», Android ya no vuelve a preguntar y el interruptor no hacía nada:
                    // se abre la ficha de la app en los ajustes del móvil para darlo desde ahí.
                    runCatching {
                        startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                    }
                } else {
                    askPlace(null)
                }
            }

            override fun rescheduleCheckIns() = CheckInScheduler.reschedule(this@MainActivity)

            override fun requestNotifications() {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }

            override fun sendLog() = sendLogReport()

            override fun exportBackup(onDone: (Boolean) -> Unit) {
                onBackup = onDone
                backup.launch(T.backupFileName)
            }

            override fun driveCopy(): DriveCopyStatus = this@MainActivity.driveCopy

            override fun enableDriveCopy() = connectDrive()

            override fun disableDriveCopy() = DriveCopy.disconnect(this@MainActivity)

            override fun copyToDriveNow() = DriveCopy.copyNow(this@MainActivity)

            override fun updateStatus(): AppUpdate? = if (updater == null) null else updateState

            override fun checkForUpdates() {
                updater?.let { lifecycleScope.launch { it.comprobar(Modo.MANUAL) } }
            }

            override fun installUpdate() {
                updater?.actualizarAhora()
            }

            override val appVersion = BuildConfig.VERSION_NAME
            override val galleryKeepsPlace = false

            override var themeMode: ThemeMode
                get() = this@MainActivity.themeMode
                set(value) {
                    this@MainActivity.themeMode = value
                    settings.edit().putString(KEY_THEME, value.name).apply()
                }

            override var language: AppLanguage
                get() = this@MainActivity.language
                set(value) {
                    if (value == this@MainActivity.language) return
                    this@MainActivity.language = value
                    saveLanguage(this@MainActivity, value)
                    // En Android 13+ el cambio de configuración ya recrea la actividad; antes, no.
                    if (Build.VERSION.SDK_INT < 33) recreate()
                }
        }
        // Solo en la versión publicada: la de pruebas es otro paquete y no tiene a qué actualizarse.
        updater = if (BuildConfig.DEBUG) null else Graph.updater(this)
        updater?.let { u ->
            lifecycleScope.launch { u.estado.collect { updateState = it.toAppUpdate() } }
            u.programarPeriodica()
            if (savedInstanceState == null) lifecycleScope.launch { u.comprobar(Modo.AUTOMATICO) }
        }
        SingletonImageLoader.setSafe { ctx ->
            ImageLoader.Builder(ctx).components { add(VideoFrameDecoder.Factory()) }.build()
        }
        setContent {
            val state = rememberAppState()
            // Cambia con Ajustes y, en «Automático», con el modo del teléfono.
            val dark = themeMode.isDark()
            LaunchedEffect(dark) { applySystemBars(dark) }
            BackHandler(enabled = state.canGoBack) { state.back() }
            LaunchedEffect(pendingRoute) {
                pendingRoute?.let {
                    state.openOver("experience|${it.split("|")[1]}", it)
                    pendingRoute = null
                }
            }
            App(state, repo, platform)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING_IMPORT, pendingImport)
    }

    override fun onResume() {
        super.onResume()
        // El permiso se puede quitar o dar desde los ajustes del móvil con la app abierta.
        capturePlace = placeWanted() && DevicePlace.granted(this)
        // Vuelta de la pantalla de «instalar apps desconocidas»: sigue la actualización.
        updater?.onPermisoQuizaConcedido()
    }

    override fun onDestroy() {
        // Si la app se cierra grabando, no se deja el micrófono abierto.
        recorder?.release()
        recorder = null
        super.onDestroy()
    }

    private companion object {
        const val STATE_PENDING_IMPORT = "subida_pendiente"
        const val PREFS_SETTINGS = "ajustes"
        const val KEY_THEME = "tema"
        const val KEY_GALLERY = "guardar_en_galeria"
        const val KEY_SENDER = "nombre_al_enviar"
        const val KEY_PLACE = "guardar_ubicacion"
        const val KEY_PLACE_ASKED = "ubicacion_preguntada"

        // Los mismos velos que pone enableEdgeToEdge() por defecto tras la navegación de tres botones.
        val SCRIM_LIGHT = AndroidColor.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val SCRIM_DARK = AndroidColor.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}

/** Cuántas fotos y vídeos se pueden elegir de una vez en la galería de un momento. */
private val GALLERY_LIMIT: Int =
    if (android.os.Build.VERSION.SDK_INT >= 33) minOf(100, android.provider.MediaStore.getPickImagesMaxLimit()) else 100
