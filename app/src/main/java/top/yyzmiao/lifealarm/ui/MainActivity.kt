package top.yyzmiao.lifealarm.ui

import android.Manifest
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import top.yyzmiao.lifealarm.core.AlarmItem
import top.yyzmiao.lifealarm.core.AlarmScheduler
import top.yyzmiao.lifealarm.core.AlarmStore
import top.yyzmiao.lifealarm.core.AlarmSyncClient
import top.yyzmiao.lifealarm.databinding.ActivityMainBinding
import top.yyzmiao.lifealarm.service.KeepAliveService
import java.util.Calendar
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: AlarmStore
    private lateinit var adapter: AlarmAdapter
    private val ioExecutor = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        store = AlarmStore(this)
        adapter = AlarmAdapter(
            onDone = { item ->
                store.markDone(item.id)
                AlarmScheduler.cancelAlarm(this, item.id)
                KeepAliveService.refresh(this)
                refreshUi()
            },
            onDelete = { item ->
                store.deleteAlarm(item.id)
                AlarmScheduler.cancelAlarm(this, item.id)
                KeepAliveService.refresh(this)
                refreshUi()
            }
        )

        binding.rvAlarms.layoutManager = LinearLayoutManager(this)
        binding.rvAlarms.adapter = adapter

        binding.btnTestAlarm.setOnClickListener { scheduleTestAlarm() }
        binding.btnAddAlarm.setOnClickListener { showAddAlarmDialog() }
        binding.btnSyncNow.setOnClickListener { runSyncNow() }
        binding.btnConfigSync.setOnClickListener { showSyncConfigDialog() }
        binding.btnCheckKeepAlive.setOnClickListener { showKeepAliveSelfCheck() }
        binding.btnCopyThanox.setOnClickListener { copyThanoxGuide() }

        requestNotificationIfNeeded()
        KeepAliveService.start(this)
        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun refreshUi() {
        val exactOk = AlarmScheduler.canScheduleExact(this)
        val pm = getSystemService(PowerManager::class.java)
        val batteryOk = pm?.isIgnoringBatteryOptimizations(packageName) == true
        val overlayOk = Settings.canDrawOverlays(this)

        binding.tvHealthStatus.text = buildString {
            append("精确闹钟: ").append(if (exactOk) "✅" else "❌").append("   ")
            append("电池白名单: ").append(if (batteryOk) "✅" else "❌").append("   ")
            append("悬浮窗: ").append(if (overlayOk) "✅" else "⚠️")
            append("\n").append(store.getLastSyncStatus())
        }

        val items = store.getActiveAlarms()
        adapter.submitList(items)
        binding.tvCount.text = "待响强提醒（${items.size} 条）"
    }

    private fun scheduleTestAlarm() {
        val item = AlarmItem(
            id = "test-${System.currentTimeMillis()}",
            title = "锁屏强提醒测试（验证响铃、震动与亮屏弹窗）",
            triggerAtMillis = System.currentTimeMillis() + 10_000L,
            level = "red",
            source = "local"
        )
        store.upsertAlarm(item)
        AlarmScheduler.scheduleAlarm(this, item)
        KeepAliveService.refresh(this)
        refreshUi()
        Toast.makeText(this, "已设 10 秒后测试闹钟，立刻锁屏体验！", Toast.LENGTH_LONG).show()
    }

    private fun showAddAlarmDialog() {
        val cal = Calendar.getInstance()
        val input = EditText(this).apply { hint = "提醒内容（如：选机票座位）" }
        TimePickerDialog(
            this,
            { _, hour, minute ->
                cal.set(Calendar.HOUR_OF_DAY, hour)
                cal.set(Calendar.MINUTE, minute)
                cal.set(Calendar.SECOND, 0)
                if (cal.timeInMillis <= System.currentTimeMillis()) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                AlertDialog.Builder(this)
                    .setTitle("添加本地强提醒")
                    .setView(input)
                    .setPositiveButton("确定") { _, _ ->
                        val title = input.text.toString().trim().ifBlank { "强提醒" }
                        val item = AlarmItem(
                            id = "local-${System.currentTimeMillis()}",
                            title = title,
                            triggerAtMillis = cal.timeInMillis,
                            level = "red",
                            source = "local"
                        )
                        store.upsertAlarm(item)
                        AlarmScheduler.scheduleAlarm(this, item)
                        KeepAliveService.refresh(this)
                        refreshUi()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            },
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE),
            true
        ).show()
    }

    private fun runSyncNow() {
        binding.btnSyncNow.isEnabled = false
        ioExecutor.execute {
            val res = AlarmSyncClient.syncFromServer(applicationContext)
            runOnUiThread {
                binding.btnSyncNow.isEnabled = true
                Toast.makeText(this, res.message, Toast.LENGTH_SHORT).show()
                KeepAliveService.refresh(this)
                refreshUi()
            }
        }
    }

    private fun showSyncConfigDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val etUrl = EditText(this).apply {
            hint = "例如：http://154.37.218.17:19190/api/alarms"
            setText(store.getSyncUrl())
        }
        val etToken = EditText(this).apply {
            hint = "Bearer Token（可选）"
            setText(store.getSyncToken())
        }
        layout.addView(etUrl)
        layout.addView(etToken)

        AlertDialog.Builder(this)
            .setTitle("配置服务器同步")
            .setView(layout)
            .setPositiveButton("保存并同步") { _, _ ->
                store.setSyncUrl(etUrl.text.toString())
                store.setSyncToken(etToken.text.toString())
                runSyncNow()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showKeepAliveSelfCheck() {
        val actions = arrayOf(
            "1. 申请忽略电池优化（必开）",
            "2. 开启精确闹钟权限（必开）",
            "3. 开启悬浮窗 / 后台弹窗权限（ColorOS 必开）",
            "4. 开启锁屏全屏通知权限（Android 14+ 必开）",
            "5. 打开系统应用详情（自启动 + 允许完全后台行为）"
        )
        AlertDialog.Builder(this)
            .setTitle("ColorOS / Android 保活一键体检")
            .setItems(actions) { _, which ->
                when (which) {
                    0 -> openBatteryOptimization()
                    1 -> openExactAlarmSetting()
                    2 -> openOverlaySetting()
                    3 -> openFullScreenIntentSetting()
                    4 -> openAppDetails()
                }
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun copyThanoxGuide() {
        val guide = """
            【Thanox 保活白名单配置 · top.yyzmiao.lifealarm】
            1. 后台启动：允许（关联启动 & 自启动全开）
            2. 后台保护 / 一键清理白名单：加入 LifeAlarm
            3. 熄屏清理：排除（不杀）
            4. 乖巧模式 / 待机桶：设为活跃 / 不限制
            5. 移出“唤醒锁限制”与“闹钟对齐限制”
            6. ColorOS 系统设置：应用管理 → 自启动开启 → 耗电管理选“允许完全后台行为” → 多任务界面上锁
        """.trimIndent()
        val cm = getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("Thanox 保活规则", guide))
        Toast.makeText(this, "已复制 Thanox 保活规则到剪贴板", Toast.LENGTH_LONG).show()
    }

    private fun requestNotificationIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }

    private fun openBatteryOptimization() {
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun openExactAlarmSetting() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } else {
            Toast.makeText(this, "当前系统默认支持精确闹钟", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openOverlaySetting() {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(intent)
    }

    private fun openFullScreenIntentSetting() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        } else {
            openAppDetails()
        }
    }

    private fun openAppDetails() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$packageName")
        }
        startActivity(intent)
    }
}
