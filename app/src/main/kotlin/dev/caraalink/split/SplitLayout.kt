package dev.caraalink.split

import kotlin.math.abs
import kotlin.math.roundToInt

enum class AaSide { LEFT, RIGHT }

/** Geometry of the car's split screen: Android Auto's share of the width, after the divider. */
object SplitLayout {
    const val MIN_FRACTION = 0.3f
    const val DEFAULT_AA_FRACTION = 0.6f
    const val DIVIDER_PX = 24
    const val REFIT_DELAY_MS = 1000L
    const val REFIT_TOLERANCE_PX = 8

    fun clamp(fraction: Float): Float = fraction.coerceIn(MIN_FRACTION, 1f - MIN_FRACTION)

    fun aaWidth(carWidth: Int, aaFraction: Float): Int = ((carWidth - DIVIDER_PX) * clamp(aaFraction)).roundToInt()

    /** Android Auto's fraction when the divider's centre sits at [x]. */
    fun fractionAt(x: Float, carWidth: Int, aaSide: AaSide): Float {
        val usable = (carWidth - DIVIDER_PX).coerceAtLeast(1)
        val left = (x - DIVIDER_PX / 2f) / usable
        return clamp(if (aaSide == AaSide.LEFT) left else 1f - left)
    }

    /** The size Android Auto lays itself out for: full screen unless split is on and the car is landscape. */
    fun aaArea(carWidth: Int, carHeight: Int, splitEnabled: Boolean, aaFraction: Float): Pair<Int, Int> {
        if (!splitEnabled || carWidth <= 0 || carHeight <= 0 || carHeight > carWidth) return carWidth to carHeight
        return aaWidth(carWidth, aaFraction) to carHeight
    }
}

/** Decides whether a finished drag needs Android Auto reconnected for a new width. */
class RefitTracker(private var appliedAaWidth: Int) {
    @Volatile var inProgress: Boolean = false

    fun needsRefit(newAaWidth: Int): Boolean =
        !inProgress && abs(newAaWidth - appliedAaWidth) > SplitLayout.REFIT_TOLERANCE_PX

    fun applied(aaWidth: Int) {
        appliedAaWidth = aaWidth
    }
}
