package com.marcmayol.tokimichi

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.datetime.LocalDate

/** Un momento con foto para enseñar en Inicio: de qué experiencia es y qué foto se ve. */
data class HomeMemory(val experience: Experience, val moment: Moment, val photo: String)

object HomeMemories {
    /**
     * El recuerdo del día: uno de los momentos con foto, el mismo todo el día y otro al siguiente.
     * Mejor uno con algo escrito, que dice más que una foto sola.
     */
    fun pick(experiences: List<Experience>, momentsOf: (String) -> List<Moment>, today: LocalDate): HomeMemory? {
        val all = experiences.flatMap { experience ->
            // Lo de hoy ya se ve al entrar: el recuerdo es de antes.
            momentsOf(experience.id).filter { it.time.local.date < today }.mapNotNull { moment ->
                moment.attachments.firstOrNull { it.kind == AttachmentKind.PHOTO }
                    ?.let { HomeMemory(experience, moment, it.relativePath) }
            }
        }
        val pool = all.filter { !it.moment.body.isNullOrBlank() }.ifEmpty { all }
        if (pool.isEmpty()) return null
        return pool[(today.toEpochDays().toLong() * 7919L).mod(pool.size.toLong()).toInt()]
    }
}

/** La cabecera de Inicio: la grulla, el nombre y el eslogan; a la derecha, los ajustes. */
@Composable
internal fun HomeBrand(onSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppLogo(52.dp)
        Column(Modifier.weight(1f)) {
            Text("Tokimichi", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
            Text(T.slogan, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }
        SettingsButton(Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(palette.card), onClick = onSettings)
    }
}

/** El recuerdo del día: la foto grande y, encima, de dónde es, lo que escribiste y cuándo. */
@Composable
internal fun MemoryCard(memory: HomeMemory, platform: Platform, onClick: () -> Unit) {
    val experience = memory.experience
    val date = memory.moment.time.local.date
    val dayLabel = if (experience.kind.continuous) T.date(date) else "${T.day(experience.dayNumber(date))} · ${T.date(date)}"
    Box(
        Modifier.fillMaxWidth().heightIn(min = 240.dp).clip(RoundedCornerShape(28.dp)).background(palette.card)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        AsyncImage(
            platform.fileUri(memory.photo), contentDescription = null,
            Modifier.matchParentSize(), contentScale = ContentScale.Crop,
        )
        // Oscuro abajo, para que el texto se lea sobre cualquier foto.
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f)),
            ),
        )
        Text(
            T.memoryOf(experience.title),
            Modifier.padding(14.dp).clip(RoundedCornerShape(16.dp)).background(palette.soft)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium, color = palette.onSoft,
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 16.dp, top = 72.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            memory.moment.body?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it.trim(), style = MaterialTheme.typography.titleMedium, color = Color.White,
                    maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
            }
            Text(dayLabel, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
        }
    }
}
