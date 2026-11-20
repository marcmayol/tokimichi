package com.marcmayol.tokimichi

import android.accounts.Account
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Copia automática en el Google Drive del usuario, tras iniciar sesión con Google desde Ajustes.
 *
 * Va a una carpeta «Tokimichi» de su Drive: experiencias.json y la subcarpeta media/ con un archivo
 * por foto, vídeo o audio. Las fotos van en WebP, a 2048 px de lado como mucho, para que pesen poco;
 * vídeos y audios, tal cual. Cada vez solo se sube lo nuevo y se borra de Drive lo que se ha borrado
 * en la app. El permiso es drive.file: la app solo ve lo que crea ella, nunca el resto del Drive.
 */
object DriveCopy {
    private const val PREFS = "copia_drive"
    private const val KEY_ACCOUNT = "cuenta"
    private const val KEY_NAME = "nombre_cuenta"
    private const val KEY_FOLDER = "carpeta"
    private const val KEY_MEDIA = "carpeta_media"
    private const val KEY_JSON = "json"
    private const val KEY_JSON_SIGNATURE = "firma_json"
    private const val KEY_LAST_AT = "ultima"
    private const val KEY_LAST_COUNT = "archivos"
    private const val KEY_FAILURE = "fallo"
    private const val UPLOADED_FILE = "drive_subidos.json"
    private const val WORK_DAILY = "copia_drive_diaria"
    private const val WORK_SOON = "copia_drive_pronto"

    private const val MAX_SIDE = 2048
    private const val WEBP_QUALITY = 80

    private val SCOPES = listOf(Scope("https://www.googleapis.com/auth/drive.file"), Scope("email"))
    // Al iniciar sesión a mano se pide también el nombre, para firmar lo que se manda. En segundo plano
    // no: quien entró antes de pedirlo tendría que volver a dar permiso y la copia se pararía.
    private val SIGN_IN_SCOPES = SCOPES + Scope("profile")

    private val _status = MutableStateFlow(DriveCopyStatus())
    val status: StateFlow<DriveCopyStatus> = _status
    private val running = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Lee lo guardado. Llamar al arrancar, antes de pintar Ajustes. */
    fun load(context: Context) {
        val p = prefs(context)
        // La 0.7.0 copiaba a un archivo elegido a mano: esa configuración ya no sirve.
        if (p.contains("uri")) p.edit().remove("uri").remove("nombre").remove("firma").remove("tamano").apply()
        _status.value = _status.value.copy(
            account = p.getString(KEY_ACCOUNT, null),
            name = p.getString(KEY_NAME, null),
            running = running.isLocked,
            lastCopyAt = p.getLong(KEY_LAST_AT, 0L).takeIf { it > 0 }?.let(Instant::fromEpochMilliseconds),
            files = p.getInt(KEY_LAST_COUNT, 0),
            failed = p.getString(KEY_FAILURE, null)?.let { name -> DriveCopyFailure.entries.firstOrNull { it.name == name } },
        )
    }

    /** Lo que se pide a Google. Con cuenta, para pedir el token en segundo plano sin preguntar. */
    fun request(account: String?, signIn: Boolean = false): AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(if (signIn) SIGN_IN_SCOPES else SCOPES)
        .apply { if (account != null) setAccount(Account(account, "com.google")) }
        .build()

    /** El usuario ha dado permiso: se averigua su correo, se guarda y se hace la primera copia. */
    fun connected(context: Context, result: AuthorizationResult) {
        val app = context.applicationContext
        val token = result.accessToken
        if (token == null) {
            signInFailed(app)
            return
        }
        _status.value = _status.value.copy(running = true, failed = null)
        scope.launch {
            val profile = runCatching { DriveApi(token).profile() }.getOrNull()
            val email = profile?.first
            if (email == null) {
                signInFailed(app)
                return@launch
            }
            prefs(app).edit().putString(KEY_ACCOUNT, email).putString(KEY_NAME, profile.second).remove(KEY_FAILURE).apply()
            load(app)
            schedule(app)
            copySoon(app, delayMinutes = 0)
        }
    }

