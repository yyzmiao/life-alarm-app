package top.yyzmiao.lifealarm.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import org.json.JSONArray

/**
 * 使用 Device Protected Storage 存储闹钟队列与同步配置，
 * 保证重启未输入锁屏密码前（Direct Boot / LOCKED_BOOT_COMPLETED）即可正常读取并注册闹钟。
 */
class AlarmStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val storageCtx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.createDeviceProtectedStorageContext()
        } else {
            context
        }
        storageCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getAllAlarms(): List<AlarmItem> {
        val raw = prefs.getString(KEY_ALARMS, "[]") ?: "[]"
        val arr = JSONArray(raw)
        val out = mutableListOf<AlarmItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val item = AlarmItem.fromJson(obj)
            if (item.id.isNotBlank() && item.triggerAtMillis > 0L) {
                out.add(item)
            }
        }
        return out.sortedBy { it.triggerAtMillis }
    }

    fun getActiveAlarms(now: Long = System.currentTimeMillis()): List<AlarmItem> {
        return getAllAlarms().filter { !it.done && it.triggerAtMillis > now - 60_000L }
    }

    fun getAlarmById(id: String): AlarmItem? = getAllAlarms().firstOrNull { it.id == id }

    fun saveAllAlarms(items: List<AlarmItem>) {
        val arr = JSONArray()
        items.sortedBy { it.triggerAtMillis }.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_ALARMS, arr.toString()).apply()
    }

    fun upsertAlarm(item: AlarmItem) {
        val current = getAllAlarms().filterNot { it.id == item.id }.toMutableList()
        current.add(item)
        saveAllAlarms(current)
    }

    fun markDone(id: String) {
        val updated = getAllAlarms().map {
            if (it.id == id) it.copy(done = true) else it
        }
        saveAllAlarms(updated)
    }

    fun deleteAlarm(id: String) {
        saveAllAlarms(getAllAlarms().filterNot { it.id == id })
    }

    /**
     * 合并远端同步下来的闹钟：保留本地手动添加的 local/snooze 闹钟及本地已点完成的 id。
     */
    fun mergeRemoteAlarms(remote: List<AlarmItem>) {
        val local = getAllAlarms()
        val doneIds = local.filter { it.done }.map { it.id }.toSet()
        val keepLocal = local.filter { it.source == "local" || it.source == "snooze" }
        val mergedRemote = remote.map { it.copy(done = it.done || it.id in doneIds) }
        saveAllAlarms(keepLocal + mergedRemote)
        setLastSyncAt(System.currentTimeMillis())
    }

    fun getSyncUrl(): String = prefs.getString(KEY_SYNC_URL, "") ?: ""
    fun setSyncUrl(url: String) = prefs.edit().putString(KEY_SYNC_URL, url.trim()).apply()

    fun getSyncToken(): String = prefs.getString(KEY_SYNC_TOKEN, "") ?: ""
    fun setSyncToken(token: String) = prefs.edit().putString(KEY_SYNC_TOKEN, token.trim()).apply()

    fun getLastSyncAt(): Long = prefs.getLong(KEY_LAST_SYNC, 0L)
    fun setLastSyncAt(ts: Long) = prefs.edit().putLong(KEY_LAST_SYNC, ts).apply()

    fun getLastSyncStatus(): String = prefs.getString(KEY_LAST_SYNC_STATUS, "未配置同步地址（离线闹钟可用）") ?: ""
    fun setLastSyncStatus(msg: String) = prefs.edit().putString(KEY_LAST_SYNC_STATUS, msg).apply()

    companion object {
        private const val PREFS_NAME = "lifealarm_dps_prefs"
        private const val KEY_ALARMS = "alarms_json"
        private const val KEY_SYNC_URL = "sync_url"
        private const val KEY_SYNC_TOKEN = "sync_token"
        private const val KEY_LAST_SYNC = "last_sync_at"
        private const val KEY_LAST_SYNC_STATUS = "last_sync_status"
    }
}
