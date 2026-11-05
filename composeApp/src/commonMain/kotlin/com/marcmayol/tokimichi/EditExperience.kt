package com.marcmayol.tokimichi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * Cambia el nombre, el origen, el objetivo y los días de una experiencia. Los días van de uno en uno:
 * se ajusta lo vivido, no se planifica un calendario. Ninguno puede dejar fuera un momento guardado.
 */
@Composable
fun EditExperienceScreen(repo: Repository, state: AppState, platform: Platform, padding: PaddingValues, experienceId: String) {
    val experience = remember(experienceId) { repo.experience(experienceId) } ?: return
    val span = remember(experienceId) { repo.momentDays(experience) }
    val today = remember { currentDay() }
    var title by rememberSaveable { mutableStateOf(experience.title) }
    var origin by rememberSaveable { mutableStateOf(experience.origin.orEmpty()) }
    var goal by rememberSaveable { mutableStateOf(experience.objective.orEmpty()) }
    // Como texto para que sobreviva a que el sistema mate la app.
    var startText by rememberSaveable { mutableStateOf(experience.startDate().toString()) }
    var endText by rememberSaveable { mutableStateOf(experience.endDate()?.toString()) }
    val start = LocalDate.parse(startText)
    val end = endText?.let(LocalDate::parse)

    // El principio no pasa del primer momento, ni del final, ni de hoy; el final no baja del último momento.
    val latestStart = listOfNotNull(span?.first, end, today).min()
    val earliestEnd = listOfNotNull(span?.second, start).max()

    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp, 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        QuietButton(T.back) { state.back() }
        Text(T.editExperience, style = MaterialTheme.typography.headlineSmall)
        Field(T.titleLabel(experience.kind), title, T.titleHint(experience.kind)) { title = it }
        if (experience.kind.hasOrigin) Field(T.whereFrom, origin, T.optional) { origin = it }
        Field(T.goal, goal, T.optional, minLines = 2) { goal = it }
        DateStepper(T.startsOn, start, today, canGoBack = true, canGoForward = start < latestStart) {
            startText = it.toString()
        }
        if (end != null) {
            DateStepper(T.endsOn, end, today, canGoBack = end > earliestEnd, canGoForward = end < today) {
                endText = it.toString()
            }
        }
        if (!experience.kind.continuous && end != null) {
            Text(T.days(end.toEpochDays() - start.toEpochDays() + 1), style = MaterialTheme.typography.bodyLarge)
        }
        if (span != null) {
            Text(T.daysWithMoments, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }
        PillButton(T.save, Modifier.fillMaxWidth()) {
            if (title.isNotBlank()) {
                repo.updateExperience(experienceId, title, origin, goal, start, end)
                platform.rescheduleCheckIns()
                state.back()
            }
        }
    }
}

@Composable
private fun DateStepper(
    label: String, date: LocalDate, today: LocalDate,
    canGoBack: Boolean, canGoForward: Boolean, onChange: (LocalDate) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Chip("−", false, Modifier.width(56.dp).semantics { contentDescription = T.previousDay }, enabled = canGoBack) {
                onChange(date.minus(DatePeriod(days = 1)))
            }
            Text(
                if (date.year == today.year) T.date(date) else T.dateWithYear(date),
                Modifier.weight(1f).padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
            )
            Chip("+", false, Modifier.width(56.dp).semantics { contentDescription = T.nextDay }, enabled = canGoForward) {
                onChange(date.plus(DatePeriod(days = 1)))
            }
        }
    }
}
