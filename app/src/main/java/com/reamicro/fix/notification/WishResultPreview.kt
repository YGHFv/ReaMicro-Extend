package com.reamicro.fix.notification

import android.content.Context
import android.content.SharedPreferences
import com.reamicro.fix.cloud.local.CloudTaskLocalRunner
import com.reamicro.fix.cloud.local.LocalTaskStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.json.JSONObject

internal data class WishResultPreview(
    val title: String,
    val text: String,
    val itemsJson: String,
    val accountId: String = "",
    val accountLabel: String = "",
    val result: String = "success",
) {
    val subText: String get() = if (accountLabel.isBlank()) "自动任务" else "自动任务 · $accountLabel"
    val displayItems: String get() = if (result == "success") itemsJson else ""

    companion object {
        const val TASK_TYPE = "yeshe_draw_card"
        val terminalResults = setOf("success", "failed", "paused")
        val example = WishResultPreview(
            "示例 · 自动祈愿", "檀香 x1", """[{"name":"檀香","quality":"GREEN","count":1}]""", accountLabel = "示例",
        )
    }
}

internal data class LocalWishResult(val at: Long, val preview: WishResultPreview)

internal fun selectWishResultPreview(
    notifications: List<NotificationRecord>,
    localHistory: (accountId: String?) -> List<LocalWishResult>,
): WishResultPreview {
    val posted = notifications.asSequence().filter {
        val expectedTitle = if (it.result == "success") "自动祈愿" else "自动祈愿异常"
        it.delivered && it.result in WishResultPreview.terminalResults && it.at > 0 && it.text.isNotBlank() &&
            (it.taskType == WishResultPreview.TASK_TYPE || (it.taskType.isEmpty() && it.title.substringAfterLast(" · ") == expectedTitle))
    }.maxByOrNull { it.at }
    if (posted == null) return localHistory(null).maxByOrNull { it.at }?.preview ?: WishResultPreview.example

    val isLocal = posted.messageId.startsWith("local_") || posted.messageId.startsWith("ksu_")
    val legacyLabel = if (isLocal) posted.title.substringBeforeLast(" · ", missingDelimiterValue = "") else ""
    val account = posted.accountId.ifBlank { legacyLabel.substringAfterLast(" · ") }
    // Legacy notifications lost the reward array. Use only a unique, contemporaneous result from the same account.
    val match = if (isLocal && account.isNotBlank() && posted.itemsJson.isBlank() && posted.result == "success") localHistory(account).singleOrNull {
        it.preview.result == posted.result && it.preview.accountId == account && it.preview.text == posted.text &&
            it.at in (posted.at - 60_000L)..posted.at
    } else null
    return WishResultPreview(
        posted.title, posted.text, posted.itemsJson.ifBlank { match?.preview?.itemsJson.orEmpty() },
        posted.accountId.ifBlank { match?.preview?.accountId.orEmpty() }, posted.accountLabel.ifBlank { legacyLabel }, posted.result,
    )
}

internal fun loadWishResultPreview(context: Context): WishResultPreview {
    val notifications = runCatching { NotificationRecordStore { context }.list() }.getOrDefault(emptyList())
    return selectWishResultPreview(notifications) { accountId ->
        val store = LocalTaskStore { context }
        val accounts = if (accountId != null) listOf(accountId) else store.accountIds()
        accounts.flatMap { account ->
            val records = store.records(account).filter {
                it.taskType == WishResultPreview.TASK_TYPE && it.result in WishResultPreview.terminalResults &&
                    it.at > 0 && it.message.isNotBlank()
            }
            if (records.isEmpty()) return@flatMap emptyList()
            val label = store.accountLabel(account)
            records.map { record ->
                val items = if (record.detail.isBlank()) "" else runCatching {
                    JSONObject(record.detail).optJSONArray(CloudTaskLocalRunner.KEY_REWARD_ITEMS)?.toString().orEmpty()
                }.getOrDefault("")
                val taskTitle = if (record.result == "success") "自动祈愿" else "自动祈愿异常"
                val title = taskNotificationTitle(taskTitle, account, label)
                LocalWishResult(record.at, WishResultPreview(title, record.message, items, account, label, record.result))
            }
        }
    }
}

internal fun observeWishResultPreview(context: Context): Flow<WishResultPreview> = callbackFlow {
    val preferences = listOf(NotificationRecordStore.PREFS_NAME, LocalTaskStore.PREFS_NAME).map {
        context.getSharedPreferences(it, Context.MODE_PRIVATE)
    }
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(Unit) }
    preferences.forEach { it.registerOnSharedPreferenceChangeListener(listener) }
    trySend(Unit)
    awaitClose { preferences.forEach { it.unregisterOnSharedPreferenceChangeListener(listener) } }
}.conflate().map { loadWishResultPreview(context) }.distinctUntilChanged().flowOn(Dispatchers.IO)
