package top.yyzmiao.lifealarm.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import top.yyzmiao.lifealarm.LifeAlarmApp
import top.yyzmiao.lifealarm.core.AlarmItem
import top.yyzmiao.lifealarm.core.AlarmScheduler
import top.yyzmiao.lifealarm.core.AlarmStore
import top.yyzmiao.lifealarm.ui.AlarmRingingActivity

class AlarmRingService : Service() {

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())

    private var currentVolume = 0.25f
    private val volumeRamp = object : Runnable {
        override fun run() {
            if (currentVolume < 1.0f) {
                currentVolume = (currentVolume + 0.15f).coerceAtMost(1.0f)
                player?.setVolume(currentVolume, currentVolume)
                handler.postDelayed(this, 2500L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_RING -> {
                stopRinging()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                val id = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID) ?: ""
                val title = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "强提醒"
                val minutes = intent.getIntExtra(EXTRA_SNOOZE_MIN, 5)
                if (id.isNotBlank()) AlarmStore(this).markDone(id)
                val snooze = AlarmItem(
                    id = "snooze-${System.currentTimeMillis()}",
                    title = "【贪睡+${minutes}m】$title",
                    triggerAtMillis = System.currentTimeMillis() + minutes * 60_000L,
                    level = "red",
                    source = "snooze"
                )
                AlarmStore(this).upsertAlarm(snooze)
                AlarmScheduler.scheduleAlarm(this, snooze)
                KeepAliveService.refresh(this)
                stopRinging()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val id = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID) ?: "alarm-${System.currentTimeMillis()}"
        val title = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "强提醒时间到"
        val level = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_LEVEL) ?: "red"

        acquireWakeLock()
        startForeground(NOTIFICATION_ID, buildFullScreenNotification(id, title, level))
        startAlarmAudio()
        startVibration()
        launchRingingScreen(id, title, level)
        return START_STICKY
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "lifealarm:active_ring_wakelock"
        )?.apply {
            acquire(5 * 60 * 1000L)
        }
    }

    private fun buildFullScreenNotification(id: String, title: String, level: String): Notification {
        val ringIntent = Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
            putExtra(AlarmScheduler.EXTRA_ALARM_TITLE, title)
            putExtra(AlarmScheduler.EXTRA_ALARM_LEVEL, level)
        }
        val fullPi = PendingIntent.getActivity(
            this,
            id.hashCode(),
            ringIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, AlarmRingService::class.java).apply {
            action = ACTION_STOP_RING
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
        }
        val stopPi = PendingIntent.getService(
            this,
            id.hashCode() + 1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, LifeAlarmApp.CHANNEL_STRONG_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("强提醒")
            .setContentText(title)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullPi, true)
            .addAction(0, "关闭响铃", stopPi)
            .build()
    }

    private fun launchRingingScreen(id: String, title: String, level: String) {
        try {
            val intent = Intent(this, AlarmRingingActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
                putExtra(AlarmScheduler.EXTRA_ALARM_TITLE, title)
                putExtra(AlarmScheduler.EXTRA_ALARM_LEVEL, level)
            }
            startActivity(intent)
        } catch (_: Exception) {
            // 某些 ROM 依赖 fullScreenIntent 拉起
        }
    }

    private fun startAlarmAudio() {
        stopAudio()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            setDataSource(this@AlarmRingService, uri)
            isLooping = true
            setVolume(currentVolume, currentVolume)
            prepare()
            start()
        }
        handler.postDelayed(volumeRamp, 2500L)
    }

    private fun startVibration() {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        val pattern = longArrayOf(0, 700, 300, 700, 300, 1000)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(pattern, 0)
        }
    }

    private fun stopAudio() {
        handler.removeCallbacks(volumeRamp)
        try {
            player?.stop()
        } catch (_: Exception) {}
        player?.release()
        player = null
    }

    private fun stopRinging() {
        stopAudio()
        vibrator?.cancel()
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        wakeLock = null
    }

    override fun onDestroy() {
        stopRinging()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_RING = "top.yyzmiao.lifealarm.ACTION_START_RING"
        const val ACTION_STOP_RING = "top.yyzmiao.lifealarm.ACTION_STOP_RING"
        const val ACTION_SNOOZE = "top.yyzmiao.lifealarm.ACTION_SNOOZE"
        const val EXTRA_SNOOZE_MIN = "extra_snooze_min"
        private const val NOTIFICATION_ID = 2001
    }
}
