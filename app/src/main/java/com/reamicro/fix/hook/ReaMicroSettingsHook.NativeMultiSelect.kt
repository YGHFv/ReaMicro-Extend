package com.reamicro.fix.hook

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.widget.TextView
import com.reamicro.fix.cloud.local.CloudTaskLocalRunner
import com.reamicro.fix.cloud.local.LocalTaskBook
import com.reamicro.fix.cloud.local.LocalTaskStore
import com.reamicro.fix.cloud.local.RECENT_BOOK_COUNT
import com.reamicro.fix.hook.ReaMicroSettingsHook.SettingsDialogColors
import com.reamicro.fix.reload.ModuleResources
import com.reamicro.fix.reload.TaskCancellation
import com.reamicro.fix.reload.runOnModuleUiThread
import com.reamicro.fix.ui.MultiSelectOption
import com.reamicro.fix.ui.ReadingBookChoices
import com.reamicro.fix.ui.choiceIds
import com.reamicro.fix.ui.choiceLabel

internal class HostReadingBookEntry(
    private val hook: ReaMicroSettingsHook,
    private val activity: Activity,
    private val credential: AccountCompletionController.CurrentCloudCredential,
    initial: List<LocalTaskBook>,
) {
    var books = initial
        private set

    private fun summary(): String = when (books.size) {
        0 -> "每次读最近看过的 1 本"
        1 -> books.first().choiceLabel()
        else -> "已选 ${books.size} 本 · ${books.take(2).joinToString("、") { it.choiceLabel() }}"
    }

    fun attach(form: HostForm) {
        lateinit var value: TextView
        value = form.entryRow(form.card(), "选择图书", summary()) {
            val identity = AccountHostRuntime.snapshot(activity)
            if (identity == null || identity.accountId.toString() != credential.accountId || identity.token != credential.token) {
                hook.showToast("账号已切换，请重新打开任务配置")
                return@entryRow
            }
            var choices = ReadingBookChoices(emptyList(), books)
            hook.showNativeMultiSelectDialog(
                activity, "选择图书", "可从最近读过的 $RECENT_BOOK_COUNT 本中多选，每次最多读 10 本。清空后跟随最近阅读。",
                choices.options, books.choiceIds(), books = true,
                isCurrent = { value.isAttachedToWindow && AccountHostRuntime.isCurrent(identity, activity) },
                refreshLabel = "重新加载",
                refresh = {
                    val store = LocalTaskStore { activity.applicationContext }
                    store.requestAccountData(credential.accountId, isCurrent = { AccountHostRuntime.isCurrent(identity, activity) }) {
                        CloudTaskLocalRunner.fetchRecentBooks(identity.token)
                    }
                },
                update = { recent ->
                    choices = ReadingBookChoices(recent, books)
                    choices.options
                },
            ) { confirmed ->
                books = choices.selected(confirmed)
                value.text = summary()
            }
        }
    }
}

internal fun <T> ReaMicroSettingsHook.showNativeMultiSelectDialog(
    activity: Activity,
    title: String,
    hint: String,
    options: List<MultiSelectOption>,
    selected: Set<String>,
    refresh: () -> List<T>,
    refreshLabel: String,
    update: (List<T>) -> List<MultiSelectOption>,
    books: Boolean = false,
    isCurrent: () -> Boolean = { true },
    onConfirm: (Set<String>) -> Unit,
): Dialog {
    val dialog = settingsDialog(activity)
    val cancellation = TaskCancellation()
    dialog.setOnCancelListener { cancellation.cancel() }
    dialog.setOnDismissListener { cancellation.cancel() }
    val colors = SettingsDialogColors(activity)
    val card = settingsDialogCard(activity, colors)
    card.addView(settingsDialogTitle(activity, title, colors))
    val locks = HostLockList(activity, hint, selected, books = books)
    locks.show(options)
    fun acceptsUpdates(): Boolean {
        if (!HostSettingsDialogs.acceptsUpdates(dialog)) return false
        if (isCurrent()) return true
        dialog.dismiss()
        showToast("账号已切换，请重新打开任务配置")
        return false
    }
    locks.accepting = ::acceptsUpdates
    lateinit var refreshButton: TextView
    fun refreshList() {
        if (!refreshButton.isEnabled || !acceptsUpdates()) return
        refreshButton.isEnabled = false
        refreshButton.alpha = BUSY_ALPHA
        refreshButton.text = "正在读取…"
        ModuleResources.thread(Runnable {
            val result = runCatching { cancellation.run(refresh) }
            activity.runOnModuleUiThread {
                if (!acceptsUpdates()) return@runOnModuleUiThread
                refreshButton.isEnabled = true
                refreshButton.alpha = 1f
                refreshButton.text = refreshLabel
                result.onSuccess { items ->
                    val updated = update(items)
                    locks.show(updated)
                    if (!books) showToast("清单已更新，共 ${updated.size} 项")
                    else if (items.isEmpty()) refreshButton.text = "暂无最近阅读记录，重新加载"
                    else refreshButton.visibility = View.GONE
                }.onFailure {
                    if (books) refreshButton.text = "读取最近阅读记录失败，重新加载"
                    else showToast(it.message ?: "刷新清单失败")
                }
            }
        }, "ReaMicroTaskOptions").start()
    }
    refreshButton = locks.action(refreshLabel, refreshLabel, ::refreshList)
    if (books) locks.action("清空选择", "清空选择，跟随最近阅读", locks::clearSelection)
    card.addView(locks.body)
    HostSettingsDialogs.setActions(dialog, listOf(
        HostSettingsDialogs.Action("取消", nativeButton = true) { dialog.cancel() },
        HostSettingsDialogs.Action("完成", nativeButton = true) {
            if (!acceptsUpdates()) return@Action
            onConfirm(locks.selection)
            dialog.dismiss()
        },
    ))
    showSettingsDialog(dialog, HostFormScroll(activity, card), activity, dismissOnThemeChange = true)
    if (books) refreshList()
    return dialog
}

private const val BUSY_ALPHA = .5f
