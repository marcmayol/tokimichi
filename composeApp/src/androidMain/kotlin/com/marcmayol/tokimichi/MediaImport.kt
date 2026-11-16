package com.marcmayol.tokimichi

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone

/** Vive fuera de la pantalla: girar el móvil o salir de la experiencia no corta la copia. */
object MediaImport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    var status by mutableStateOf<ImportStatus?>(null)
        private set

    val running: Boolean
        get() = status?.finished == false

    fun clear() {
        if (!running) status = null
    }

    fun start(context: Context, experienceId: String, uris: List<Uri>, fallbackMime: String) {
        if (uris.isEmpty() || running) return
        val app = context.applicationContext
        status = ImportStatus(experienceId, 0, uris.size)
        scope.launch {
            val media = Graph.media(app)
            val repo = Graph.repository(app)
            val zone = TimeZone.currentSystemDefault()
            val files = uris.mapIndexedNotNull { index, uri ->
                val file = runCatching { media.importWithDate(uri, fallbackMime, zone) }
                    .onFailure { AppLog.e("subida", "No se pudo copiar el archivo ${index + 1} de ${uris.size}", it) }
                    .getOrNull()
                status = ImportStatus(experienceId, index + 1, uris.size)
                file
            }
            val undated = runCatching { repo.importMoments(experienceId, files, zone) }
                .onFailure { AppLog.e("subida", "No se pudieron guardar los momentos", it) }
            AppLog.i("subida", "Subida: ${files.size} de ${uris.size} archivos, ${undated.getOrDefault(0)} sin fecha")
            CheckInScheduler.reschedule(app)
            DriveCopy.copySoon(app)
            val added = if (undated.isSuccess) files.size else 0
            status = ImportStatus(
                experienceId, uris.size, uris.size, finished = true,
                added = added, failed = uris.size - added, undated = undated.getOrDefault(0),
            )
        }
    }
}
