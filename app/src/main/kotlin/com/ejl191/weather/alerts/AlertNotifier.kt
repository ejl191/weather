package com.ejl191.weather.alerts

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ejl191.weather.MainActivity
import com.ejl191.weather.R
import com.ejl191.weather.core.AlertPlan
import com.ejl191.weather.core.Notice
import com.ejl191.weather.core.rank

class AlertNotifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun allowed() = manager.areNotificationsEnabled()

    @SuppressLint("MissingPermission") // Callers check allowed().
    fun show(plan: AlertPlan, now: Long) {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(SERIOUS, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName("Severe weather").setDescription("Extreme and severe alerts").build(),
                NotificationChannelCompat.Builder(OTHER, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName("Other weather alerts").setDescription("Moderate and minor alerts").build(),
            ),
        )
        val showing = context.getSystemService(NotificationManager::class.java).activeNotifications.mapNotNull { it.tag }.toSet()
        // A routine update must not bring back something the user swiped away.
        plan.post.filter { it.news || it.key in showing }.forEach { manager.notify(it.key, ID, build(it, now)) }
        plan.clear.forEach { manager.cancel(it, ID) }
    }

    fun clear(keys: List<String>) = keys.forEach { manager.cancel(it, ID) }

    private fun build(n: Notice, now: Long): android.app.Notification {
        val alert = n.alert
        val text = alert.headline.ifEmpty { alert.area }
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_PLACE, n.places.first().key)
        return NotificationCompat.Builder(context, if (alert.rank() >= 3) SERIOUS else OTHER)
            .setSmallIcon(R.drawable.ic_notice)
            .setColor(0xFFD4AF61.toInt())
            .setContentTitle("${alert.event}: ${n.places.joinToString { it.name }}")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOf(text, alert.instruction.replace(Regex("\\s+"), " ").trim()).filter { it.isNotEmpty() }.joinToString("\n\n")))
            .setPriority(if (alert.rank() >= 3) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(PendingIntent.getActivity(context, n.key.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setOnlyAlertOnce(!n.news)
            .setAutoCancel(true)
            .apply { alert.expires?.let { setTimeoutAfter((it - now) * 1000) } }
            .build()
    }

    companion object {
        private const val ID = 1
        const val SERIOUS = "serious"
        const val OTHER = "other"
    }
}
