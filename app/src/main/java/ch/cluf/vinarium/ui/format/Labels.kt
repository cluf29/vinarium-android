package ch.cluf.vinarium.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import ch.cluf.vinarium.R
import ch.cluf.vinarium.core.BottleSort
import ch.cluf.vinarium.core.DrinkStatus
import ch.cluf.vinarium.data.model.BottleLocation
import ch.cluf.vinarium.data.model.BottleStatus
import ch.cluf.vinarium.data.model.ShelfKind
import ch.cluf.vinarium.data.model.SlotRow
import ch.cluf.vinarium.data.model.Sweetness
import ch.cluf.vinarium.data.model.WineColor

@Composable
fun wineColorLabel(color: WineColor): String = stringResource(
    when (color) {
        WineColor.RED -> R.string.color_red
        WineColor.WHITE -> R.string.color_white
        WineColor.ROSE -> R.string.color_rose
        WineColor.SPARKLING -> R.string.color_sparkling
        WineColor.DESSERT -> R.string.color_dessert
        WineColor.FORTIFIED -> R.string.color_fortified
    },
)

@Composable
fun bottleStatusLabel(status: BottleStatus): String = stringResource(
    when (status) {
        BottleStatus.IN_STORAGE -> R.string.status_in_storage
        BottleStatus.CONSUMED -> R.string.status_consumed
        BottleStatus.GIFTED -> R.string.status_gifted
        BottleStatus.LOST -> R.string.status_lost
    },
)

@Composable
fun sweetnessLabel(sweetness: Sweetness?): String = if (sweetness == null) {
    stringResource(R.string.label_unspecified)
} else {
    stringResource(
        when (sweetness) {
            Sweetness.DRY -> R.string.sweetness_dry
            Sweetness.OFF_DRY -> R.string.sweetness_off_dry
            Sweetness.MEDIUM_SWEET -> R.string.sweetness_medium_sweet
            Sweetness.SWEET -> R.string.sweetness_sweet
        },
    )
}

@Composable
fun drinkStatusLabel(status: DrinkStatus): String = stringResource(
    when (status) {
        DrinkStatus.TOO_YOUNG -> R.string.drink_too_young
        DrinkStatus.DRINK_NOW -> R.string.drink_now
        DrinkStatus.DRINK_SOON -> R.string.drink_soon
        DrinkStatus.PAST_WINDOW -> R.string.drink_past
    },
)

@Composable
fun bottleSortLabel(sort: BottleSort): String = stringResource(
    when (sort) {
        BottleSort.NAME -> R.string.sort_name
        BottleSort.PRODUCER -> R.string.sort_producer
        BottleSort.YEAR_DESC -> R.string.sort_year_desc
        BottleSort.YEAR_ASC -> R.string.sort_year_asc
        BottleSort.RECENT_PURCHASE -> R.string.sort_recent_purchase
        BottleSort.DRINK_UNTIL_ASC -> R.string.sort_drink_until
        BottleSort.RATING_DESC -> R.string.sort_rating
    },
)

@Composable
fun slotRowLabel(row: SlotRow): String = stringResource(
    if (row == SlotRow.FRONT) R.string.row_front else R.string.row_back,
)

@Composable
fun bottleLocationLabel(location: BottleLocation): String {
    val row = slotRowLabel(location.row)
    return stringResource(
        R.string.location_format,
        location.shelfName,
        location.compartmentLabel,
        location.levelNumber + 1,
        row,
        location.column + 1,
    )
}

@Composable
fun drinkWindowLabel(from: Int?, until: Int?): String = when {
    from != null && until != null -> stringResource(R.string.drink_window_from_until, from, until)
    from != null -> stringResource(R.string.drink_window_from, from)
    until != null -> stringResource(R.string.drink_window_until, until)
    else -> stringResource(R.string.drink_window_unknown)
}

@Composable
fun bottleSizeLabel(ml: Int): String = stringResource(R.string.bottle_size_format, ml)

@Composable
fun shelfKindLabel(kind: ShelfKind): String = stringResource(
    when (kind) {
        ShelfKind.FRIDGE -> R.string.cellar_kind_fridge
        ShelfKind.SHELF -> R.string.cellar_kind_shelf
        ShelfKind.OTHER -> R.string.cellar_kind_other
    },
)

fun shelfKindIcon(kind: ShelfKind): Int = when (kind) {
    ShelfKind.FRIDGE -> R.drawable.ic_shelf_fridge
    ShelfKind.SHELF -> R.drawable.ic_shelf_rack
    ShelfKind.OTHER -> R.drawable.ic_shelf_other
}

fun shelfDefaultNameRes(kind: ShelfKind): Int = when (kind) {
    ShelfKind.FRIDGE -> R.string.default_fridge_name
    ShelfKind.SHELF -> R.string.default_shelf_name
    ShelfKind.OTHER -> R.string.default_other_shelf_name
}