    fun signInFailed(context: Context) {
        prefs(context).edit().putString(KEY_FAILURE, DriveCopyFailure.SIGN_IN.name).apply()
        load(context)
        _status.value = _status.value.copy(running = false)
    }

    /** Cierra la sesión: revoca el permiso en Google y deja de copiar. Lo copiado se queda en Drive. */
    fun disconnect(context: Context) {
        val app = context.applicationContext
        val account = prefs(app).getString(KEY_ACCOUNT, null)
        WorkManager.getInstance(app).cancelUniqueWork(WORK_DAILY)
        WorkManager.getInstance(app).cancelUniqueWork(WORK_SOON)
        prefs(app).edit().clear().apply()
        File(app.filesDir, UPLOADED_FILE).delete()
        load(app)
        if (account != null) scope.launch {
            runCatching {
                val token = token(app, account) ?: return@runCatching
                DriveApi(token).revoke()
                GoogleAuthUtil.clearToken(app, token)
            }
        }
    }

    /** Una vez al día con conexión, aunque no se abra la app. Si ya estaba programada, no se toca. */
    fun schedule(context: Context) {
        if (prefs(context).getString(KEY_ACCOUNT, null) == null) return
        val request = PeriodicWorkRequestBuilder<DriveCopyWorker>(1, TimeUnit.DAYS)
            .setConstraints(constraints())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    /** Al salir de la app o al terminar una subida: una copia en unos minutos con lo nuevo. */
    fun copySoon(context: Context, delayMinutes: Long = 2) {
        if (prefs(context).getString(KEY_ACCOUNT, null) == null) return
        val request = OneTimeWorkRequestBuilder<DriveCopyWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        val policy = if (delayMinutes == 0L) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_SOON, policy, request)
    }

    /** «Copiar ahora»: vuelve a subir el JSON aunque no haya cambiado y repasa los archivos. */
    fun copyNow(context: Context) {
        prefs(context).edit().remove(KEY_JSON_SIGNATURE).apply()
        copySoon(context, delayMinutes = 0)
    }

    /** Token de acceso sin preguntar nada; null si Google quiere que el usuario vuelva a dar permiso. */
    private fun token(context: Context, account: String): String? {
        val result = Tasks.await(Identity.getAuthorizationClient(context).authorize(request(account)), 60, TimeUnit.SECONDS)
        return if (result.hasResolution()) null else result.accessToken
    }

    /** Hace la copia. Devuelve false solo si hay que reintentar más tarde. */
    suspend fun run(context: Context): Boolean = running.withLock {
        val p = prefs(context)
        val account = p.getString(KEY_ACCOUNT, null) ?: return@withLock true
        _status.value = _status.value.copy(running = true, done = 0, total = 0)
        try {
            withContext(Dispatchers.IO) {
                var token = runCatching { token(context, account) }.getOrNull()
                if (token == null) {
                    fail(context, DriveCopyFailure.SIGN_IN)
                    return@withContext true
                }
                try {
                    sync(context, DriveApi(token))
                } catch (_: DriveApi.Unauthorized) {
                    // El token caducó entre medias: se tira y se pide otro una vez.
                    GoogleAuthUtil.clearToken(context, token)
                    token = runCatching { token(context, account) }.getOrNull()
                    if (token == null) {
                        fail(context, DriveCopyFailure.SIGN_IN)
                        return@withContext true
                    }
                    sync(context, DriveApi(token))
                }
                true
            }
        } catch (e: Exception) {
            AppLog.e("drive", "Falló la copia en Drive", e)
            fail(context, DriveCopyFailure.NETWORK)
            false
        } finally {
            // Aún dentro del cerrojo: load() lo vería cogido y diría que sigue copiando.
            load(context)
            _status.value = _status.value.copy(running = false)
        }
    }

