package com.example.gymplan

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** The only thing in the app that vibrates: fires when an alarm-clock countdown ends. */
class TimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        vibrateAlarm(context)
    }
}

const val HOLD_ALARM_KEY = "hold"

fun timerAlarmKey(id: Long) = "timer-$id"

private const val ALARM_ACTION = "com.example.gymplan.TIMER_ALARM"
private val ALARM_URI = "treineco://alarm/"

private fun alarmIntent(c: Context, key: String) = Intent(c, TimerReceiver::class.java)
    .setAction(ALARM_ACTION)
    .setData(Uri.parse(ALARM_URI + key))

private fun alarmPendingIntent(c: Context, key: String, flags: Int) =
    PendingIntent.getBroadcast(c, key.hashCode(), alarmIntent(c, key), flags or PendingIntent.FLAG_IMMUTABLE)

/** Schedules an alarm-clock buzz for [triggerAt]; the receiver vibrates even in the background. */
fun scheduleTimerAlarm(c: Context, key: String, triggerAt: Long) {
    if (triggerAt <= 0) return
    val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val show = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    try {
        am.setAlarmClock(
            AlarmManager.AlarmClockInfo(triggerAt, show),
            alarmPendingIntent(c, key, PendingIntent.FLAG_UPDATE_CURRENT),
        )
    } catch (e: SecurityException) {
        // Exact alarms unavailable: the UI tick still marks the timer done, just without a buzz.
    }
}

fun cancelTimerAlarm(c: Context, key: String) {
    val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val pi = alarmPendingIntent(c, key, PendingIntent.FLAG_NO_CREATE) ?: return
    am.cancel(pi)
}

/** Re-syncs timer alarms with saved state: pending ones scheduled, idle/paused ones canceled. */
fun syncTimerAlarms(c: Context, timers: List<CountdownTimer>, now: Long = System.currentTimeMillis()) {
    timers.forEach { t ->
        val key = timerAlarmKey(t.id)
        when (t.timer.phase) {
            TimerPhase.RUNNING -> if (t.timer.endAt > now) scheduleTimerAlarm(c, key, t.timer.endAt)
            TimerPhase.IDLE, TimerPhase.PAUSED -> cancelTimerAlarm(c, key)
            // A UI tick may have marked it DONE just before its pending alarm fires: never cancel.
            else -> {}
        }
    }
}

/** Cancels every alarm of [timers], including done ones; used when an import replaces them. */
fun cancelTimerAlarms(c: Context, timers: List<CountdownTimer>) {
    timers.forEach { cancelTimerAlarm(c, timerAlarmKey(it.id)) }
}

/** Alarm-usage vibration so the buzz plays even when the app is not in the foreground. */
@Suppress("DEPRECATION") // Vibrator and AudioAttributes overload are the pre-API 33 paths
private fun vibrateAlarm(c: Context) {
    val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        (c.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    else c.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    if (!v.hasVibrator()) return
    val effect = VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 180), -1)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
    } else {
        v.vibrate(
            effect,
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
    }
}
