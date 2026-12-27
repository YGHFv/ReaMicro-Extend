package com.reamicro.fix.hook

import android.app.Activity
import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.reamicro.fix.cloud.local.AutoReadGoal
import com.reamicro.fix.cloud.local.CloudTaskLocalRunner
import com.reamicro.fix.cloud.local.LocalTask
import com.reamicro.fix.cloud.local.LocalTaskStore
import com.reamicro.fix.reload.ModuleResources
import com.reamicro.fix.reload.runOnModuleUiThread

/** Task settings in the host's own components; optional details stay folded inside their card. */
internal class HostLocalTaskEditor(
    context: Context,
    spec: CloudAutomationTaskSpec,
    task: LocalTask?,
    account: String,
    pawnSummary: String,
    onPawnClick: () -> Unit,
    colors: HostFormColors = HostFormColors.of(context),
) {
    val form = HostForm(context, colors)
    val body: LinearLayout get() = form.body
    var duration: EditText? = null; private set
    var randomReadDuration: HostSwitchRow? = null; private set
    var minReadDuration: EditText? = null; private set
    var maxReadDuration: EditText? = null; private set
    var drawLimit: EditText? = null; private set
    var books: EditText? = null; private set
    var readOncePerDay: HostSwitchRow? = null; private set
    var stopAtReadGoal: HostSwitchRow? = null; private set
    var readGoalMinutes: EditText? = null; private set
    var courtyardWatering: HostSwitchRow? = null; private set
    var courtyardFeeding: HostSwitchRow? = null; private set
    var courtyardRenewFlowers: HostSwitchRow? = null; private set
    var courtyardRenewFish: HostSwitchRow? = null; private set
    var merchantAutoComplete: HostSwitchRow? = null; private set
    var merchantCity: EditText? = null; private set
    var merchantPrincipal: EditText? = null; private set
    var merchantTransport: EditText? = null; private set
    var pawnSummaryView: TextView? = null; private set
    var usesRecentBooks = task?.books.isNullOrEmpty(); private set
    var blessingChoice = spec.resolveBlessingChoice(task?.blessingType); private set

    init {
        form.lead(account, when {
            spec.autoRead -> "打开阅微时上报阅读时长。"
            spec.merchant -> "打开阅微时检查行商进度，记录事件与收益。"
            spec.rewardTriggered -> "打开阅微时，确认当前账号已领取当天的轶闻奖励后自动祈愿。"
            spec.taskType == "pawn" -> "按当日期物典当换铜，跳过你锁定的期物。"
            spec.taskType == "courtyard_care" -> "打开阅微时检查庭院。浇灌与投食在北京时间 06:00 刷新，花卉和锦鲤在第七次刷新时成熟。"
            else -> "打开阅微时获取每日轶闻，可领取时自动领奖。"
        })
        if (spec.autoRead) reading(task)
        if (spec.taskType == "courtyard_care") {
            val card = form.card()
            courtyardWatering = form.switchRow(card, "浇灌花圃", "可浇灌时自动执行", task?.courtyardWateringEnabled == true)
            form.divider(card)
            courtyardFeeding = form.switchRow(card, "投食锦鲤", "可投食时自动执行", task?.courtyardFeedingEnabled == true)
            form.divider(card)
            courtyardRenewFlowers = form.switchRow(card, "卖花补种", "成熟后整批出售，铜钱足够时补种",
                task?.courtyardRenewFlowers == true)
            form.divider(card)
            courtyardRenewFish = form.switchRow(card, "卖鱼续养", "成熟后整批出售，铜钱足够时续养",
                task?.courtyardRenewFish == true)
        }
        if (spec.rewardTriggered) {
            drawLimit = form.field("每日祈愿上限", (task?.dailyDrawLimit ?: 3).toString(), "0–20 次",
                "填 0 会用完所有彩筹。填 1–20 可限制每日次数，彩筹用完即停止。", numeric = true)
        }
        if (spec.merchant) merchant(spec, task)
        else if (spec.blessingOptions.isNotEmpty()) blessing(spec)
        if (spec.taskType == "pawn") {
            pawnSummaryView = form.entryRow(form.card(), "禁当期物", pawnSummary, onPawnClick)
            form.helper("锁定的期物不会典当；一项都不锁定时，任何期物都可被典当。")
        }
        form.notice(listOfNotNull(
            "当日轶闻奖励请在北京时间零点前领取。".takeIf { spec.taskType == "yeshe_checkin" },
            "每批最多养护 7 次。开启续养后，等售价锁定再出售。".takeIf { spec.taskType == "courtyard_care" },
            "离开阅微后不会定时检查；再次打开时继续处理。".takeIf { spec.merchant },
            "保存仅更新配置；任务是否启用由列表开关控制。",
        ))
        form.finish()
    }

    private fun reading(task: LocalTask?) {
        val card = form.card()
        readOncePerDay = form.switchRow(card, "每日仅运行一次",
            "按北京时间，每个账号每天只执行一批阅读。关闭后，每次冷启动都可再次执行。", task?.hostReadOncePerDay ?: true)
        form.divider(card)
        form.helper("每日仅运行一次开启时，部分成功或结果不明都计作当天已执行。没有可读图书或首次上报被明确拒绝时可稍后重试。",
            form.disclosure(card, "阅读执行说明", "", false))
        val random = task?.randomReadDuration == true
        randomReadDuration = form.switchRow(form.card(), "随机阅读时长",
            "每批在区间内抽取一次，每本沿用同一时长；等待或重试时保留已抽取的值。", random)
        val fixedDuration = form.section(!random)
        duration = form.field("固定每本阅读时长", (task?.durationMinutes ?: 30).toString(), "1–720 分钟",
            "每本 1–720 分钟，仍受时间锁与每日上限限制。", numeric = true, parent = fixedDuration)
        val randomDuration = form.section(random)
        minReadDuration = form.field("最短阅读时长", (task?.minReadDurationMinutes ?: 30).toString(), "1–720 分钟",
            numeric = true, parent = randomDuration)
        maxReadDuration = form.field("最长阅读时长", (task?.maxReadDurationMinutes ?: 30).toString(), "1–720 分钟",
            "包含区间两端，最短不能大于最长；仍受时间锁与每日上限限制。", numeric = true, parent = randomDuration)
        randomReadDuration?.setOnCheckedChangeListener { enabled ->
            fixedDuration.visibility = if (enabled) View.GONE else View.VISIBLE
            randomDuration.visibility = if (enabled) View.VISIBLE else View.GONE
            form.clearError()
        }
        val stopAtGoal = task?.stopAtReadGoal == true
        stopAtReadGoal = form.switchRow(form.card(), "达标停止上传",
            "按北京时间统计。阅微今日累计时长达到目标后，当天停止上传。", stopAtGoal)
        val goalSection = form.section(stopAtGoal)
        readGoalMinutes = form.field("每日目标（分钟）", (task?.dailyReadGoalMinutes ?: AutoReadGoal.DEFAULT_MINUTES).toString(),
            "1–1440 分钟", numeric = true, parent = goalSection)
        stopAtReadGoal?.setOnCheckedChangeListener { enabled ->
            goalSection.visibility = if (enabled) View.VISIBLE else View.GONE
            form.clearError()
        }
        lateinit var customBooks: LinearLayout
        form.choices("阅读图书", listOf("recent" to "最近阅读", "custom" to "指定图书"),
            if (usesRecentBooks) "recent" else "custom") { choice ->
            usesRecentBooks = choice == "recent"
            customBooks.visibility = if (usesRecentBooks) View.GONE else View.VISIBLE
        }
        customBooks = form.section(!usesRecentBooks)
        books = form.field("图书清单", task?.books?.joinToString("\n") { "${it.bookId}|${it.name}" }.orEmpty(),
            "图书 ID | 书名", "每行一本；书名可省略。", multiline = true, parent = customBooks)
    }

    private fun merchant(spec: CloudAutomationTaskSpec, task: LocalTask?) {
        val automatic = task?.merchantAutoComplete == true
        val card = form.card()
        val switch = form.switchRow(card, "自动完成行商", "开启后结算已完成的行商，再按配置开启下一趟；关闭时只检查并通知。", automatic)
        merchantAutoComplete = switch
        val nextTrip = form.section(automatic, card)
        form.divider(nextTrip)
        val custom = form.disclosure(nextTrip, "下一趟行商", "设置下一趟的城池、本金与车马。",
            task?.merchantCityCode?.isNotBlank() == true || (task?.merchantPrincipal ?: 0L) > 0L ||
                (task?.merchantTransportId ?: 0L) > 0L)
        merchantCity = form.field("目的城池", task?.merchantCityCode.orEmpty(), "沿用上次城池",
            "填写城池代码。", parent = custom)
        merchantPrincipal = form.field("携带本金", task?.merchantPrincipal?.takeIf { it > 0 }?.toString().orEmpty(),
            "沿用上次本金", "单位：铜；填 0 也会沿用上次。", numeric = true, parent = custom)
        merchantTransport = form.field("行商车马", task?.merchantTransportId?.takeIf { it > 0 }?.toString().orEmpty(),
            "无车马", "填写车马 ID；留空或填 0 表示不派车马。", numeric = true, parent = custom)
        val blessings = form.section(automatic)
        blessing(spec, blessings)
        switch.setOnCheckedChangeListener { enabled ->
            val visibility = if (enabled) View.VISIBLE else View.GONE
            nextTrip.visibility = visibility
            blessings.visibility = visibility
        }
    }

    private fun blessing(spec: CloudAutomationTaskSpec, parent: LinearLayout = body) {
        form.choices(if (spec.merchant) "出发前自动祈求" else "无签时自动祈求", spec.blessingOptions.map { value ->
            value to when (value) {
                CloudTaskLocalRunner.BLESSING_LUCK -> "求运 · 轶闻"
                CloudTaskLocalRunner.BLESSING_SAFETY -> "求安 · 行商"
                CloudTaskLocalRunner.BLESSING_WEALTH -> "求财 · 行商"
                else -> "不自动祈签"
            }
        }, blessingChoice, (if (spec.merchant) "已有安签或财签直接沿用。确认今日轶闻已生成后，可将求运签换成所选行商签。"
            else "已有运签直接沿用，其他签保留。") + "查询不明或祈签结果待确认时跳过。", parent) { blessingChoice = it }
    }
}

