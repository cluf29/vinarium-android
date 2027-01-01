package ch.cluf.vinarium.core

/**
 * Donation information shown in Settings. The app never contacts this host on
 * its own: the link is only handed to the browser on an explicit tap, with no
 * tracking and no query parameters.
 */
object Support {
    const val REVOLUT_TAG = "lucasp1e"
    const val SUPPORT_URL = "https://revolut.me/$REVOLUT_TAG"
}
