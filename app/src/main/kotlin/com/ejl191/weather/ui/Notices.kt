package com.ejl191.weather.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ejl191.weather.Saved
import com.ejl191.weather.core.AlertLevel
import com.ejl191.weather.core.Falling
import com.ejl191.weather.core.Spell
import java.time.ZoneId

class NoticeActions(
    val turn: (Boolean) -> Unit = {},
    val level: (AlertLevel) -> Unit = {},
    val dismissOffer: () -> Unit = {},
    val openSettings: () -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoticePanel(saved: Saved, blocked: Boolean, actions: NoticeActions, modifier: Modifier = Modifier) = Panel("Severe Weather Notices", modifier) {
    Row(
        Modifier.fillMaxWidth().toggleable(saved.notices, role = Role.Switch, onValueChange = actions.turn).padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Notify me about alerts", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(saved.notices, null)
    }
    if (saved.notices) {
        if (blocked) {
            Text("Android is blocking notifications for this app, so no alerts can reach you.", style = MaterialTheme.typography.bodyMedium, color = Deco.Warning)
            TextButton(actions.openSettings) { Text("Open notification settings") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AlertLevel.entries.forEach { FilterChip(saved.noticeLevel == it, { actions.level(it) }, { Text(it.label) }) }
        }
        val watched = saved.watched.map { it.name }.distinct()
        Text(
            if (watched.isEmpty()) "None of your places are in the US, where these alerts come from."
            else "Watching ${watched.joinToString()}." + (saved.noticesCheckedAt?.let { " Last checked ${it.format("EEE h:mm a", ZoneId.systemDefault())}." } ?: ""),
            Modifier.padding(top = 8.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (saved.notices && saved.here != null) {
        Text(
            "Where I am means the last location found while the app was open. Open it after you travel.",
            Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = Deco.Muted,
        )
    }
    Text(
        "US National Weather Service alerts, checked every 15 minutes or so. Android can delay checks by 30 minutes or more, so keep your phone's emergency alerts on too.",
        style = MaterialTheme.typography.bodySmall, color = Deco.Muted,
    )
}

/** Shown once, until the user picks either answer. */
@Composable
fun NoticeOffer(actions: NoticeActions) = Panel("Severe Weather Notices") {
    Text("Get a notification when the National Weather Service issues a serious alert for your places.", style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ actions.turn(true) }, shape = MaterialTheme.shapes.extraSmall) { Text("Turn on") }
        TextButton(actions.dismissOffer) { Text("Not now") }
    }
}

/**
 * "Rain starting around 4:15 PM, ending by 6:00 PM". [alreadyWet] means the sky report already shows rain or snow,
 * when "starting" would contradict it.
 */
fun Spell.sentence(zone: ZoneId, alreadyWet: Boolean = false): String {
    fun Long.clock() = format("h:mm a", zone).replace(' ', '\u00A0') // Keeps "4:15 PM" on one line.
    val what = falling.label
    val begins = if (alreadyWet) "More ${what.lowercase()} from around" else "$what starting around"
    return when {
        start == null && end == null -> "$what likely past ${dataUntil.clock()}"
        start == null -> "$what ending around ${end!!.clock()}"
        end == null -> "$begins ${start!!.clock()}, lasting past ${dataUntil.clock()}"
        else -> "$begins ${start!!.clock()}, ending by ${end!!.clock()}"
    }
}
