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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SnackbarHostState
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.remember
import androidx.compose.ui.text.input.KeyboardCapitalization
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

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
internal fun SettingsScreen(state: AppState, platform: Platform, snackbar: SnackbarHostState, padding: PaddingValues) {
    val scope = rememberCoroutineScope()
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

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(T.placeTitle)
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Switch) { platform.setCapturePlace(!platform.capturePlace) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(T.capturePlace, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = platform.capturePlace,
                    onCheckedChange = { platform.setCapturePlace(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onPrimary, checkedTrackColor = palette.primary,
                        uncheckedThumbColor = palette.muted, uncheckedTrackColor = palette.card, uncheckedBorderColor = palette.line,
                    ),
                )
            }
            Text(T.capturePlaceHint(platform.galleryKeepsPlace), style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(T.galleryTitle)
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Switch) { platform.saveToGallery = !platform.saveToGallery },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(T.saveToGallery, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = platform.saveToGallery,
                    onCheckedChange = { platform.saveToGallery = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = palette.onPrimary, checkedTrackColor = palette.primary,
                        uncheckedThumbColor = palette.muted, uncheckedTrackColor = palette.card, uncheckedBorderColor = palette.line,
                    ),
                )
            }
            Text(T.saveToGalleryHint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(T.senderTitle)
            var name by remember { mutableStateOf(platform.senderName) }
            OutlinedTextField(
                name, { name = it; platform.senderName = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(T.yourName) },
                // Vacío, se firma con el nombre de la cuenta con la que has entrado.
                placeholder = platform.accountName?.let { account -> { Text(account) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = palette.card, unfocusedContainerColor = palette.card,
                    focusedBorderColor = palette.muted, unfocusedBorderColor = palette.line, cursorColor = palette.ink,
                ),
            )
            Text(T.senderHint(platform.hasDriveCopy), style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }

        if (platform.hasDriveCopy) DriveSection(platform)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(T.backupTitle)
            Text(T.backupHint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            QuietButton(T.backup) {
                platform.exportBackup { ok ->
                    scope.launch { snackbar.showSnackbar(if (ok) T.backupDone else T.backupFailed) }
                }
            }
        }

        UpdatesSection(platform)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionTitle(T.helpTitle)
            Text(T.sendLogHint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            QuietButton(T.sendLog) { platform.sendLog() }
        }

        if (policyLinks.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Pendiente: título de sección (T.policiesTitle) y un QuietButton por enlace.
            }
        }
    }
}

/** Por qué no se pudo hacer la última copia. */
enum class DriveCopyFailure { SIGN_IN, NETWORK }

/** La copia automática en Google Drive. [account] null: sin sesión iniciada. */
data class DriveCopyStatus(
    val account: String? = null,
    /** El nombre de la cuenta de Google, para firmar lo que se manda. Null si no se ha podido saber. */
    val name: String? = null,
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val lastCopyAt: Instant? = null,
    val files: Int = 0,
    val failed: DriveCopyFailure? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DriveSection(platform: Platform) {
    val copy = platform.driveCopy()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionTitle(T.driveTitle)
        val account = copy.account
        if (account == null) {
            Text(T.driveOffHint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            if (copy.running) {
                Text(T.driveConnecting, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            } else {
                if (copy.failed == DriveCopyFailure.SIGN_IN) {
                    Text(T.driveSignInFailed, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
                }
                PillButton(T.driveSignIn, Modifier.fillMaxWidth()) { platform.enableDriveCopy() }
            }
            return@Column
        }
        Text(T.driveOn(account), style = MaterialTheme.typography.bodyLarge)
        val line = when {
            copy.running && copy.total > 0 -> T.driveCopyingProgress(copy.done, copy.total)
            copy.running -> T.driveCopying
            copy.failed == DriveCopyFailure.SIGN_IN -> T.driveNeedsSignIn
            copy.failed == DriveCopyFailure.NETWORK -> T.driveWriteFailed
            copy.lastCopyAt != null -> {
                val zone = TimeZone.currentSystemDefault()
                val local = copy.lastCopyAt.toLocalDateTime(zone)
                val time = "${local.hour}:${local.minute.toString().padStart(2, '0')}"
                T.driveLast("${T.relativeDate(local.date, currentDay())}, $time", T.files(copy.files))
            }
            else -> T.driveNever
        }
        Text(line, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        if (copy.failed == DriveCopyFailure.SIGN_IN && !copy.running) {
            PillButton(T.driveSignIn, Modifier.fillMaxWidth()) { platform.enableDriveCopy() }
        }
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
