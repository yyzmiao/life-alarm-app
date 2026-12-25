package top.yyzmiao.lifealarm.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import top.yyzmiao.lifealarm.core.AlarmScheduler
import top.yyzmiao.lifealarm.core.AlarmSyncClient
import top.yyzmiao.lifealarm.service.KeepAliveService
import java.util.concurrent.Executors

class SyncReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val appCtx = context.applicationContext
        Executors.newSingleThreadExecutor().execute {
            try {
                AlarmSyncClient.syncFromServer(appCtx)
                AlarmScheduler.schedulePeriodicSync(appCtx)
                KeepAliveService.refresh(appCtx)
            } finally {
                pending.finish()
            }
        }
    }
}
