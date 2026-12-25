package top.yyzmiao.lifealarm.core

import org.json.JSONObject

data class AlarmItem(
    val id: String,
    val title: String,
    val triggerAtMillis: Long,
    val level: String = "red",     // red | yellow | normal
    val source: String = "local",  // local | fns | snooze
    val done: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("trigger_at", triggerAtMillis)
        put("level", level)
        put("source", source)
        put("done", done)
    }

    companion object {
        fun fromJson(obj: JSONObject): AlarmItem = AlarmItem(
            id = obj.optString("id"),
            title = obj.optString("title", "强提醒"),
            triggerAtMillis = obj.optLong("trigger_at", 0L),
            level = obj.optString("level", "red"),
            source = obj.optString("source", "fns"),
            done = obj.optBoolean("done", false)
        )
    }
}
