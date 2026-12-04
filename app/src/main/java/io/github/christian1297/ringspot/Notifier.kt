package io.github.christian1297.ringspot

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Optional notifications (SPEC section 6): off by default, three kinds that can be switched
 * separately in the app and, as separate channels, in the system settings.
 */
object Notifier {
    private const val CH_SWITCHED = "switched"
    private const val CH_NOT_SWITCHED = "not_switched"
    private const val CH_PROBLEMS = "problems"
    private const val ID_EVENT = 1
    private const val ID_PROBLEM = 2

    enum class Problem { LOCATION_OFF }

    // Channels only need to be created once per process; recreating them is harmless but wasted work.
    @Volatile private var channelsReady = false

    fun ensureChannels(context: Context) {
        if (channelsReady) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            NotificationChannel(CH_SWITCHED, context.getString(R.string.channel_switched), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_NOT_SWITCHED, context.getString(R.string.channel_not_switched), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CH_PROBLEMS, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_DEFAULT),
        ))
        channelsReady = true
    }

    fun outcome(context: Context, outcome: Outcome) {
        val settings = Store(context).notify
        if (!settings.enabled || !Device.hasNotificationPermission(context)) return
        val text = Texts.outcome(context, outcome) ?: return
        val switched = outcome is Outcome.Entered || outcome is Outcome.Left || outcome is Outcome.Fallback
        val notSwitched = outcome is Outcome.SkippedDoNotDisturb
        when {
            switched && settings.switched -> post(context, CH_SWITCHED, ID_EVENT, text, timeoutMs = 60_000)
            notSwitched && settings.notSwitched -> post(context, CH_NOT_SWITCHED, ID_EVENT, text, timeoutMs = 0)
        }
    }

    fun problem(context: Context, problem: Problem) {
        val settings = Store(context).notify
        if (!settings.enabled || !settings.problems || !Device.hasNotificationPermission(context)) return
        val text = when (problem) {
            Problem.LOCATION_OFF -> context.getString(R.string.problem_location_off)
        }
        post(context, CH_PROBLEMS, ID_PROBLEM, text, timeoutMs = 0)
    }

    private fun post(context: Context, channel: String, id: Int, text: String, timeoutMs: Long) {
        ensureChannels(context)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (timeoutMs > 0) builder.setTimeoutAfter(timeoutMs)
        context.getSystemService(NotificationManager::class.java).notify(id, builder.build())
    }
}
