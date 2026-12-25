package top.yyzmiao.lifealarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import top.yyzmiao.lifealarm.core.AlarmScheduler
import top.yyzmiao.lifealarm.service.AlarmRingService

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pm = context.getSystemService(PowerManager::class.java)
        val wl = pm?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "lifealarm:alarm_receiver_wakelock"
        )
        wl?.acquire(15_000L)

        try {
            val id = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID) ?: "manual-${System.currentTimeMillis()}"
            val title = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "强提醒时间到"
            val level = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LEVEL) ?: "red"

            val svcIntent = Intent(context, AlarmRingService::class.java).apply {
                action = AlarmRingService.ACTION_START_RING
                putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
                putExtra(AlarmScheduler.EXTRA_ALARM_TITLE, title)
                putExtra(AlarmScheduler.EXTRA_ALARM_LEVEL, level)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(svcIntent)
            } else {
                context.startService(svcIntent)
            }
        } finally {
            if (wl?.isHeld == true) {
                wl.release()
            }
        }
    }
}
