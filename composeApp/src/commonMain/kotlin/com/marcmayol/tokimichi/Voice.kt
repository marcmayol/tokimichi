package com.marcmayol.tokimichi

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Cómo va la reproducción de una nota de voz. */
data class Playback(val relativePath: String, val isPlaying: Boolean, val positionMs: Long, val durationMs: Long)

private fun clock(ms: Long): String {
    val total = ms / 1000
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

private const val TICK_MS = 80L

/** La onda de lo que se está grabando: lo más reciente, a la derecha. */
@Composable
private fun Waveform(levels: List<Float>, modifier: Modifier = Modifier) {
    val color = palette.ink
    Canvas(modifier) {
        val bar = 4.dp.toPx()
        val gap = 3.dp.toPx()
        val fit = (size.width / (bar + gap)).toInt()
        levels.takeLast(fit).reversed().forEachIndexed { i, level ->
            val h = max(bar, level * size.height)
            drawRoundRect(
                color,
                topLeft = Offset(size.width - (i + 1) * (bar + gap) + gap, (size.height - h) / 2),
                size = Size(bar, h),
                cornerRadius = CornerRadius(bar / 2),
            )
        }
    }
}

/** La pantalla de grabar. Ya está grabando al abrirse: lo pide quien la abre. */
@Composable
fun RecorderOverlay(state: AppState, platform: Platform, padding: PaddingValues, onFinished: (NewAttachment?) -> Unit) {
    val colors = palette
    var paused by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    val levels = remember { mutableStateListOf<Float>() }

    val finish = { onFinished(platform.stopVoice()) }
    // Volver atrás no debe tirar la grabación a la basura: se guarda.
    DisposableEffect(Unit) {
        state.backInterceptor = {
            finish()
            true
        }
        onDispose { state.backInterceptor = null }
    }
    LaunchedEffect(paused) {
        while (isActive && !paused) {
            delay(TICK_MS)
            elapsed += TICK_MS
            // La raíz hace visibles las voces bajas: la amplitud lineal apenas se movería.
            levels.add(min(1f, sqrt(platform.voiceLevel())))
            if (levels.size > 300) levels.removeRange(0, 100)
        }
    }

    val time: @Composable () -> Unit = {
        Text(
            if (paused) T.recordingPaused else T.recording,
            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            clock(elapsed),
            style = MaterialTheme.typography.headlineLarge.copy(fontSize = 56.sp, lineHeight = 64.sp, fontWeight = FontWeight.Bold),
        )
    }
    val controls: @Composable () -> Unit = {
        // El círculo y su texto son un solo botón: la palabra también responde al tocarla.
        Column(
            Modifier.clip(RoundedCornerShape(28.dp))
                .clickable(role = Role.Button) {
                    if (paused) platform.resumeVoice() else platform.pauseVoice()
                    paused = !paused
                }
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.size(92.dp).clip(CircleShape).background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (paused) Icons.Rounded.Mic else Icons.Rounded.Pause,
                    contentDescription = null, Modifier.size(44.dp), tint = colors.onPrimary,
                )
            }
            Text(if (paused) T.resume else T.pause, style = MaterialTheme.typography.labelLarge)
        }
        Spacer(Modifier.height(16.dp))
        PillButton(T.finishRecording, Modifier.fillMaxWidth(), primary = false) { finish() }
        Spacer(Modifier.height(4.dp))
        QuietButton(T.discard) {
            platform.discardVoice()
            onFinished(null)
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(colors.background).pointerInput(Unit) { detectTapGestures { } }
            .padding(padding).padding(24.dp, 16.dp),
    ) {
        if (maxHeight < 560.dp) {
            // En horizontal no cabe una columna: tiempo y onda a un lado, controles al otro.
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    time()
                    Waveform(levels, Modifier.fillMaxWidth().weight(1f).padding(vertical = 8.dp))
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) { controls() }
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                time()
                Spacer(Modifier.weight(1f))
                Waveform(levels, Modifier.fillMaxWidth().height(140.dp))
                Spacer(Modifier.weight(1f))
                controls()
            }
        }
    }
}

/** Una nota de voz: se reproduce, se pausa y enseña por dónde va. */
@Composable
fun VoicePlayerRow(relativePath: String, durationMs: Long?, platform: Platform, modifier: Modifier = Modifier) {
    val colors = palette
    var playback by remember { mutableStateOf<Playback?>(null) }
    LaunchedEffect(relativePath) {
        while (isActive) {
            playback = platform.playbackState()?.takeIf { it.relativePath == relativePath }
            delay(150)
        }
    }
    val current = playback
    val playing = current?.isPlaying == true
    val total = current?.durationMs ?: durationMs
    Column(
        modifier.fillMaxWidth().heightIn(min = 58.dp).clip(RoundedCornerShape(29.dp)).background(colors.card)
            .clickable(role = Role.Button) {
                if (playing) platform.pausePlayback() else platform.playVoice(relativePath)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(colors.primary), contentAlignment = Alignment.Center) {
                Icon(
                    if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null, Modifier.size(24.dp), tint = colors.onPrimary,
                )
            }
            Spacer(Modifier.width(12.dp))
            Text(if (playing) T.pause else T.voiceNote, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(
                listOfNotNull(current?.let { clock(it.positionMs) }, total?.let(::clock)).joinToString(" / "),
                style = MaterialTheme.typography.bodyMedium, color = colors.muted,
            )
        }
        if (current != null && current.durationMs > 0) {
            val fraction = (current.positionMs.toFloat() / current.durationMs).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(colors.line)) {
                Box(Modifier.fillMaxWidth(fraction).height(4.dp).clip(CircleShape).background(colors.ink))
            }
        }
    }
}
