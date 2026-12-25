package top.yyzmiao.lifealarm.ui

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import top.yyzmiao.lifealarm.core.AlarmScheduler
import top.yyzmiao.lifealarm.core.AlarmStore
import top.yyzmiao.lifealarm.databinding.ActivityAlarmRingingBinding
import top.yyzmiao.lifealarm.service.AlarmRingService
import top.yyzmiao.lifealarm.service.KeepAliveService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlarmRingingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAlarmRingingBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        turnScreenOnAndDismissKeyguard()

        binding = ActivityAlarmRingingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val alarmId = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID) ?: ""
        val title = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_TITLE) ?: "强提醒时间到"
        val nowStr = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date())

        binding.tvTime.text = nowStr
        binding.tvTitle.text = title

        binding.btnSnooze5.setOnClickListener { sendSnooze(alarmId, title, 5) }
        binding.btnSnooze10.setOnClickListener { sendSnooze(alarmId, title, 10) }
        binding.btnDismiss.setOnClickListener {
            if (alarmId.isNotBlank()) {
                AlarmStore(this).markDone(alarmId)
            }
            val stop = Intent(this, AlarmRingService::class.java).apply {
                action = AlarmRingService.ACTION_STOP_RING
            }
            startService(stop)
            KeepAliveService.refresh(this)
            finish()
        }
    }

    private fun sendSnooze(id: String, title: String, minutes: Int) {
        val intent = Intent(this, AlarmRingService::class.java).apply {
            action = AlarmRingService.ACTION_SNOOZE
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
            putExtra(AlarmScheduler.EXTRA_ALARM_TITLE, title)
            putExtra(AlarmRingService.EXTRA_SNOOZE_MIN, minutes)
        }
        startService(intent)
        finish()
    }

    private fun turnScreenOnAndDismissKeyguard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(KeyguardManager::class.java)
            km?.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}
