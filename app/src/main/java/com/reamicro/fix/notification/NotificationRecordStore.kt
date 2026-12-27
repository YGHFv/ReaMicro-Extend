package com.reamicro.fix.notification

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class NotificationRecord(
    val at: Long,
    val title: String,
    val text: String,
    val result: String,
    val source: String,
    val delivered: Boolean,
    val detail: String = "",
    val messageId: String = "",
    val taskType: String = "",
    val itemsJson: String = "",
    val accountId: String = "",
    val accountLabel: String = "",
)

class NotificationRecordStore(private val contextProvider: () -> Context?) {

    fun append(record: NotificationRecord) = synchronized(LOCK) {
        val prefs = prefs() ?: return@synchronized
        runCatching {
            val array = JSONArray(prefs.getString(KEY_RECORDS, null) ?: "[]")
            val existing = if (record.messageId.isBlank()) -1 else (0 until array.length()).firstOrNull {
                array.optJSONObject(it)?.optString("messageId") == record.messageId
            } ?: -1
            if (existing >= 0) array.put(existing, record.toJson()) else array.put(record.toJson())
            prefs.edit().putString(KEY_RECORDS, trimNotificationRecords(array).toString()).commit()
        }
    }

    fun list(): List<NotificationRecord> {
        val raw = prefs()?.getString(KEY_RECORDS, null) ?: return emptyList()
        return runCatching { parseNotificationRecords(raw) }.getOrDefault(emptyList())
    }

    fun delete(targets: Collection<NotificationRecord>): Int = synchronized(LOCK) {
        if (targets.isEmpty()) return@synchronized 0
        val prefs = prefs() ?: return@synchronized 0
        val raw = prefs.getString(KEY_RECORDS, null) ?: return@synchronized 0
        runCatching {
            val array = JSONArray(raw)
            val remainingToRemove = mutableMapOf<NotificationRecord, Int>()
            targets.forEach { record ->
                remainingToRemove[record] = (remainingToRemove[record] ?: 0) + 1
            }
            val kept = JSONArray()
            var removed = 0
            for (index in 0 until array.length()) {
                val obj = array.optJSONObject(index) ?: continue
                val parsed = parseNotificationRecord(obj)
                val pending = remainingToRemove[parsed] ?: 0
                if (pending > 0) {
                    if (pending == 1) remainingToRemove.remove(parsed) else remainingToRemove[parsed] = pending - 1
                    removed++
                } else {
                    kept.put(obj)
                }
            }
            if (removed > 0) {
                val editor = prefs.edit()
                if (kept.length() == 0) editor.remove(KEY_RECORDS)
                else editor.putString(KEY_RECORDS, kept.toString())
                editor.commit()
            }
            removed
        }.getOrDefault(0)
    }

    private fun prefs(): SharedPreferences? =
        contextProvider()?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        private val LOCK = Any()
        const val PREFS_NAME = "reamicro_notification_records"
        private const val KEY_RECORDS = "records"

        internal const val MAX_RECORDS = 100
    }
}

internal fun trimNotificationRecords(array: JSONArray): JSONArray {
    val trimmed = JSONArray()
    val start = (array.length() - NotificationRecordStore.MAX_RECORDS).coerceAtLeast(0)
    for (index in start until array.length()) {
        array.opt(index)?.let(trimmed::put)
    }
    return trimmed
}

internal fun parseNotificationRecords(raw: String): List<NotificationRecord> =
    runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(::parseNotificationRecord)
        }.sortedByDescending { it.at }
    }.getOrDefault(emptyList())

private fun parseNotificationRecord(json: JSONObject): NotificationRecord = NotificationRecord(
    at = json.optLong("at", 0L),
    title = json.optString("title"),
    text = if (notificationTaskType(json.optString("taskType"), json.optString("title")) == "traveling_merchant")
        merchantNotificationText(json.optString("text"))
        else json.optString("text"),
    result = json.optString("result"),
    source = json.optString("source"),
    delivered = json.optBoolean("delivered", false),
    detail = json.optString("detail"),
    messageId = json.optString("messageId"),
    taskType = json.optString("taskType"),
    itemsJson = json.optString("items"),
    accountId = json.optString("accountId"),
    accountLabel = json.optString("accountLabel"),
)

private fun NotificationRecord.toJson(): JSONObject = JSONObject()
    .put("at", at)
    .put("messageId", messageId)
    .put("title", title)
    .put("text", text)
    .put("result", result)
    .put("source", source)
    .put("delivered", delivered)
    .put("detail", detail)
    .apply {
        if (taskType.isNotEmpty()) put("taskType", taskType)
        if (itemsJson.isNotEmpty()) put("items", itemsJson)
        if (accountId.isNotEmpty()) put("accountId", accountId)
        if (accountLabel.isNotEmpty()) put("accountLabel", accountLabel)
    }
