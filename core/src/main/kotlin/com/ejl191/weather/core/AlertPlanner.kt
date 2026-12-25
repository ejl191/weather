package com.ejl191.weather.core

import kotlinx.serialization.Serializable

/** How serious an alert must be before it interrupts anyone. */
@Serializable
enum class AlertLevel(val label: String, internal val rank: Int) {
    EXTREME("Extreme only", 4), SEVERE("Severe and up", 3), MODERATE("Moderate and up", 2), ALL("Everything", 1),
}

/** Civil emergencies arrive with no severity, so an unrated alert counts as severe. Air quality alerts are the exception. */
fun Alert.rank(): Int = when (severity) {
    "Extreme" -> 4
    "Severe" -> 3
    "Moderate" -> 2
    "Minor" -> 1
    else -> if (event.startsWith("Air Quality")) 2 else 3
}

/** An alert the user has already been told about. */
@Serializable
data class Noticed(val key: String, val ids: List<String>, val rank: Int, val places: List<String>)

data class Notice(
    val key: String,
    val alert: Alert,
    val places: List<Place>,
    /** False for a routine update to something already announced. */
    val news: Boolean,
)

class AlertPlan(val post: List<Notice>, val clear: List<String>, val noticed: List<Noticed>)

/**
 * Decides what is worth a notification. The Weather Service reissues each alert many times, so an alert is
 * news only when it first appears, gets more severe or reaches another place.
 */
object AlertPlanner {
    /** [found] maps each place to its active alerts, or to null if that check failed. */
    fun plan(found: Map<Place, List<Alert>?>, before: List<Noticed>, level: AlertLevel, now: Long): AlertPlan {
        val unknown = found.filterValues { it == null }.keys.map { it.key }.toSet()
        val current = found.flatMap { (place, alerts) -> alerts.orEmpty().map { place to it } }
            .filter { (_, a) -> a.rank() >= level.rank && (a.expires ?: Long.MAX_VALUE) > now }
            .groupBy { (_, a) -> a.stormKey }

        val post = mutableListOf<Notice>()
        val after = mutableListOf<Noticed>()
        val matched = mutableSetOf<String>()
        for ((stormKey, pairs) in current) {
            val alert = pairs.map { it.second }.maxBy { it.rank() }
            val ids = pairs.map { it.second.id }.distinct()
            val earlier = pairs.flatMap { it.second.replaces }.toSet() + ids
            val prior = before.firstOrNull { it.key == stormKey } ?: before.firstOrNull { b -> b.key !in current && b.ids.any(earlier::contains) }
            val key = prior?.key ?: stormKey
            if (!matched.add(key)) continue
            val places = pairs.map { it.first }.distinctBy { it.key }
            // A place that couldn't be checked keeps its alert rather than announcing it again later.
            val carried = prior?.places.orEmpty().filter { it in unknown }
            val news = prior == null || alert.rank() > prior.rank || places.any { it.key !in prior.places }
            if (news || ids.any { it !in prior!!.ids }) post += Notice(key, alert, places, news)
            after += Noticed(key, ids, alert.rank(), (places.map { it.key } + carried).distinct())
        }
        val (kept, gone) = before.filter { it.key !in matched }.partition { b -> b.places.any(unknown::contains) }
        return AlertPlan(post.sortedByDescending { it.alert.rank() }, gone.map { it.key }, after + kept)
    }
}
