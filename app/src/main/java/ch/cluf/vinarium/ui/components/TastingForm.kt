package ch.cluf.vinarium.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.R
import ch.cluf.vinarium.data.model.TastingInput
import ch.cluf.vinarium.ui.format.Formatters
import java.time.Instant
import java.time.ZoneId

data class TastingFormState(
    val dateText: String,
    val timeText: String,
    val rateEnabled: Boolean,
    val rating: Double,
    val notes: String,
    val occasion: String,
    val companions: String,
    val wouldRebuy: Boolean?,
)

fun TastingFormState.toInput(zone: ZoneId = ZoneId.systemDefault()): TastingInput? {
    val timestamp = Formatters.combineDateTimeToTimestamp(dateText, timeText, zone) ?: return null
    return TastingInput(
        tastedAt = timestamp,
        rating = if (rateEnabled) Formatters.snapRating(rating) else null,
        notes = notes.trim().ifEmpty { null },
        occasion = occasion.trim().ifEmpty { null },
        companions = companions.trim().ifEmpty { null },
        wouldRebuy = wouldRebuy,
    )
}

fun defaultTastingForm(
    tastedAt: String? = null,
    rating: Double? = null,
    notes: String? = null,
    occasion: String? = null,
    companions: String? = null,
    wouldRebuy: Boolean? = null,
    zone: ZoneId = ZoneId.systemDefault(),
    now: Instant = Instant.now(),
): TastingFormState {
    val (date, time) = Formatters.splitTimestampToLocalFields(tastedAt, zone, now)
    return TastingFormState(
        dateText = date,
        timeText = time,
        rateEnabled = rating != null,
        rating = rating ?: 8.0,
        notes = notes.orEmpty(),
        occasion = occasion.orEmpty(),
        companions = companions.orEmpty(),
        wouldRebuy = wouldRebuy,
    )
}

@Composable
fun RatingSelector(
    rateEnabled: Boolean,
    onRateEnabledChange: (Boolean) -> Unit,
    rating: Double,
    onRatingChange: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.tasting_rate_toggle),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = rateEnabled, onCheckedChange = onRateEnabledChange)
        }
        if (rateEnabled) {
            Text(
                text = stringResource(R.string.rating_value_format, Formatters.formatRating(Formatters.snapRating(rating))),
                style = MaterialTheme.typography.titleMedium,
            )
            Slider(
                value = Formatters.snapRating(rating).toFloat(),
                onValueChange = { onRatingChange(Formatters.snapRating(it.toDouble())) },
                valueRange = 0.5f..10f,
                steps = 18,
            )
        } else {
            Text(
                text = stringResource(R.string.label_unspecified),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun TastingFormContent(
    state: TastingFormState,
    onChange: (TastingFormState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dateHint = stringResource(R.string.field_date_format_hint)
    val timeHint = stringResource(R.string.field_time_format_hint)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FormField(
                value = state.dateText,
                onValueChange = { onChange(state.copy(dateText = it)) },
                label = stringResource(R.string.label_tasting_date),
                placeholder = dateHint,
                modifier = Modifier.weight(1.4f),
            )
            FormField(
                value = state.timeText,
                onValueChange = { onChange(state.copy(timeText = it)) },
                label = stringResource(R.string.label_tasting_time),
                placeholder = timeHint,
                modifier = Modifier.weight(1f),
            )
        }
        RatingSelector(
            rateEnabled = state.rateEnabled,
            onRateEnabledChange = { onChange(state.copy(rateEnabled = it)) },
            rating = state.rating,
            onRatingChange = { onChange(state.copy(rating = it)) },
        )
        FormField(
            value = state.notes,
            onValueChange = { onChange(state.copy(notes = it)) },
            label = stringResource(R.string.label_notes_tasting),
            singleLine = false,
            minLines = 3,
        )
        FormField(
            value = state.occasion,
            onValueChange = { onChange(state.copy(occasion = it)) },
            label = stringResource(R.string.label_occasion),
        )
        FormField(
            value = state.companions,
            onValueChange = { onChange(state.copy(companions = it)) },
            label = stringResource(R.string.label_companions),
        )
        Text(
            text = stringResource(R.string.label_would_rebuy),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.wouldRebuy == null,
                onClick = { onChange(state.copy(wouldRebuy = null)) },
                label = { Text(stringResource(R.string.label_unspecified)) },
            )
            FilterChip(
                selected = state.wouldRebuy == true,
                onClick = { onChange(state.copy(wouldRebuy = true)) },
                label = { Text(stringResource(R.string.label_yes)) },
            )
            FilterChip(
                selected = state.wouldRebuy == false,
                onClick = { onChange(state.copy(wouldRebuy = false)) },
                label = { Text(stringResource(R.string.label_no)) },
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}
