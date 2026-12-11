package app.cassettemate.cassette

import kotlin.math.max
import kotlin.math.min

/**
 * The one place that says how the app's layouts meet a screen.
 *
 * Everything the app lays out was drawn on a design canvas of 1334 × 750 pixels (the HiBy R4's screen, held sideways).
 * A screen of any other size or shape gets that canvas scaled to suit it, in one of two ways:
 *
 * - [flow]: the short side decides. For things that run along a list (the rack's rows), and for touch distances.
 *   A longer screen just has more room along its length.
 * - [fit]: the whole canvas has to be on screen, so whichever side runs out first decides. For a scene laid out
 *   in one piece (the case and its track list). On a screen as long as the R4's or longer this is the same as [flow];
 *   on a squarer one (a 4:3 tablet, a foldable's inner screen) it is smaller, so nothing is cut off.
 *
 * Both are in pixels per design unit, whichever way round the screen is held, and are 1 on the R4.
 */
object Design {
    const val SHORT = 750f
    const val LONG = 1334f

    fun flow(w: Float, h: Float): Float = min(w, h) / SHORT

    fun fit(w: Float, h: Float): Float = min(min(w, h) / SHORT, max(w, h) / LONG)
}

/**
 * What the screen is, for working out layouts and for the Diagnostics report. Pure numbers (so it can be tested),
 * made from what Android reports by [of].
 */
data class DisplayProfile(val widthPx: Int, val heightPx: Int, val densityDpi: Int, val naturalLandscape: Boolean) {
    val shortPx get() = min(widthPx, heightPx)
    val longPx get() = max(widthPx, heightPx)

    /** Long side over short side: 1.78 for the R4, about 2.2 for a modern phone, 1.33 for a 4:3 tablet. */
    val aspect get() = longPx.toFloat() / shortPx

    val shortDp get() = shortPx * 160f / densityDpi

    val flow get() = Design.flow(widthPx.toFloat(), heightPx.toFloat())
    val fit get() = Design.fit(widthPx.toFloat(), heightPx.toFloat())

    /** The kind of screen, by Android's own 600 dp line between handhelds and tablets. */
    val kind get() = when {
        shortDp >= 600f -> Kind.TABLET
        else -> Kind.HANDHELD
    }

    /** How the screen's shape compares with the R4's: [LONGER] than 16:9 (a tall phone), [SQUARER] (a tablet), or [SAME]. */
    val shape get() = when {
        aspect > Design.LONG / Design.SHORT * 1.04f -> Shape.LONGER
        aspect < Design.LONG / Design.SHORT * .96f -> Shape.SQUARER
        else -> Shape.SAME
    }

    enum class Kind { HANDHELD, TABLET }
    enum class Shape { LONGER, SAME, SQUARER }

    fun summary(): String =
        "$widthPx × $heightPx px, ${"%.2f".format(aspect)}:1, ${kind.name.lowercase()}, natural ${if (naturalLandscape) "landscape" else "portrait"}, " +
            "layout scale ${"%.2f".format(flow)} (whole-scene ${"%.2f".format(fit)})"
}
