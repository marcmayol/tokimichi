package com.marcmayol.tokimichi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate

/** Lo que se va a mandar: el texto se escribe con el nombre de quien lo manda, que se puede pedir antes. */
data class ShareRequest(val title: String, val files: List<Attachment>, val text: (sender: String) -> String)

object MomentShare {
    /**
     * Cuántos archivos van de una vez. WhatsApp dice admitir 100, pero al llegar desde otra app no
     * siempre los coge todos: 30 es lo que aceptaba antes y no falla.
     */
    const val PER_PART = 30

    fun moment(title: String, moment: Moment) = ShareRequest(title, visuals(listOf(moment))) { sender ->
        buildString {
            appendLine(T.momentIntro(sender, title))
            appendLine("${T.dateWithYear(moment.time.local.date)}, ${moment.time.clock()}")
            moment.body?.let { appendLine(); appendLine(it) }
            moment.place?.let { appendLine(); appendLine(placeLine(it)) }
        }.trim()
    }

    fun day(title: String, date: LocalDate, moments: List<Moment>) = ShareRequest(
        title, visuals(moments.sortedBy { it.time.instant }),
    ) { sender ->
        buildString {
            appendLine(T.dayIntro(sender, T.dateWithYear(date), title))
            moments.sortedBy { it.time.instant }.forEach { m ->
                appendLine()
                append(m.time.clock())
                m.body?.let { append(" · ").append(it) }
                appendLine()
                m.place?.let { appendLine(placeLine(it)) }
            }
        }.trim()
    }

    /** Fotos y vídeos, en orden. Las notas de voz no: en un mensaje con fotos se pierden. */
    private fun visuals(moments: List<Moment>) = moments.flatMap { m -> m.attachments.filter { it.kind != AttachmentKind.AUDIO } }

    private fun placeLine(place: MomentPlace) = (place.name?.let { "$it: " } ?: "") + place.point.mapsLink()
}

/**
 * Manda [request] con la app de mensajes. Si ya se sabe el nombre y cabe de una vez, se manda sin
 * preguntar nada; si no, pide el nombre o enseña las partes, cada una con su botón.
 */
@Composable
fun ShareDialog(request: ShareRequest, platform: Platform, onDone: () -> Unit) {
    val colors = palette
    val parts = remember(request) { request.files.chunked(MomentShare.PER_PART).ifEmpty { listOf(emptyList()) } }
    // El nombre puesto en Ajustes o, si no hay, el de la cuenta. Solo se pregunta si no hay ninguno.
    val known = remember { platform.senderName.ifBlank { platform.accountName.orEmpty() } }
    val askName = known.isBlank()
    var name by remember { mutableStateOf(known) }
    var sent by remember { mutableStateOf(setOf<Int>()) }
    val sendPart: (Int) -> Unit = { index ->
        if (askName) platform.senderName = name.trim()
        val text = if (index == 0) request.text(name.trim()) else T.partCaption(request.title, index + 1, parts.size)
        platform.shareFiles(text, parts[index])
        sent = sent + index
    }
    if (!askName && parts.size == 1) {
        LaunchedEffect(request) {
            sendPart(0)
            onDone()
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = colors.card,
        title = { Text(T.sendBy(platform.shareApp), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (askName) {
                    OutlinedTextField(
                        name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(T.yourName) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                        shape = RoundedCornerShape(18.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = colors.muted, unfocusedBorderColor = colors.line, cursorColor = colors.ink,
                        ),
                    )
                    Text(T.senderHint, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                }
                if (parts.size > 1) {
                    Text(T.shareParts(request.files.size, parts.size, MomentShare.PER_PART), style = MaterialTheme.typography.bodyMedium)
                    parts.forEachIndexed { index, part ->
                        PillButton(
                            T.sharePart(index + 1, part.size), Modifier.fillMaxWidth(),
                            primary = index !in sent && (index == 0 || index - 1 in sent),
                            icon = if (index in sent) Icons.Rounded.Check else null,
                        ) { sendPart(index) }
                    }
                }
            }
        },
        confirmButton = {
            if (parts.size == 1) {
                TextButton({
                    sendPart(0)
                    onDone()
                }) { Text(T.send, style = MaterialTheme.typography.labelLarge) }
            } else {
                TextButton(onDone) { Text(T.done, style = MaterialTheme.typography.labelLarge) }
            }
        },
        dismissButton = if (parts.size == 1) {
            { TextButton(onDone) { Text(T.cancel, style = MaterialTheme.typography.labelLarge) } }
        } else {
            null
        },
    )
}
