package top.yyzmiao.lifealarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import top.yyzmiao.lifealarm.core.AlarmScheduler
import top.yyzmiao.lifealarm.core.AlarmStore
import top.yyzmiao.lifealarm.service.KeepAliveService

/**
 * 开机 / Direct Boot 解锁前 / App 覆盖升级 / 系统时间与时区变更 / 精确闹钟权限恢复
 * 全部自动重注册闹钟队列并拉起保活前景服务。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val store = AlarmStore(context)
        AlarmScheduler.rescheduleAll(context, store.getActiveAlarms())
        AlarmScheduler.schedulePeriodicSync(context, delayMs = 60_000L)
        KeepAliveService.start(context)
    }
}
