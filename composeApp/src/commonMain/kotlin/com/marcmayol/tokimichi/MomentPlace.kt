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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.ImeAction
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

/** Elegir dónde pasó: donde estás, buscándolo por su nombre o dirección, o pegando un enlace de Maps. */
@Composable
internal fun PlacePicker(platform: Platform, onPicked: (MomentPlace) -> Unit, onDismiss: () -> Unit) {
    val colors = palette
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var hits by remember { mutableStateOf<List<PlaceHit>>(emptyList()) }
    val search: () -> Unit = search@{
        if (typed.isBlank() || busy) return@search
        busy = true
        error = null
        hits = emptyList()
        scope.launch {
            val parsed = PlaceLinks.parse(typed)
            if (parsed.point != null || parsed.link != null) {
                // Coordenadas o un enlace: no hay nada que elegir, se usa tal cual.
                val found = resolvePlace(platform, typed)
                busy = false
                if (found != null) onPicked(found) else error = T.placeNotFound
            } else {
                val found = parsed.query?.let { platform.searchPlaces(it) }.orEmpty()
                busy = false
                if (found.isEmpty()) error = T.placeNotFound else hits = found
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = { Text(T.addPlace, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PillButton(T.placeHere, Modifier.fillMaxWidth(), primary = false, icon = Icons.Rounded.MyLocation) {
                    busy = true
                    error = null
                    platform.currentPlace { point ->
                        busy = false
                        if (point != null) onPicked(MomentPlace(point)) else error = T.placeHereFailed
                    }
                }
                OutlinedTextField(
                    typed, { typed = it; error = null; hits = emptyList() }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(T.placeField) },
                    placeholder = { Text(T.placeFieldHint, color = colors.muted) },
                    trailingIcon = {
                        IconButton(onClick = search) { Icon(Icons.Rounded.Search, contentDescription = T.placeSearch, tint = colors.ink) }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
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
                hits.forEach { hit ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(colors.background)
                            .clickable(role = Role.Button) { onPicked(hit.place) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Rounded.Place, contentDescription = null, Modifier.size(22.dp), tint = colors.ink)
                        Column(Modifier.weight(1f)) {
                            Text(hit.place.shownName(), style = MaterialTheme.typography.titleSmall)
                            hit.detail?.takeIf { it != hit.place.name }?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                            }
                        }
                    }
                }
                if (platform.acceptsSharedText && hits.isEmpty()) {
                    Text(T.placeSharedHint, style = MaterialTheme.typography.bodyMedium, color = colors.muted)
                }
            }
        },
        confirmButton = { TextButton(onClick = search) { Text(T.placeSearch, style = MaterialTheme.typography.labelLarge) } },
        dismissButton = { TextButton(onDismiss) { Text(T.cancel, style = MaterialTheme.typography.labelLarge) } },
    )
}
