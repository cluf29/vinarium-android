package ch.cluf.vinarium.core

import ch.cluf.vinarium.data.model.Vintage

enum class DrinkStatus {
    /** Before the drinking window's start year. */
    TOO_YOUNG,

    /** Inside the window, more than one year before the end. */
    DRINK_NOW,

    /** Inside the window and one year or less before the end. */
    DRINK_SOON,

    /** After the drinking window's end year. */
    PAST_WINDOW,
}

/** Pure drinking-window logic based on `drinkFromYear` / `drinkUntilYear`. */
object DrinkWindow {
    fun status(drinkFromYear: Int?, drinkUntilYear: Int?, currentYear: Int): DrinkStatus? {
        if (drinkFromYear == null && drinkUntilYear == null) return null
        if (drinkFromYear != null && currentYear < drinkFromYear) return DrinkStatus.TOO_YOUNG
        if (drinkUntilYear != null) {
            if (currentYear > drinkUntilYear) return DrinkStatus.PAST_WINDOW
            if (currentYear >= drinkUntilYear - 1) return DrinkStatus.DRINK_SOON
        }
        return DrinkStatus.DRINK_NOW
    }

    fun status(vintage: Vintage, currentYear: Int): DrinkStatus? =
        status(vintage.drinkFromYear, vintage.drinkUntilYear, currentYear)

    /** Drink window ends this year or next year. */
    fun needsAttention(vintage: Vintage, currentYear: Int): Boolean =
        vintage.drinkUntilYear != null && vintage.drinkUntilYear <= currentYear + 1

    fun isPastWindow(vintage: Vintage, currentYear: Int): Boolean =
        vintage.drinkUntilYear != null && currentYear > vintage.drinkUntilYear

    /** `drinkBeforeYear` bottle filter: drinkUntilYear is known and <= year. */
    fun isToDrinkBefore(vintage: Vintage, year: Int): Boolean =
        vintage.drinkUntilYear != null && vintage.drinkUntilYear <= year
}
