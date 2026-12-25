package top.yyzmiao.lifealarm.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import top.yyzmiao.lifealarm.LifeAlarmApp
import top.yyzmiao.lifealarm.core.AlarmScheduler
import top.yyzmiao.lifealarm.core.AlarmStore
import top.yyzmiao.lifealarm.ui.MainActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class KeepAliveService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification())
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 多任务划掉卡片后自动补拉服务与闹钟
        val store = AlarmStore(this)
        AlarmScheduler.rescheduleAll(this, store.getActiveAlarms())
        start(this)
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        val store = AlarmStore(this)
        val next = store.getActiveAlarms().firstOrNull()
        val content = if (next != null) {
            val fmt = SimpleDateFormat("MM/dd HH:mm", Locale.CHINA)
            "下次：${fmt.format(Date(next.triggerAtMillis))} · ${next.title}"
        } else {
            "强提醒守护中 · 当前无待响闹钟"
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, LifeAlarmApp.CHANNEL_KEEP_ALIVE)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("LifeAlarm 保活运行中")
            .setContentText(content)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {
                // 部分 Android 12+ 后台限制场景下交由 AlarmManager 兜底
            }
        }

        fun refresh(context: Context) = start(context)
    }
}
