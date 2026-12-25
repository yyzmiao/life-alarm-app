package top.yyzmiao.lifealarm.core

import android.content.Context
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

object AlarmSyncClient {

    data class SyncResult(val ok: Boolean, val count: Int, val message: String)

    fun syncFromServer(context: Context): SyncResult {
        val store = AlarmStore(context)
        val baseUrl = store.getSyncUrl()
        if (baseUrl.isBlank()) {
            val msg = "未配置同步地址（离线闹钟正常生效）"
            store.setLastSyncStatus(msg)
            return SyncResult(false, 0, msg)
        }

        val token = store.getSyncToken()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(baseUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 10000
                if (token.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val msg = "同步失败 HTTP $code"
                store.setLastSyncStatus(msg)
                return SyncResult(false, 0, msg)
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use {
                it.readText()
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("alarms")
            val remote = mutableListOf<AlarmItem>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val item = AlarmItem.fromJson(obj)
                    if (item.id.isNotBlank() && item.triggerAtMillis > 0L) {
                        remote.add(item)
                    }
                }
            }
            store.mergeRemoteAlarms(remote)
            AlarmScheduler.rescheduleAll(context, store.getActiveAlarms())
            val msg = "同步成功：拉取 ${remote.size} 条远端提醒"
            store.setLastSyncStatus(msg)
            SyncResult(true, remote.size, msg)
        } catch (e: Exception) {
            val msg = "同步异常：${e.message ?: e.javaClass.simpleName}"
            store.setLastSyncStatus(msg)
            SyncResult(false, 0, msg)
        } finally {
            conn?.disconnect()
        }
    }
}