/** Both host dialogs use a numeric vehicle ID. Only fill after an edit, never on initial load. */
internal fun bindMerchantPrincipal(
    activity: Activity,
    transport: EditText,
    principal: EditText,
    token: String,
    blankIsWalking: Boolean,
    localStore: LocalTaskStore? = null,
    onLoaded: (CloudTaskLocalRunner.MerchantOptionsFetch) -> Unit,
) {
    val identity = AccountHostRuntime.snapshot(activity)?.takeIf { it.token == token } ?: return
    var catalog: CloudTaskLocalRunner.MerchantOptionsFetch? = null
    var pendingId: Long? = null
    var amountBeforeChange = ""
    fun fillAmount() {
        val options = catalog ?: return
        val id = pendingId ?: return
        if (principal.text.toString() != amountBeforeChange) return
        val capacity = options.capacityFor(id)
        if (capacity > 0L) principal.setText(capacity.toString())
    }
    transport.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(text: Editable?) {
            val value = text?.toString()?.trim().orEmpty()
            pendingId = if (value.isEmpty() && blankIsWalking) 0L else value.toLongOrNull()
            amountBeforeChange = principal.text.toString()
            fillAmount()
        }
    })
    ModuleResources.thread {
        val options = runCatching {
            if (localStore == null) CloudTaskLocalRunner.fetchMerchantOptions(token)
            else localStore.requestAccountData(identity.accountId.toString(),
                isCurrent = { AccountHostRuntime.isCurrent(identity, activity) }) {
                CloudTaskLocalRunner.fetchMerchantOptions(token)
            }
        }.getOrNull() ?: return@thread
        activity.runOnModuleUiThread {
            if (transport.isAttachedToWindow && AccountHostRuntime.isCurrent(identity, activity)) {
                catalog = options
                onLoaded(options)
                fillAmount()
            }
        }
    }.start()
}
