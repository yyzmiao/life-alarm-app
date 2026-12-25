package top.yyzmiao.lifealarm.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import top.yyzmiao.lifealarm.receiver.AlarmReceiver
import top.yyzmiao.lifealarm.receiver.SyncReceiver
import top.yyzmiao.lifealarm.ui.MainActivity

/**
 * 大厂级强提醒调度核心：
 * 1. 所有正式闹钟一律使用 AlarmManager.setAlarmClock() —— 在 Doze / ColorOS Athena /
 *    省电策略中享有系统级闹钟最高豁免权，状态栏显示闹钟图标。
 * 2. 定时同步采用 setAndAllowWhileIdle() + WorkManager 双保险。
 */
object AlarmScheduler {

    const val EXTRA_ALARM_ID = "extra_alarm_id"
    const val EXTRA_ALARM_TITLE = "extra_alarm_title"
    const val EXTRA_ALARM_LEVEL = "extra_alarm_level"

    private const val SYNC_REQUEST_CODE = 990001
    private const val SYNC_INTERVAL_MS = 15 * 60 * 1000L

    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleAlarm(context: Context, item: AlarmItem): Boolean {
        val am = context.getSystemService(AlarmManager::class.java) ?: return false
        if (item.done) {
            cancelAlarm(context, item.id)
            return false
        }

        val now = System.currentTimeMillis()
        val triggerAt = if (item.triggerAtMillis <= now) now + 1000L else item.triggerAtMillis

        val triggerIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = "top.yyzmiao.lifealarm.ACTION_FIRE_ALARM"
            putExtra(EXTRA_ALARM_ID, item.id)
            putExtra(EXTRA_ALARM_TITLE, item.title)
            putExtra(EXTRA_ALARM_LEVEL, item.level)
        }
        val pi = PendingIntent.getBroadcast(
            context,
            item.id.hashCode(),
            triggerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = PendingIntent.getActivity(
            context,
            item.id.hashCode(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return try {
            val info = AlarmManager.AlarmClockInfo(triggerAt, showIntent)
            am.setAlarmClock(info, pi)
            true
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            false
        }
    }

    fun cancelAlarm(context: Context, alarmId: String) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerIntent = Intent(context, AlarmReceiver::class.java).apply {
            action = "top.yyzmiao.lifealarm.ACTION_FIRE_ALARM"
        }
        val pi = PendingIntent.getBroadcast(
            context,
            alarmId.hashCode(),
            triggerIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pi != null) {
            am.cancel(pi)
            pi.cancel()
        }
    }

    fun rescheduleAll(context: Context, items: List<AlarmItem>) {
        val now = System.currentTimeMillis()
        items.filter { !it.done && it.triggerAtMillis > now - 30_000L }.forEach {
            scheduleAlarm(context, it)
        }
    }

    fun schedulePeriodicSync(context: Context, delayMs: Long = SYNC_INTERVAL_MS) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, SyncReceiver::class.java).apply {
            action = "top.yyzmiao.lifealarm.ACTION_SYNC_NOW"
        }
        val pi = PendingIntent.getBroadcast(
            context,
            SYNC_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = System.currentTimeMillis() + delayMs
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
    }
}
