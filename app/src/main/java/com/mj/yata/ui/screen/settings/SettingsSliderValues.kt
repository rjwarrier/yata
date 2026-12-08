package com.mj.yata.ui.screen.settings

import kotlin.math.roundToInt

/** Compose's steps count excludes both endpoints. Calculate the grid in double precision. */
internal fun snapSettingsSliderValue(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int
): Float {
    val clamped = value.coerceIn(range.start, range.endInclusive)
    if (steps <= 0 || range.start == range.endInclusive) return clamped
    val start = range.start.toDouble()
    val span = range.endInclusive.toDouble() - start
    val intervals = steps + 1
    val stop = ((clamped.toDouble() - start) / span * intervals).roundToInt()
    return (start + span * stop / intervals).toFloat().coerceIn(range.start, range.endInclusive)
}
