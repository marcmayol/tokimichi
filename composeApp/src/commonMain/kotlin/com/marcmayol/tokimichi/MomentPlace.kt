package com.marcmayol.tokimichi

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** El sitio para enseñar: su nombre de Maps o, si no lo trae, las coordenadas. */
internal fun MomentPlace.title(): String = name ?: point.label()

/** Lo que se lee en pantalla: el nombre o, sin él, «Ver en el mapa». Las coordenadas sueltas no dicen nada. */
internal fun MomentPlace.shownName(): String = name ?: T.openMap

/** En la pantalla del momento: el sitio puesto, con Quitar, o el botón para ponerlo. */
@Composable
internal fun MomentPlaceRow(place: MomentPlace?, platform: Platform, onAdd: () -> Unit, onRemove: () -> Unit) {
    val colors = palette
    if (place == null) {
        PillButton(T.addPlace, Modifier.fillMaxWidth(), primary = false, icon = Icons.Rounded.Place, onClick = onAdd)
        return
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.card)
            .padding(start = 16.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = T.openMap) { platform.openMap(place.point, place.title()) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Rounded.Place, contentDescription = null, Modifier.size(22.dp), tint = colors.ink)
            Column {
                Text(T.momentPlace, style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text(place.shownName(), style = MaterialTheme.typography.bodyLarge)
            }
        }
        QuietButton(T.remove, onClick = onRemove)
    }
}

/** Elegir dónde pasó: donde estás, buscándolo en Google Maps o pegando un enlace o unas coordenadas. */
@Composable
internal fun PlacePicker(platform: Platform, onPicked: (MomentPlace) -> Unit, onDismiss: () -> Unit) {
    val colors = palette
    val scope = rememberCoroutineScope()
    var pasted by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = { Text(T.addPlace, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(T.placeHere, Modifier.fillMaxWidth(), primary = false) {
                    busy = true
                    error = null
                    platform.currentPlace { point ->
                        busy = false
                        if (point != null) onPicked(MomentPlace(point)) else error = T.placeHereFailed
                    }
                }
                PillButton(T.placeSearch, Modifier.fillMaxWidth(), primary = false) { platform.searchMaps() }
                Text(T.placeSearchHint(platform.acceptsSharedText), style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                OutlinedTextField(
                    pasted, { pasted = it; error = null }, Modifier.fillMaxWidth(), maxLines = 3,
                    label = { Text(T.placePaste) },
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.muted, unfocusedBorderColor = colors.line, cursorColor = colors.ink,
                    ),
                )
                if (busy) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = colors.ink, strokeWidth = 2.dp)
                        Text(T.placeLooking, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.ink) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (pasted.isBlank() || busy) return@TextButton
                    busy = true
                    error = null
                    scope.launch {
                        val found = resolvePlace(platform, pasted)
                        busy = false
                        if (found != null) onPicked(found) else error = T.placeNotFound
                    }
                },
            ) { Text(T.placeUse, style = MaterialTheme.typography.labelLarge) }
        },
        dismissButton = { TextButton(onDismiss) { Text(T.cancel, style = MaterialTheme.typography.labelLarge) } },
    )
}