    private fun sync(context: Context, drive: DriveApi) {
        val p = prefs(context)
        val repo = Graph.repository(context)
        val media = Graph.media(context)

        val previousFolder = p.getString(KEY_FOLDER, null)
        val folder = drive.ensureFolder("Tokimichi", "root", previousFolder)
        // Si la carpeta se ha borrado en Drive, se vuelve a subir todo a la nueva.
        if (folder != previousFolder) {
            p.edit().putString(KEY_FOLDER, folder).remove(KEY_MEDIA).remove(KEY_JSON).remove(KEY_JSON_SIGNATURE).apply()
            File(context.filesDir, UPLOADED_FILE).delete()
        }
        val previousMedia = p.getString(KEY_MEDIA, null)
        val mediaFolder = drive.ensureFolder("media", folder, previousMedia)
        if (mediaFolder != previousMedia) {
            p.edit().putString(KEY_MEDIA, mediaFolder).apply()
            File(context.filesDir, UPLOADED_FILE).delete()
        }

        val uploaded = loadUploaded(context)
        val files = media.all().sortedBy { it.name }
        val local = files.mapTo(mutableSetOf()) { it.name }

        // Lo borrado en la app también se borra de Drive.
        uploaded.keys.filter { it !in local }.forEach { path ->
            drive.delete(uploaded.getValue(path))
            uploaded.remove(path)
            saveUploaded(context, uploaded)
        }

        val photos = repo.photoPaths()
        val pending = files.filter { it.name !in uploaded }
        var done = files.size - pending.size
        _status.value = _status.value.copy(done = done, total = files.size)
        pending.forEach { file ->
            val webp = if (file.name in photos) runCatching { webpBytes(file) }.getOrNull() else null
            val id = if (webp != null) {
                drive.upload(webpName(file.name), mediaFolder, "image/webp", webp)
            } else {
                drive.upload(file.name, mediaFolder, mimeOf(file), file)
            }
            uploaded[file.name] = id
            // Se guarda tras cada archivo: si se corta, la próxima vez sigue donde lo dejó.
            saveUploaded(context, uploaded)
            done++
            _status.value = _status.value.copy(done = done)
        }

        val name = { a: Attachment ->
            if (a.relativePath in photos && a.relativePath in uploaded) webpName(a.relativePath) else a.relativePath
        }
        val signature = sha256(repo.exportJson(exportedAt = null, fileName = name))
        val jsonId = p.getString(KEY_JSON, null)
        if (jsonId == null || signature != p.getString(KEY_JSON_SIGNATURE, null)) {
            val bytes = repo.exportJson(fileName = name).toByteArray()
            val id = if (jsonId != null && drive.update(jsonId, "application/json", bytes)) jsonId
            else drive.upload("experiencias.json", folder, "application/json", bytes)
            p.edit().putString(KEY_JSON, id).putString(KEY_JSON_SIGNATURE, signature).apply()
        }
        p.edit()
            .putLong(KEY_LAST_AT, System.currentTimeMillis())
            .putInt(KEY_LAST_COUNT, files.size)
            .remove(KEY_FAILURE)
            .apply()
    }

    private fun fail(context: Context, failure: DriveCopyFailure) {
        AppLog.w("drive", "Copia en Drive no hecha: $failure")
        prefs(context).edit().putString(KEY_FAILURE, failure.name).apply()
    }

    private fun loadUploaded(context: Context): MutableMap<String, String> {
        val file = File(context.filesDir, UPLOADED_FILE)
        if (!file.exists()) return mutableMapOf()
        return runCatching {
            Json.parseToJsonElement(file.readText()).jsonObject.mapValuesTo(mutableMapOf()) { it.value.jsonPrimitive.content }
        }.getOrDefault(mutableMapOf())
    }

