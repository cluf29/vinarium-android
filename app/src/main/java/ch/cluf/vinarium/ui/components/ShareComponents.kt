package ch.cluf.vinarium.ui.components

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.ShareLabels
import java.util.Locale

/** Localized labels for [ch.cluf.vinarium.core.ShareText], resolved for the active app language. */
@Composable
fun rememberShareLabels(): ShareLabels = ShareLabels(
    wine = stringResource(R.string.label_wine),
    producer = stringResource(R.string.label_producer),
    vintage = stringResource(R.string.label_vintage),
    color = stringResource(R.string.label_color),
    appellation = stringResource(R.string.label_appellation),
    grapes = stringResource(R.string.label_grapes),
    drinkWindow = stringResource(R.string.bottle_drink_window),
    reference = stringResource(R.string.label_reference_url),
    bottleSize = stringResource(R.string.label_bottle_size),
    date = stringResource(R.string.label_tasting_date),
    rating = stringResource(R.string.label_rating),
    occasion = stringResource(R.string.label_occasion),
    tastingNotes = stringResource(R.string.label_notes_tasting),
    drinkWindowFromUntil = stringResource(R.string.drink_window_from_until),
    drinkWindowFrom = stringResource(R.string.drink_window_from),
    drinkWindowUntil = stringResource(R.string.drink_window_until),
    ratingValueFormat = stringResource(R.string.rating_value_format),
    bottleSizeFormat = stringResource(R.string.bottle_size_format),
)

/** Active app locale (in-app language selector included), for localized dates and numbers. */
@Composable
fun rememberShareLocale(): Locale = LocalLocale.current.platformLocale

/**
 * Share-sheet chooser for plain text: `ACTION_SEND`, `text/plain`, `EXTRA_TEXT`
 * only. No stream (no photo), no extra permission, no network call.
 */
fun shareTextIntent(text: String, chooserTitle: String): Intent {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    return Intent.createChooser(send, chooserTitle)
}
