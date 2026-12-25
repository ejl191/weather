package com.ejl191.weather.core

enum class Agreement(val label: String) { LOW("Models disagree"), SOME("Models partly agree"), HIGH("Models agree") }

/**
 * How well separate weather models agree about one day. Agreement is judged on the middle half of the models,
 * so that a single stray one cannot decide it. The ranges cover every model and the forecast the app shows.
 */
class Confidence(private val day: Day, val models: List<ModelDay>) {
    private val rain = models.map { it.precipitation }

    val high = range(models.map { it.high } + day.high)
    val low = range(models.map { it.low } + day.low)
    val precipitation = range(rain + listOfNotNull(day.precipitation))
    val snowCm = range(models.map { it.snowfallCm } + listOfNotNull(day.snowfallCm))

    /** Models that expect rain or snow that a gauge could measure. */
    val wet = rain.count { it >= 0.25 }

    /** Widest disagreement between models about the high or the low, in °C. */
    val temperatureGap = maxOf(models.spanOf { it.high }, models.spanOf { it.low })

    val onTemperature: Agreement = maxOf(spread(models.map { it.high }), spread(models.map { it.low })).let {
        when {
            it <= 2.5 -> Agreement.HIGH
            it <= 5 -> Agreement.SOME
            else -> Agreement.LOW
        }
    }

    val onPrecipitation: Agreement = run {
        if (rain.max() - rain.min() <= 2.5) return@run Agreement.HIGH // Within a tenth of an inch.
        val dissent = minOf(wet, models.size - wet)
        val middle = spread(rain)
        val typical = quantile(rain, 0.5)
        when {
            dissent > models.size * 0.25 || middle > maxOf(5.0, typical) -> Agreement.LOW
            dissent == 0 && middle <= maxOf(2.5, typical / 2) -> Agreement.HIGH
            else -> Agreement.SOME
        }
    }

    /** Two or three models agreeing far ahead is weak evidence, so that never counts as high. */
    val overall: Agreement = minOf(onTemperature, onPrecipitation, if (models.size < FEW) Agreement.SOME else Agreement.HIGH)

    val few get() = models.size < FEW

    private fun List<ModelDay>.spanOf(pick: (ModelDay) -> Double) = maxOf(pick) - minOf(pick)
    private fun range(all: List<Double>) = all.min()..all.max()

    /** Width of the middle half, or of everything when there are too few for a middle. */
    private fun spread(all: List<Double>) =
        if (all.size < FEW) all.max() - all.min() else quantile(all, 0.75) - quantile(all, 0.25)

    private fun quantile(all: List<Double>, q: Double): Double {
        val sorted = all.sorted()
        val at = q * (sorted.size - 1)
        val i = at.toInt()
        return sorted[i] + (sorted[minOf(i + 1, sorted.lastIndex)] - sorted[i]) * (at - i)
    }

    private companion object {
        const val FEW = 4
    }
}

/** Null unless at least two models cover the day. */
fun WeatherReport.confidence(day: Day): Confidence? =
    models.filter { it.time == day.time }.takeIf { it.size >= 2 }?.let { Confidence(day, it) }
