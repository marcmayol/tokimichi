package com.marcmayol.tokimichi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt

/** La rueda de la cabecera de inicio. 48 dp para que se acierte con el dedo aunque el dibujo sea más pequeño. */
@Composable
internal fun SettingsButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Settings, contentDescription = T.settings, Modifier.size(26.dp), tint = palette.muted)
    }
}

/** Enlace a un texto legal o de ayuda que se abre fuera de la app. */
private class PolicyLink(val title: String, val url: String)

// Políticas de uso: aún no hay texto. Cuando lo haya, se añade aquí (título y dirección) y la sección
// sale sola; mientras la lista esté vacía no se pinta nada, para no enseñar entradas que no llevan a ningún sitio.
// Abrir la dirección necesitará algo en Platform (por ejemplo, fun openUrl(url: String)).
private val policyLinks: List<PolicyLink> = emptyList()

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(state: AppState, platform: Platform, padding: PaddingValues) {
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        BackButton { state.back() }
        Text(T.settings, style = MaterialTheme.typography.headlineSmall)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(T.themeTitle)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ThemeMode.SYSTEM to T.themeSystem,
                    ThemeMode.LIGHT to T.themeLight,
                    ThemeMode.DARK to T.themeDark,
                ).forEach { (mode, label) ->
                    Chip(label, platform.themeMode == mode) { platform.themeMode = mode }
                }
            }
            Text(T.themeHint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(T.languageTitle)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Cada idioma con su propio nombre, para que se encuentre aunque la app esté en el otro.
                listOf(
                    AppLanguage.SYSTEM to T.themeSystem,
                    AppLanguage.ES to "Español",
                    AppLanguage.EN to "English",
                ).forEach { (language, label) ->
                    Chip(label, platform.language == language) { platform.language = language }
                }
            }
            Text(T.languageHint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }

        DriveSection(platform)

        UpdatesSection(platform)

        if (policyLinks.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Pendiente: título de sección (T.policiesTitle) y un QuietButton por enlace.
            }
        }
    }
}

/** Por qué no se pudo hacer la última copia. */
enum class DriveCopyFailure { NO_ACCESS, WRITE }

/** La copia automática en Google Drive. [fileName] null: desactivada. */
data class DriveCopyStatus(
    val fileName: String? = null,
    val running: Boolean = false,
    val lastCopyAt: Instant? = null,
    val lastSizeBytes: Long? = null,
    val failed: DriveCopyFailure? = null,
)

/** «12,4 MB» o «850 KB», con la coma o el punto según el idioma. */
internal fun sizeText(bytes: Long): String {
    val kb = bytes / 1024.0
    val text = if (kb < 1024) "${kb.roundToInt()} KB" else {
        val mb = kb / 1024
        val tenths = (mb * 10).roundToInt()
        "${tenths / 10}${if (T.english) "." else ","}${tenths % 10} MB"
    }
    return text
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DriveSection(platform: Platform) {
    val copy = platform.driveCopy()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(T.driveTitle)
        val file = copy.fileName
        if (file == null) {
            Text(T.driveOffHint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            PillButton(T.driveEnable, Modifier.fillMaxWidth()) { platform.enableDriveCopy() }
            return@Column
        }
        Text(T.driveOn(file), style = MaterialTheme.typography.bodyLarge)
        val line = when {
            copy.running -> T.driveCopying
            copy.failed == DriveCopyFailure.NO_ACCESS -> T.driveNoAccess
            copy.failed == DriveCopyFailure.WRITE -> T.driveWriteFailed
            copy.lastCopyAt != null -> {
                val zone = TimeZone.currentSystemDefault()
                val local = copy.lastCopyAt.toLocalDateTime(zone)
                val time = "${local.hour}:${local.minute.toString().padStart(2, '0')}"
                T.driveLast("${T.relativeDate(local.date, currentDay())}, $time", sizeText(copy.lastSizeBytes ?: 0))
            }
            else -> T.driveNever
        }
        Text(line, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!copy.running) QuietButton(T.driveCopyNow) { platform.copyToDriveNow() }
            QuietButton(T.driveDisable) { platform.disableDriveCopy() }
        }
        Text(T.driveOffNote, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
    }
}

/** Lo mismo que la tarjeta de inicio, más el botón de buscar a mano y lo que responde. */
@Composable
private fun UpdatesSection(platform: Platform) {
    val update = platform.updateStatus()
    var askedForUpdate by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(T.updatesTitle)
        if (update == null) {
            Text(T.updatesManual, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            return@Column
        }
        if (update.inProgressOrAvailable()) UpdateCard(update) { platform.installUpdate() }
        // Durante una descarga no se comprueba: lo que dijera taparía el progreso.
        if (update is AppUpdate.Idle || update is AppUpdate.UpToDate || update is AppUpdate.Failed || update is AppUpdate.Available) {
            QuietButton(T.checkForUpdates(platform.appVersion)) {
                askedForUpdate = true
                platform.checkForUpdates()
            }
        }
        val answer = when (update) {
            AppUpdate.Checking -> T.checkingUpdates
            AppUpdate.UpToDate -> T.upToDate
            is AppUpdate.Failed -> update.message
            else -> null
        }
        if (askedForUpdate && answer != null) {
            Text(answer, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }
    }
}

/** Cuándo se enseña la tarjeta: hay versión nueva o una instalación en marcha. Igual que en inicio. */
private fun AppUpdate.inProgressOrAvailable() =
    this is AppUpdate.Available || this is AppUpdate.Downloading || this is AppUpdate.Verifying ||
        this is AppUpdate.NeedsPermission || this is AppUpdate.Installing
