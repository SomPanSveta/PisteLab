package app.pistelab.android.domain.season

/**
 * Pure-Kotlin helpers for the shareable Season Card (`SeasonCardGenerator`): resort subtitle line
 * composition and monthly mini bar-chart normalisation. No `android.*` dependencies.
 */
object SeasonCardSupport {

    const val DEFAULT_MAX_RESORT_NAMES: Int = 3
    const val DEFAULT_MAX_BARS: Int = 8
    const val RESORT_SEPARATOR: String = " • "

    /**
     * Joins up to [maxNames] distinct, non-blank resort names with [RESORT_SEPARATOR] and appends
     * `+N` for the remaining resorts. Returns `null` when no resort names are available.
     */
    fun formatResortsLine(
        names: List<String>,
        maxNames: Int = DEFAULT_MAX_RESORT_NAMES
    ): String? {
        val distinct = names
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
        if (distinct.isEmpty()) return null
        val safeMax = maxNames.coerceAtLeast(1)
        val shown = distinct.take(safeMax)
        val remaining = distinct.size - shown.size
        val base = shown.joinToString(RESORT_SEPARATOR)
        return if (remaining > 0) "$base$RESORT_SEPARATOR+$remaining" else base
    }

    /**
     * Keeps the most recent [maxBars] monthly values (chronological order preserved) so the card
     * chart never becomes crowded.
     */
    fun <T> limitBars(bars: List<T>, maxBars: Int = DEFAULT_MAX_BARS): List<T> {
        val safeMax = maxBars.coerceAtLeast(1)
        return if (bars.size <= safeMax) bars else bars.takeLast(safeMax)
    }

    /**
     * Normalises [values] to bar-height fractions in `0f..1f` relative to the maximum value.
     * Non-positive values map to `0f`; any positive value is lifted to at least [minVisibleFraction]
     * so small months stay visible. Non-finite values are treated as zero.
     */
    fun barFractions(
        values: List<Float>,
        minVisibleFraction: Float = 0.06f
    ): List<Float> {
        if (values.isEmpty()) return emptyList()
        val cleaned = values.map { if (it.isFinite() && it > 0f) it else 0f }
        val maxValue = cleaned.maxOrNull() ?: 0f
        if (maxValue <= 0f) return cleaned.map { 0f }
        val floor = minVisibleFraction.coerceIn(0f, 0.5f)
        return cleaned.map { value ->
            if (value <= 0f) 0f else (value / maxValue).coerceIn(floor, 1f)
        }
    }
}
