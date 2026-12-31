package ch.cluf.vinarium.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.DrinkStatus
import ch.cluf.vinarium.core.DrinkWindow
import ch.cluf.vinarium.data.model.BottleDetail
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.ui.format.bottleLocationLabel
import ch.cluf.vinarium.ui.format.bottleStatusLabel
import ch.cluf.vinarium.ui.format.drinkStatusLabel
import java.time.LocalDate

@Composable
fun BottleCard(
    detail: BottleDetail,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    currentYear: Int = LocalDate.now().year,
) {
    Card(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WineColorDot(color = detail.color, size = 14)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = detail.wineName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.wine_producer_year,
                        detail.producerName,
                        detail.year,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(2.dp))
                val locationText = when {
                    detail.location != null -> bottleLocationLabel(detail.location!!)
                    detail.isParked -> stringResource(R.string.bottle_parked)
                    else -> null
                }
                if (locationText != null) {
                    Text(
                        text = locationText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val window = DrinkWindow.status(detail.vintage, currentYear)
                    if (detail.status == BottleStatus.IN_STORAGE && window != null) {
                        val container = when (window) {
                            DrinkStatus.PAST_WINDOW -> MaterialTheme.colorScheme.errorContainer
                            DrinkStatus.DRINK_SOON -> MaterialTheme.colorScheme.primaryContainer
                            else -> MaterialTheme.colorScheme.secondaryContainer
                        }
                        val content = when (window) {
                            DrinkStatus.PAST_WINDOW -> MaterialTheme.colorScheme.onErrorContainer
                            DrinkStatus.DRINK_SOON -> MaterialTheme.colorScheme.onPrimaryContainer
                            else -> MaterialTheme.colorScheme.onSecondaryContainer
                        }
                        Pill(text = drinkStatusLabel(window), containerColor = container, contentColor = content)
                    }
                    if (detail.status != BottleStatus.IN_STORAGE) {
                        Pill(text = bottleStatusLabel(detail.status))
                    }
                    RatingBadge(rating = detail.avgRating)
                }
            }
        }
    }
}