    private fun saveUploaded(context: Context, uploaded: Map<String, String>) {
        val tmp = File(context.filesDir, "$UPLOADED_FILE.tmp")
        tmp.writeText(JsonObject(uploaded.mapValues { JsonPrimitive(it.value) }).toString())
        tmp.renameTo(File(context.filesDir, UPLOADED_FILE))
    }

    private fun mimeOf(file: File): String = when (file.extension.lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "heic" -> "image/heic"
        "mp4" -> "video/mp4"
        "m4a" -> "audio/mp4"
        "mp3" -> "audio/mpeg"
        else -> "application/octet-stream"
    }

    private fun webpName(name: String) = name.substringBeforeLast('.') + ".webp"

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    /**
     * El formato de «Guardar una copia»: experiencias.json y la carpeta media/. Compresión rápida:
     * fotos, vídeos y audios ya van comprimidos y apretar más solo gasta batería.
     */
    fun writeZip(
        out: OutputStream,
        json: String,
        files: List<File>,
        entry: (File) -> Pair<String, ByteArray?> = { it.name to null },
    ) {
        ZipOutputStream(out.buffered()).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry("experiencias.json"))
            zip.write(json.toByteArray())
            zip.closeEntry()
            files.forEach { file ->
                // [entry] da el nombre y, si cambia, el contenido; si no, el archivo va tal cual.
                val (name, bytes) = entry(file)
                zip.putNextEntry(ZipEntry("media/$name"))
                if (bytes != null) zip.write(bytes) else file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /** La foto girada como se ve, a [MAX_SIDE] px de lado como mucho, en WebP. */
    fun webpBytes(file: File): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "No es una imagen" }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("No se pudo leer la foto")
        val matrix = Matrix()
        val scale = MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height)
        if (scale < 1f) matrix.postScale(scale, scale)
        val rotation = runCatching {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (rotation != 0f) matrix.postRotate(rotation)
        val bitmap = if (matrix.isIdentity) decoded else
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
        try {
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
            else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
            val out = java.io.ByteArrayOutputStream()
            check(bitmap.compress(format, WEBP_QUALITY, out)) { "No se pudo pasar a WebP" }
            return out.toByteArray()
        } finally {
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
        }
    }
}

/** Lo justo de la API REST de Drive v3, sin librerías: carpetas, subir, actualizar y borrar. */
internal class DriveApi(private val token: String) {
    class Unauthorized : IOException("Token caducado")

    private val json = Json { ignoreUnknownKeys = true }

    private fun open(url: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            if (method == "PATCH") {
                // HttpURLConnection no sabe hacer PATCH; las API de Google aceptan este atajo.
                requestMethod = "POST"
                setRequestProperty("X-HTTP-Method-Override", "PATCH")
            } else {
                requestMethod = method
            }
            setRequestProperty("Authorization", "Bearer $token")
            connectTimeout = 30_000
            readTimeout = 120_000
        }

    private fun HttpURLConnection.body(): String {
        val code = responseCode
        if (code == 401) throw Unauthorized()
        val stream = if (code in 200..299) inputStream else errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw IOException("Drive respondió $code: ${text.take(200)}")
        return text
    }

    private fun HttpURLConnection.sendJson(text: String) {
        doOutput = true
        setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        outputStream.use { it.write(text.toByteArray()) }
    }

    private fun field(text: String, name: String) = json.parseToJsonElement(text).jsonObject[name]?.jsonPrimitive?.content

    fun email(): String? = profile().first

    /** El correo y el nombre de pila (o el completo) de la cuenta. El nombre solo llega con el permiso «profile». */
    fun profile(): Pair<String?, String?> = open("https://www.googleapis.com/oauth2/v3/userinfo", "GET").run {
        val text = body()
        field(text, "email") to (field(text, "given_name") ?: field(text, "name"))?.takeIf { it.isNotBlank() }
    }

