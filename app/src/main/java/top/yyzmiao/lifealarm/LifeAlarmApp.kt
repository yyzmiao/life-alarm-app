package top.yyzmiao.lifealarm

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import top.yyzmiao.lifealarm.core.AlarmScheduler
import top.yyzmiao.lifealarm.core.AlarmStore
import top.yyzmiao.lifealarm.service.KeepAliveService

class LifeAlarmApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        val store = AlarmStore(this)
        AlarmScheduler.rescheduleAll(this, store.getActiveAlarms())
        AlarmScheduler.schedulePeriodicSync(this)
        KeepAliveService.start(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return

        val keepAlive = NotificationChannel(
            CHANNEL_KEEP_ALIVE,
            "保活常驻状态",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "显示下一次强提醒时间与同步状态，保障后台稳定运行"
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val strongAlarm = NotificationChannel(
            CHANNEL_STRONG_ALARM,
            "强提醒闹钟（锁屏全屏响铃）",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "绕过静音与免打扰的强提醒全屏告警通道"
            setBypassDnd(true)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 700, 300, 700, 300, 1000)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setSound(alarmUri, audioAttrs)
        }

        nm.createNotificationChannel(keepAlive)
        nm.createNotificationChannel(strongAlarm)
    }

    companion object {
        const val CHANNEL_KEEP_ALIVE = "lifealarm_keep_alive"
        const val CHANNEL_STRONG_ALARM = "lifealarm_strong_alarm"
    }
}
