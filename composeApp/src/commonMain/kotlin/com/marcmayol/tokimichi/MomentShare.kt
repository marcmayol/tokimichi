package com.marcmayol.tokimichi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
    /** Cuántos archivos van de una vez: el máximo que coge WhatsApp. */
    const val PER_PART = 100

    /**
     * Los envíos, en orden. Con una foto, el texto va de pie. Con varias, WhatsApp o lo repite en
     * todas o no lo pone en ninguna: primero va el mensaje solo y luego las fotos, sin texto.
     */
    fun steps(request: ShareRequest, sender: String): List<Pair<String, List<Attachment>>> =
        if (request.files.size <= 1) {
            listOf(request.text(sender) to request.files)
        } else {
            listOf(request.text(sender) to emptyList<Attachment>()) + request.files.chunked(PER_PART).map { "" to it }
        }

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
 * Manda [request] de un toque: el mensaje y, al volver, las fotos, una tras otra. Solo se para
 * a preguntar el nombre si no se sabe ni por Ajustes ni por la cuenta.
 */
@Composable
fun ShareDialog(request: ShareRequest, platform: Platform, onDone: () -> Unit) {
    val colors = palette
    // El nombre puesto en Ajustes o, si no hay, el de la cuenta. Solo se pregunta si no hay ninguno.
    val known = remember { platform.senderName.ifBlank { platform.accountName.orEmpty() } }
    var name by remember { mutableStateOf(known) }
    val start: () -> Unit = {
        if (known.isBlank()) platform.senderName = name.trim()
        val steps = MomentShare.steps(request, name.trim())
        fun send(index: Int) {
            if (index >= steps.size) return
            val (text, files) = steps[index]
            platform.shareFiles(text, files) { send(index + 1) }
        }
        send(0)
        onDone()
    }
    if (known.isNotBlank()) {
        LaunchedEffect(request) { start() }
        return
    }
    AlertDialog(
        onDismissRequest = onDone,
        containerColor = colors.card,
        title = { Text(T.sendBy(platform.shareApp), style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
        },
        confirmButton = { TextButton(start) { Text(T.send, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(onDone) { Text(T.cancel, style = MaterialTheme.typography.labelLarge) } },
    )
}
