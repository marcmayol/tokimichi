package com.marcmayol.tokimichi

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.CompositionLocalProvider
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
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
    ) {
        BackButton { state.back() }
        ScreenTitle(T.settings, Modifier.padding(top = 18.dp))

        SettingsGroup(T.appearanceTitle, Icons.Rounded.Palette, footer = T.appearanceHint) {
            SettingBlock(T.themeTitle) {
                ChoiceRow(
                    listOf(ThemeMode.SYSTEM to T.themeSystem, ThemeMode.LIGHT to T.themeLight, ThemeMode.DARK to T.themeDark),
                    platform.themeMode,
                ) { platform.themeMode = it }
            }
            GroupDivider()
            SettingBlock(T.languageTitle) {
                // Cada idioma con su propio nombre, para que se encuentre aunque la app esté en el otro.
                ChoiceRow(
                    listOf(AppLanguage.SYSTEM to T.themeSystem, AppLanguage.ES to "Español", AppLanguage.EN to "English"),
                    platform.language,
                ) { platform.language = it }
            }
        }

        SettingsGroup(T.mediaTitle, Icons.Rounded.PhotoCamera) {
            SwitchBlock(
                T.placeTitle, T.capturePlace, T.capturePlaceHint(platform.galleryKeepsPlace), platform.capturePlace,
            ) { platform.setCapturePlace(it) }
            GroupDivider()
            SwitchBlock(T.galleryTitle, T.saveToGallery, T.saveToGalleryHint, platform.saveToGallery) {
                platform.saveToGallery = it
            }
        }

        SettingsGroup(T.senderTitle, Icons.AutoMirrored.Rounded.Send) {
            SettingBlock(T.yourName, hint = T.senderHint(platform.hasDriveCopy)) {
                var name by remember { mutableStateOf(platform.senderName) }
                OutlinedTextField(
                    name, { name = it; platform.senderName = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    // Vacío, se firma con el nombre de la cuenta con la que has entrado.
                    placeholder = platform.accountName?.let { account -> { Text(account, style = MaterialTheme.typography.bodyLarge, color = palette.muted) } },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.background, unfocusedContainerColor = palette.background,
                        focusedBorderColor = palette.muted, unfocusedBorderColor = palette.line, cursorColor = palette.ink,
                    ),
                )
            }
        }

        SettingsGroup(T.backupsTitle, Icons.Rounded.CloudUpload) {
            if (platform.hasDriveCopy) {
                DriveSection(platform)
                GroupDivider()
            }
            ActionRow(T.backup, T.backupHint) {
                platform.exportBackup { ok ->
                    scope.launch { snackbar.showSnackbar(if (ok) T.backupDone else T.backupFailed) }
                }
            }
        }

        SettingsGroup(T.aboutTitle, null) {
            UpdatesSection(platform)
            GroupDivider()
            ActionRow(T.sendLog, T.sendLogHint) { platform.sendLog() }
        }

        if (policyLinks.isNotEmpty()) {
            // Pendiente: un grupo (T.policiesTitle) con un ActionRow por enlace.
        }
    }
}

/**
 * Un grupo de Ajustes: un bloque blanco con su icono y su título dentro, y los ajustes debajo, separados
 * por una línea. [icon] null pone la grulla: es el grupo de la propia app. [footer] va debajo, fuera.
 */
@Composable
private fun SettingsGroup(title: String, icon: ImageVector?, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = 16.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(palette.card)) {
        Row(
            Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) IconBadge(icon) else AppLogo(40.dp)
            SectionTitle(title, Modifier.weight(1f))
        }
        CompositionLocalProvider(LocalOnCard provides true) { content() }
    }
    if (footer != null) {
        Text(
            footer, Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp),
            style = MaterialTheme.typography.bodyMedium, color = palette.muted,
        )
    }
}

@Composable
private fun GroupDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = palette.line)
}

/** Un ajuste dentro de su grupo: el nombre en negrita, el control y, si hace falta, una explicación. */
@Composable
private fun SettingBlock(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
    }
}

/** Elegir una opción entre pocas. Los chips saltan de línea si con la letra grande no caben. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceRow(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            Chip(label, value == selected, container = palette.background) { onSelect(value) }
        }
    }
}

/** Un interruptor: el nombre y el interruptor en una línea; debajo, qué hace y lo que conviene saber. */
@Composable
private fun SwitchBlock(title: String, description: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(role = Role.Switch) { onChange(!checked) }.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Switch(
                checked = checked, onCheckedChange = onChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = palette.onPrimary, checkedTrackColor = palette.primary,
                    uncheckedThumbColor = palette.muted, uncheckedTrackColor = palette.background, uncheckedBorderColor = palette.line,
                ),
            )
        }
        Text(description, style = MaterialTheme.typography.bodyMedium)
        Text(hint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
    }
}

/** Una acción dentro de un grupo: se lee como fila que se pulsa, con su flecha, no como texto suelto. */
@Composable
private fun ActionRow(title: String, hint: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(role = Role.Button, onClick = onClick)
            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, Modifier.size(24.dp), tint = palette.muted)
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
    val account = copy.account
    if (account == null) {
        // La explicación va antes del botón: primero qué hace, luego el permiso que pide.
        SettingBlock(T.driveTitle) {
            Text(T.driveOffHint, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            if (copy.running) {
                Text(T.driveConnecting, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
            } else {
                if (copy.failed == DriveCopyFailure.SIGN_IN) {
                    Text(T.driveSignInFailed, style = MaterialTheme.typography.bodyMedium)
                }
                PillButton(T.driveSignIn, Modifier.fillMaxWidth()) { platform.enableDriveCopy() }
            }
        }
        return
    }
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
    SettingBlock(T.driveTitle, hint = T.driveOffNote) {
        Text(T.driveOn(account), style = MaterialTheme.typography.bodyLarge)
        Text(line, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        if (copy.failed == DriveCopyFailure.SIGN_IN && !copy.running) {
            PillButton(T.driveSignIn, Modifier.fillMaxWidth()) { platform.enableDriveCopy() }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!copy.running) Chip(T.driveCopyNow, false, container = palette.background) { platform.copyToDriveNow() }
            Chip(T.driveDisable, false, container = palette.background) { platform.disableDriveCopy() }
        }
    }
}

/** Lo mismo que la tarjeta de inicio, más el botón de buscar a mano y lo que responde. */
@Composable
private fun UpdatesSection(platform: Platform) {
    val update = platform.updateStatus()
    var askedForUpdate by rememberSaveable { mutableStateOf(false) }
    if (update == null) {
        SettingBlock(T.updatesTitle, hint = T.updatesManual) {}
        return
    }
    val answer = when (update) {
        AppUpdate.Checking -> T.checkingUpdates
        AppUpdate.UpToDate -> T.upToDate
        is AppUpdate.Failed -> update.message
        else -> null
    }?.takeIf { askedForUpdate }
    if (update.inProgressOrAvailable()) {
        UpdateCard(update, Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp), container = palette.background) {
            platform.installUpdate()
        }
    }
    // Durante una descarga no se comprueba: lo que dijera taparía el progreso.
    if (update is AppUpdate.Idle || update is AppUpdate.UpToDate || update is AppUpdate.Failed || update is AppUpdate.Available) {
        ActionRow(T.checkForUpdates(platform.appVersion), answer) {
            askedForUpdate = true
            platform.checkForUpdates()
        }
    } else if (answer != null) {
        SettingBlock(T.updatesTitle, hint = answer) {}
    }
}