    fun revoke() {
        val c = open("https://oauth2.googleapis.com/revoke?token=" + URLEncoder.encode(token, "UTF-8"), "POST")
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        c.outputStream.use { }
        c.responseCode
    }

    /** La carpeta guardada si sigue viva; si no, la que la app creó con ese nombre; si no, una nueva. */
    fun ensureFolder(name: String, parent: String, known: String?): String {
        if (known != null) {
            val c = open("https://www.googleapis.com/drive/v3/files/$known?fields=id,trashed", "GET")
            val found = try {
                c.body()
            } catch (e: Unauthorized) {
                throw e
            } catch (_: IOException) {
                null
            }
            val trashed = found?.let { field(it, "trashed") }
            if (found != null && trashed != "true") return known
        }
        val q = "name = '$name' and mimeType = '$FOLDER' and '$parent' in parents and trashed = false"
        val search = open("https://www.googleapis.com/drive/v3/files?fields=files(id)&q=" + URLEncoder.encode(q, "UTF-8"), "GET").body()
        json.parseToJsonElement(search).jsonObject["files"]?.let { files ->
            val first = (files as? kotlinx.serialization.json.JsonArray)?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.content
            if (first != null) return first
        }
        val create = open("https://www.googleapis.com/drive/v3/files?fields=id", "POST")
        create.sendJson("""{"name":${JsonPrimitive(name)},"mimeType":"$FOLDER","parents":["$parent"]}""")
        return field(create.body(), "id") ?: throw IOException("Drive no devolvió la carpeta")
    }

    /** Subida reanudable: sirve igual para una foto que para un vídeo largo, sin cargarlo en memoria. */
    private fun startUpload(name: String, parent: String, mime: String, length: Long): String {
        val c = open("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id", "POST")
        c.setRequestProperty("X-Upload-Content-Type", mime)
        c.setRequestProperty("X-Upload-Content-Length", length.toString())
        c.sendJson("""{"name":${JsonPrimitive(name)},"parents":["$parent"]}""")
        c.body()
        return c.getHeaderField("Location") ?: throw IOException("Drive no devolvió dónde subir")
    }

    private fun put(location: String, mime: String, length: Long, write: (OutputStream) -> Unit): String {
        val c = (URL(location).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            setFixedLengthStreamingMode(length)
            setRequestProperty("Content-Type", mime)
            connectTimeout = 30_000
            readTimeout = 300_000
        }
        c.outputStream.use(write)
        return field(c.body(), "id") ?: throw IOException("Drive no devolvió el archivo")
    }

    fun upload(name: String, parent: String, mime: String, bytes: ByteArray): String =
        put(startUpload(name, parent, mime, bytes.size.toLong()), mime, bytes.size.toLong()) { it.write(bytes) }

    fun upload(name: String, parent: String, mime: String, file: File): String =
        put(startUpload(name, parent, mime, file.length()), mime, file.length()) { out -> file.inputStream().use { it.copyTo(out) } }

    /** Sobrescribe el contenido. false si el archivo ya no existe y hay que crearlo de nuevo. */
    fun update(id: String, mime: String, bytes: ByteArray): Boolean {
        val c = open("https://www.googleapis.com/upload/drive/v3/files/$id?uploadType=media&fields=id", "PATCH")
        c.doOutput = true
        c.setRequestProperty("Content-Type", mime)
        c.outputStream.use { it.write(bytes) }
        if (c.responseCode == 404) return false
        c.body()
        return true
    }

    /** Borra un archivo que creó la app. Si ya no estaba, no pasa nada. */
    fun delete(id: String) {
        val c = open("https://www.googleapis.com/drive/v3/files/$id", "DELETE")
        if (c.responseCode == 404) return
        c.body()
    }

    private companion object {
        const val FOLDER = "application/vnd.google-apps.folder"
    }
}

class DriveCopyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        if (DriveCopy.run(applicationContext)) Result.success() else Result.retry()
}
