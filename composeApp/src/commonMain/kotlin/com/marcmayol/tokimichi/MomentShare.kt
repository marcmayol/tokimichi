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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import kotlinx.coroutines.launch
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate

/** Lo que se va a mandar: el texto se escribe con el nombre de quien lo manda, que se puede pedir antes. */
data class ShareRequest(
    val title: String,
    val files: List<Attachment>,
    val card: (sender: String) -> ShareCard,
    val text: (sender: String) -> String,
)

/** Un envío: el texto (vacío, sin texto), los archivos y si delante va la tarjeta. */
data class ShareStep(val text: String, val files: List<Attachment>, val withCard: Boolean = false)

object MomentShare {
    /** Cuántos archivos van de una vez: el máximo que coge WhatsApp. */
    const val PER_PART = 100

    /**
     * Los envíos, en orden; casi siempre uno solo. Sin fotos o con una, el texto va de pie. Con
     * varias, WhatsApp o lo repite en todas o no lo pone: el mensaje va en una tarjeta, la primera
     * imagen. Solo si pasan de [PER_PART] hace falta otro envío, que se abre solo al volver.
     */
    fun steps(request: ShareRequest, sender: String): List<ShareStep> =
        if (request.files.size <= 1) {
            listOf(ShareStep(request.text(sender), request.files))
        } else {
            val first = request.files.take(PER_PART - 1)
            listOf(ShareStep("", first, withCard = true)) + request.files.drop(first.size).chunked(PER_PART).map { ShareStep("", it) }
        }

    fun moment(title: String, moment: Moment) = ShareRequest(
        title, visuals(listOf(moment)),
        card = { sender ->
            ShareCard(
                cover = visuals(listOf(moment)).firstOrNull(),
                lead = T.cardMomentLead(sender), title = title,
                date = "${T.dateWithYear(moment.time.local.date)}, ${moment.time.clock()}",
                lines = listOfNotNull(moment.body?.let { CardLine(it) }, moment.place?.title()?.let { CardLine(it, muted = true) }),
            )
        },
    ) { sender ->
        buildString {
            appendLine(T.momentIntro(sender, title))
            appendLine("${T.dateWithYear(moment.time.local.date)}, ${moment.time.clock()}")
            moment.body?.let { appendLine(); appendLine(it) }
            moment.place?.let { appendLine(); appendLine(placeLine(it)) }
        }.trim()
    }

    fun day(title: String, date: LocalDate, moments: List<Moment>) = ShareRequest(
        title, visuals(moments.sortedBy { it.time.instant }),
        card = { sender ->
            ShareCard(
                cover = visuals(moments.sortedBy { it.time.instant }).firstOrNull(),
                lead = T.cardDayLead(sender), title = title, date = T.dateWithYear(date),
                lines = moments.sortedBy { it.time.instant }.flatMap { m ->
                    listOfNotNull(
                        CardLine(m.time.clock() + (m.body?.let { " · $it" } ?: "")),
                        m.place?.title()?.let { CardLine(it, muted = true) },
                    )
                },
            )
        },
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

    /** La experiencia entera, día a día: lo mismo que «Enviar el día», pero de todos. */
    fun whole(experience: Experience, moments: List<Moment>): ShareRequest {
        val sorted = moments.sortedBy { it.time.instant }
        val byDay = sorted.groupBy { it.time.local.date }
        val range = CarouselPlanner.dateRange(byDay.keys.toList())
        fun dayTitle(date: LocalDate) =
            if (experience.kind.continuous || byDay.size == 1) T.dateWithYear(date)
            else "${T.day(experience.dayNumber(date))} · ${T.dateWithYear(date)}"
        return ShareRequest(
            experience.title, visuals(sorted),
            card = { sender ->
                ShareCard(
                    cover = visuals(sorted).firstOrNull(),
                    lead = T.cardWholeLead(sender), title = experience.title, date = range,
                    lines = byDay.flatMap { (date, list) ->
                        listOf(CardLine(dayTitle(date), muted = true)) + list.map { m ->
                            CardLine(m.time.clock() + (m.body?.let { " · $it" } ?: ""))
                        }
                    },
                )
            },
        ) { sender ->
            buildString {
                appendLine(T.wholeIntro(sender, experience.title))
                appendLine(range)
                byDay.forEach { (date, list) ->
                    appendLine()
                    appendLine("*${dayTitle(date)}*")
                    list.forEach { m ->
                        append(m.time.clock())
                        m.body?.let { append(" · ").append(it) }
                        appendLine()
                        m.place?.let { appendLine(placeLine(it)) }
                    }
                }
            }.trim()
        }
    }

    /** Fotos y vídeos, en orden. Las notas de voz no: en un mensaje con fotos se pierden. */
    private fun visuals(moments: List<Moment>) = moments.flatMap { m -> m.attachments.filter { it.kind != AttachmentKind.AUDIO } }

    private fun placeLine(place: MomentPlace) = (place.name?.let { "$it: " } ?: "") + place.point.mapsLink()
}

/** Lo que necesita cada plataforma para que la foto se pueda pintar en la tarjeta. */
expect fun ImageRequest.Builder.forCardCanvas(): ImageRequest.Builder

/** La foto de portada, ya cargada y a la medida de la tarjeta; null si no se puede. */
private suspend fun coverPainter(context: PlatformContext, uri: Any): Painter? = runCatching {
    val request = ImageRequest.Builder(context).data(uri).size(ShareCardArt.WIDTH).forCardCanvas().build()
    (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.asPainter(context)
}.getOrNull()

/**
 * Manda [request] de un toque: un solo menú de compartir con la tarjeta y las fotos. Solo se para
 * a preguntar el nombre si no se sabe ni por Ajustes ni por la cuenta.
 */
@Composable
fun ShareDialog(request: ShareRequest, platform: Platform, onDone: () -> Unit) {
    val colors = palette
    // El nombre puesto en Ajustes o, si no hay, el de la cuenta. Solo se pregunta si no hay ninguno.
    val known = remember { platform.senderName.ifBlank { platform.accountName.orEmpty() } }
    var name by remember { mutableStateOf(known) }
    val measurer = rememberTextMeasurer()
    val family = MaterialTheme.typography.bodyLarge.fontFamily
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    val start: () -> Unit = {
        val sender = name.trim()
        if (known.isBlank()) platform.senderName = sender
        val steps = MomentShare.steps(request, sender)
        scope.launch {
            val card = request.card(sender)
            // La portada se carga antes de dibujar; si falla, la tarjeta sale con la grulla.
            val cover = card.cover?.let { coverPainter(context, platform.fileUri(it.relativePath)) }
            fun send(index: Int) {
                if (index >= steps.size) return
                val step = steps[index]
                // Si la foto no se deja pintar, la tarjeta sale igual, con la grulla de portada.
                val art = if (!step.withCard) null else runCatching { ShareCardArt.draw(card, measurer, family, colors, cover) }
                    .recoverCatching { ShareCardArt.draw(card, measurer, family, colors, null) }.getOrNull()
                platform.shareFiles(step.text, step.files, art) { send(index + 1) }
            }
            send(0)
            onDone()
        }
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
                Text(T.senderHint(platform.hasDriveCopy), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
            }
        },
        confirmButton = { TextButton(start) { Text(T.send, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(onDone) { Text(T.cancel, style = MaterialTheme.typography.labelLarge) } },
    )
}
