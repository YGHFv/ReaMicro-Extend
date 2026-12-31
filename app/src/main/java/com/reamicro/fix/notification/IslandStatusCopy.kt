package com.reamicro.fix.notification

import com.reamicro.fix.cloud.local.CourtyardCare
import com.reamicro.fix.cloud.local.TaskRetryNotice

/**
 * Super Island summary & expanded-card copy rules grounded in Xiaomi HyperOS 3 template budgets
 * (`templates.pdf`, `MIUISystemUIPlugin` `iconTextInfo` `maxEms=12` / single-line `content | subContent`,
 * and `Clock 18.33.0` progress actions) plus real ReaMicro runtime notification payloads.
 */
internal object IslandStatusCopy {
    const val HEX_PRIMARY = "#006EFF"
    const val HEX_TERTIARY = "#6C5CD6"
    const val HEX_SUCCESS = "#1A9862"
    const val HEX_REWARD = "#D97706"
    const val HEX_PAUSED = "#D47614"
    const val HEX_ERROR = "#D93025"
    const val HEX_BOOKSHELF = "#0E9AA7"
    const val HEX_SLATE = "#64748B"
    const val HEX_MERCHANT_LOSS = "#5B6B82"

    internal data class TaskResultPresentation(
        val content: String,
        val subContent: String,
        val shortText: String,
        val hint: LiveNotificationRenderer.IslandHintSummary,
        val accentHex: String,
        val merchantJourney: MerchantJourney? = null,
    )

    internal enum class MerchantJourney { ACTIVE, UNCONFIRMED }

    internal data class BatchBookStep(
        val bookProgress: String,
        val childBook: String,
        val childStage: String,
    )

    private data class CourtyardSegment(
        val kind: String,
        val mutated: Boolean,
        val unconfirmed: Boolean,
        val count: String?,
        val plantIndices: List<String>,
        val species: String?,
    ) {
        fun label(compact: Boolean = false): String = when {
            unconfirmed -> "${kind}待确认"
            mutated && plantIndices.size > 1 -> "${kind}${plantIndices.size}棵变异"
            mutated && plantIndices.size == 1 -> "${kind}第${plantIndices.single()}棵变异"
            mutated && kind == CourtyardCare.FEED_KOI -> "${kind}变异"
            mutated -> "${kind}发生变异"
            species != null -> {
                val clean = species.replace(" ×", "×")
                when {
                    kind == CourtyardCare.FEED_KOI && (compact || clean.startsWith("锦鲤")) -> "投食$clean"
                    compact && kind == CourtyardCare.WATER_FLOWERS -> "浇灌$clean"
                    else -> "$kind · $clean"
                }
            }
            else -> "${kind}完成"
        }
    }

    private enum class AccessIssue { AUTH, RATE_LIMIT }

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val ACCOUNT_UID_TITLE_REGEX = Regex("^(.+?)\\s*·\\s*(\\d+)\\s*·\\s*(.+)$")
    private val CHAPTER_COUNT_REGEX = Regex("(?:下载|重试)?(?:新增)?章节\\s*(\\d+)\\s*/\\s*(\\d+)")
    private val BATCH_BOOK_STEP_REGEX = Regex("^(\\d+\\s*/\\s*\\d+)\\s*本\\s*·\\s*(.+?)\\s*·\\s*(.+)$")
    private val CHECKED_BOOKS_REGEX = Regex("已(?:检查|查)\\s*(\\d+\\s*/\\s*\\d+)\\s*本")
    private val BATCH_UPDATING_NEW_REGEX = Regex("正在更新\\s*(\\d+)\\s*本新章节[（(]\\s*(\\d+\\s*/\\s*\\d+)\\s*章[）)]")
    private val UPDATED_CHAPTERS_REGEX = Regex("已更新\\s*(\\d+)\\s*章")
    private val RETRIED_CHAPTERS_REGEX = Regex("已重试\\s*(\\d+)\\s*章")
    private val SAVED_CHAPTERS_REGEX = Regex("(?:已保存|保存)\\s*(\\d+)\\s*章")
    private val PENDING_CHAPTERS_REGEX = Regex("剩余\\s*(\\d+)\\s*章待下载")
    private val FAILED_CHAPTERS_REGEX = Regex("(?:失败\\s*(\\d+)\\s*章|(\\d+)\\s*章失败)")
    private val RETRY_WAIT_SECONDS_REGEX = Regex("等待\\s*(\\d+)\\s*秒")
    private val CHAPTER_UPDATE_STATUS_REGEX = Regex(
        "^(?:准备更新|检查新增章节|下载新增章节|已是最新章节|章节已是最新|更新已暂停|更新已取消)|" +
            "已更新\\s*\\d+\\s*章|已重试\\s*\\d+\\s*章|仍有\\s*\\d+\\s*章失败|剩余\\s*\\d+\\s*章待下载",
    )

    private val BOOKSHELF_ADDED_REGEX = Regex("新增\\s*(\\d+)\\s*章")
    private val BOOKSHELF_UPDATED_BOOKS_REGEX = Regex("(\\d+)\\s*本新增")
    private val BOOKSHELF_RECOVERED_REGEX = Regex("补回\\s*(\\d+)\\s*章")
    private val BOOKSHELF_CHECKED_REGEX = Regex("已检查\\s*([\\d/]+)\\s*本")
    private val BOOKSHELF_UNFINISHED_REGEX = Regex("(\\d+)\\s*本未完成")
    private val BOOK_DELTA_TOKEN_REGEX = Regex("(.+?\\+\\d+章)(?:\\s*[，,]\\s*|$)")

    private val MERCHANT_SIGNED_DELTA_REGEX = Regex("(收益\\s*\\+(\\d+)|亏损\\s*(-\\d+))")
    private val MERCHANT_PROFIT_REGEX = Regex("(?:收益\\s*\\+\\d+|亏损\\s*-?\\d+)")
    private val MERCHANT_MATERIAL_REGEX = Regex("""[×xX]\s*\d+""")
    private val MERCHANT_RENTAL_REGEX = Regex("""租借「[^」]+」剩余 \d+ 次|租借次数已耗尽，(?:下一趟)?改用[^，；]+""")
    private val MERCHANT_END_TIME_REGEX = Regex("结束时间\\s*([^，,；;（(]+)")
    private val MERCHANT_FAILURE_PAREN_REGEX = Regex("^(.+?)\\s*·\\s*(?:收益|亏损)[^（(]*[（(]([^）)]+)[）)]$")
    private val HTTP_STATUS_REGEX = Regex("""(?:HTTP(?:/\d+(?:\.\d+)?)?|状态码|错误码|code)\s*[:：=]?\s*(\d{3})(?!\d)""", RegexOption.IGNORE_CASE)
    private val CHECKIN_UNLOCK_TIME_REGEX = Regex("(\\d{1,2}:\\d{2})\\s*解锁")
    private val READ_MINUTES_REGEX = Regex("(\\d+)\\s*分钟")
    private val READ_RANDOM_PREFIX_REGEX = Regex("^随机每本\\s*\\d+\\s*分钟[；;]\\s*")
    private val PAWN_PROP_REGEX = Regex("典当「([^」]+)」\\s*(\\d+)\\s*件")
    private val PAWN_COIN_REGEX = Regex("铜钱\\s*(\\d+)\\s*文")
    private val COURTYARD_COUNT_REGEX = Regex("(\\d+/7)\\s*次")
    // A semicolon before 第N棵 separates mutations within one watering result.
    private val COURTYARD_RESULT_SEPARATOR = Regex("[；;](?!\\s*第\\d+棵[：:])")
    private val COURTYARD_UNCONFIRMED = Regex("未确认|无法确认|待确认")
    private val COURTYARD_PLANT_INDEX_REGEX = Regex("第(\\d+)棵")
    private val COURTYARD_MUTATION_REGEX = Regex("(?:第\\d+棵[：:])?\\s*([^：:（(→；;]+?)\\s*→\\s*([^，,）)；;]+)")
    private val COURTYARD_SPECIES_REGEX = Regex("未变异[（(](.+?)(?:[，,]\\s*\\d+/7\\s*次)?[）)]")
    private val CLOCK_TIME_REGEX = Regex("(\\d{1,2}:\\d{2})")

    /** Hides the middle numeric account ID so both account name and task fit the card title. */
    fun compactTaskIslandTitle(rawTitle: String, taskType: String = ""): String {
        val cleaned = rawTitle.replace(WHITESPACE_REGEX, " ").trim()
        if (cleaned.isEmpty()) {
            return if (taskType.isNotBlank()) LiveNotificationRenderer.taskIslandLeftLabel(taskType) else "自动任务"
        }
        val match = ACCOUNT_UID_TITLE_REGEX.matchEntire(cleaned) ?: return cleaned
        val accountName = match.groupValues[1].trim()
        val uid = match.groupValues[2].trim()
        val taskTitle = match.groupValues[3].trim()
        return if (accountName.isNotEmpty() && accountName != uid) "$accountName · $taskTitle" else cleaned
    }

    fun taskProgressContent(phase: String, taskType: String = ""): String =
        if (phase == "waking") {
            when (taskType) {
                "traveling_merchant" -> "正在唤醒网络，准备核对行商"
                "courtyard_care" -> "正在唤醒网络，准备检查庭院"
                "yeshe_checkin" -> "正在唤醒网络，准备查看轶闻"
                "yeshe_draw_card" -> "正在唤醒网络，准备自动祈愿"
                "cloud_auto_read" -> "正在唤醒网络，准备同步阅读"
                "pawn" -> "正在唤醒网络，准备核对期物"
                else -> "已启动，准备运行中"
            }
        } else {
            when (taskType) {
                "traveling_merchant" -> "正在核对行程与结算状态"
                "courtyard_care" -> "正在检查庭院锦鲤与花草"
                "yeshe_checkin" -> "正在获取今日轶闻与奖励信息"
                "yeshe_draw_card" -> "正在查询彩筹并自动祈愿"
                "cloud_auto_read" -> "正在同步阅读记录并上报时长"
                "pawn" -> "正在核对当日期物并自动典当"
                else -> "正在执行自动化任务"
            }
        }

    fun taskProgressBarTitle(phase: String, taskType: String, progress: Int): String {
        if (phase == "waking") return "准备运行 · $progress%"
        val stage = when (taskType) {
            "traveling_merchant" -> "行程处理"
            "courtyard_care" -> "庭院养护"
            "yeshe_checkin" -> "轶闻领奖"
            "yeshe_draw_card" -> "自动祈愿"
            "cloud_auto_read" -> "上报时长"
            "pawn" -> "期物典当"
            else -> "正在执行"
        }
        return "$stage · $progress%"
    }

    fun presentTaskResult(
        taskType: String,
        result: String,
        rawText: String,
        itemsJson: String = "",
    ): TaskResultPresentation {
        val retry = TaskRetryNotice.from(rawText)
        val body = rawText.removePrefix(retry?.prefix.orEmpty())
        val normalized = notificationResult(taskType, result.trim().lowercase(), body)
        val text = if (taskType == "traveling_merchant") merchantNotificationText(body) else body
        val compact = text.replace(WHITESPACE_REGEX, " ").trim()
        val summary = taskResultSummary(taskType, normalized, compact, itemsJson)
        if (retry == null) return summary
        val title = if (retry.stopped) "${retry.title}已达上限" else retry.title
        val tag = if (retry.stopped) "已停止重试" else summary.shortText
        return summary.copy(
            content = retry.prefix + compact,
            subContent = if (retry.stopped) "已停止重试" else summary.subContent,
            shortText = retry.shortText,
            hint = LiveNotificationRenderer.IslandHintSummary(title, tag, summary.accentHex),
        )
    }

    private fun taskResultSummary(
        taskType: String, normalized: String, compact: String, itemsJson: String,
    ): TaskResultPresentation {
        if (taskType == CourtyardCare.TASK_TYPE && CourtyardCare.hasSale(compact)) {
            return presentCourtyardSale(compact, normalized)
        }
        if (taskType == WishResultPreview.TASK_TYPE && normalized in setOf("failed", "paused")) {
            val partial = listOf("；本次已祈愿 ", "；已获得：").firstOrNull(compact::contains)
            if (partial != null) {
                val cause = compact.substringBefore(partial)
                val completed = compact.substringAfter(partial)
                val state = if (normalized == "paused") presentPausedTask(cause) else presentFailedTask(cause)
                val note = if (partial.startsWith("；本次")) "已祈愿 $completed" else "已获得：$completed"
                return state.copy(content = cause, subContent = note, shortText = if (normalized == "paused") state.shortText else "部分完成",
                    hint = LiveNotificationRenderer.IslandHintSummary("部分祈愿已完成", if (normalized == "paused") "已暂停" else "已中断", state.accentHex))
            }
        }
        if (normalized == "failed") return presentFailedTask(compact)
        if (normalized == "paused") return presentPausedTask(compact)
        return when (taskType) {
            "traveling_merchant" -> presentMerchantSuccess(compact)
            "courtyard_care" -> presentCourtyardSuccess(compact)
            "yeshe_checkin" -> presentCheckinSuccess(compact, itemsJson)
            "yeshe_draw_card" -> presentDrawSuccess(compact, itemsJson)
            "cloud_auto_read" -> presentAutoReadSuccess(compact)
            "pawn" -> presentPawnSuccess(compact)
            else -> presentGenericTaskSuccess(compact, itemsJson)
        }
    }

    private fun accessIssue(message: String): AccessIssue? {
        val code = HTTP_STATUS_REGEX.find(message)?.groupValues?.get(1) ?: message.trim()
        return when (code) {
            "401", "403" -> AccessIssue.AUTH
            "429" -> AccessIssue.RATE_LIMIT
            else -> when {
                message.contains("限流") -> AccessIssue.RATE_LIMIT
                message.contains("凭据") || message.contains("登录") || message.contains("认证") -> AccessIssue.AUTH
                else -> null
            }
        }
    }

    private fun presentFailedTask(compact: String): TaskResultPresentation {
        val shortText = when {
            compact.contains("待确认") -> "待确认"
            else -> "执行异常"
        }
        val body = MERCHANT_FAILURE_PAREN_REGEX.matchEntire(compact)?.let {
            "${it.groupValues[1].trim()} · ${it.groupValues[2].trim()}"
        } ?: compact.ifBlank { "执行出错，请查看详情" }
        val issue = accessIssue(compact)
        val hint = when {
            compact.contains("待确认") ->
                LiveNotificationRenderer.IslandHintSummary("结果待重新确认", "待确认", HEX_ERROR)
            issue == AccessIssue.AUTH ->
                LiveNotificationRenderer.IslandHintSummary("登录凭据异常", "需更新", HEX_ERROR)
            issue == AccessIssue.RATE_LIMIT ->
                LiveNotificationRenderer.IslandHintSummary("接口请求受限", "需稍候", HEX_ERROR)
            compact.contains("超时") || compact.contains("timeout", ignoreCase = true) ||
                compact.contains("网络") || compact.contains("连接") ->
                LiveNotificationRenderer.IslandHintSummary("网络连接异常", "需重试", HEX_ERROR)
            compact.contains("本次已祈愿") || compact.contains("获得铜钱") ->
                LiveNotificationRenderer.IslandHintSummary("部分步骤已完成", "已中断", HEX_ERROR)
            else -> LiveNotificationRenderer.IslandHintSummary("任务执行异常", "需检查", HEX_ERROR)
        }
        return TaskResultPresentation(body, "", shortText, hint, HEX_ERROR)
    }

    private fun presentPausedTask(compact: String): TaskResultPresentation {
        val (shortText, hint) = when (accessIssue(compact)) {
            AccessIssue.RATE_LIMIT -> "已限流" to LiveNotificationRenderer.IslandHintSummary("触发接口限流", "已暂停", HEX_PAUSED)
            AccessIssue.AUTH -> "需登录" to LiveNotificationRenderer.IslandHintSummary("登录凭据需更新", "需登录", HEX_PAUSED)
            null -> "任务暂停" to LiveNotificationRenderer.IslandHintSummary("任务已暂停", "已暂停", HEX_PAUSED)
        }
        return TaskResultPresentation(
            content = compact.ifBlank { "任务已暂停，可稍后继续" },
            subContent = "",
            shortText = shortText,
            hint = hint,
            accentHex = HEX_PAUSED,
        )
    }

    private fun presentMerchantSuccess(compact: String): TaskResultPresentation {
        val event = compact.substringBefore(" · ", missingDelimiterValue = "").trim()
            .takeIf {
                it.isNotEmpty() && !it.contains("收益") && !it.contains("亏损") &&
                    it != "行商" && !it.contains("当前没有")
            }
        val settlement = compact.substringBefore("，")
        val prize = merchantPrizeTag.find(settlement)?.value?.removeSurrounding("【", "】")
        val material = MERCHANT_MATERIAL_REGEX.containsMatchIn(settlement)
        val hasRewards = prize != null || material
        val signedMatch = MERCHANT_SIGNED_DELTA_REGEX.find(compact)
        val profitLabel = MERCHANT_PROFIT_REGEX.find(compact)?.value?.replace(WHITESPACE_REGEX, " ")
        val gainDigits = signedMatch?.groupValues?.getOrNull(2)?.takeIf { it.isNotEmpty() }
        val lossDigits = signedMatch?.groupValues?.getOrNull(3)?.takeIf { it.isNotEmpty() }
        val isLoss = lossDigits != null
        val endTime = extractCompactClock(MERCHANT_END_TIME_REGEX.find(compact)?.groupValues?.getOrNull(1))
        val isPendingClaim = compact.contains("待领取")
        val isRestarted = compact.contains("已开启新行商") || compact.contains("已按配置开启新行商")
        val isDepartureOnly = compact.contains("当前没有进行中的行商") && isRestarted
        val blessingNote = extractMerchantBlessingNote(compact)
        val rental = MERCHANT_RENTAL_REGEX.findAll(compact).lastOrNull()?.value
        val rentalSummary = rental?.let {
            if (it.contains("改用")) "改用" + it.substringAfter("改用") else "剩余 " + it.substringAfter("剩余 ")
        }

        if (compact.startsWith("行商进行中") || compact.startsWith("行商已到预计结束时间")) {
            val label = if (compact.startsWith("行商进行中")) "行商中" else "待结算"
            return TaskResultPresentation(compact, "", label,
                LiveNotificationRenderer.IslandHintSummary("正在核对行程", label, HEX_PRIMARY), HEX_PRIMARY, MerchantJourney.ACTIVE)
        }
        if (!isRestarted && !compact.contains("已领取") && signedMatch == null &&
            (compact.contains("待确认") || compact.contains("等待") || compact.contains("没有进行中的行商"))) {
            val pending = compact.contains("待确认") || compact.contains("等待")
            val label = if (pending) "待确认" else "未出发"
            return TaskResultPresentation(compact, "", label,
                LiveNotificationRenderer.IslandHintSummary(if (pending) "等待行程确认" else "当前没有行程", label, HEX_PRIMARY),
                HEX_PRIMARY, MerchantJourney.UNCONFIRMED)
        }
        val shortText = when {
            isPendingClaim -> "待领奖"
            isDepartureOnly -> "已出发"
            prize != null -> prize
            gainDigits != null -> if (gainDigits.length <= 4) "+${gainDigits}铜" else "行商盈利"
            lossDigits != null -> if (lossDigits.length <= 5) "${lossDigits}铜" else "行商折耗"
            else -> "行商结算"
        }
        val subContent = when {
            // HyperOS halves the reward line on overflow if a second column is present.
            hasRewards -> ""
            rentalSummary != null -> rentalSummary
            isRestarted && endTime != null -> "下次 $endTime 结束"
            isRestarted -> "已开启新行商"
            isPendingClaim -> "奖励待领取"
            else -> ""
        }
        val content = when {
            isDepartureOnly -> if (blessingNote != null) "新行商已出发 · $blessingNote" else "新行商已出发"
            hasRewards -> settlement
            event != null && blessingNote != null -> "$event · $blessingNote"
            event != null && compact.contains("已领取") && subContent.isNotEmpty() -> "$event · 已领奖"
            event != null && compact.contains("已领取") -> "$event · 奖励已领取"
            event != null -> event
            compact.contains("已领取") -> "行商奖励已领取"
            else -> compact.ifBlank { "行商行程已结算" }
        }
        if (isDepartureOnly) {
            val hintTitle = if (endTime != null) "预计 $endTime 归来" else "新行商进行中"
            return TaskResultPresentation(
                content = content,
                subContent = subContent,
                shortText = shortText,
                hint = LiveNotificationRenderer.IslandHintSummary(hintTitle, "行商中", HEX_PRIMARY),
                accentHex = HEX_PRIMARY,
                merchantJourney = MerchantJourney.ACTIVE,
            )
        }
        val tag = when {
            isPendingClaim -> "待领奖"
            rental?.contains("耗尽") == true -> "已回退"
            isRestarted -> "已续程"
            else -> "已结算"
        }
        val hint = when {
            hasRewards && rentalSummary != null -> rentalSummary
            hasRewards && isRestarted && endTime != null -> "下次 $endTime 结束"
            else -> profitLabel ?: prize ?: "行商行程已结算"
        }
        val accent = if (isLoss) HEX_MERCHANT_LOSS else HEX_REWARD
        return TaskResultPresentation(
            content = content,
            subContent = subContent,
            shortText = shortText,
            hint = LiveNotificationRenderer.IslandHintSummary(hint, tag, accent),
            accentHex = accent,
        )
    }

    private fun extractMerchantBlessingNote(compact: String): String? = when {
        compact.contains("已祈禳：求财") || compact.contains("已祈禳求财") || compact.contains("祈禳财运签成功") -> "已求财"
        compact.contains("已祈禳：求安") || compact.contains("已祈禳求安") || compact.contains("祈禳平安签成功") -> "已求安"
        compact.contains("已有求运") || compact.contains("沿用祈禳：求运") -> "保留求运"
        compact.contains("已有求财") || compact.contains("沿用祈禳：求财") -> "沿用求财"
        compact.contains("已有求安") || compact.contains("沿用祈禳：求安") -> "沿用求安"
        else -> null
    }

    private fun presentCourtyardSale(text: String, result: String): TaskResultPresentation {
        val flowers = text.contains("已出售整批花卉")
        val fish = text.contains("已出售整批锦鲤")
        val sold = when {
            flowers && fish -> "花卉和锦鲤已出售"
            flowers -> "花卉已整批出售"
            else -> "锦鲤已整批出售"
        }
        val next = listOfNotNull(
            "已补种花卉".takeIf { text.contains("已补种花卉") || text.contains("花卉已有新批次") },
            "已购买鱼苗".takeIf { text.contains("已购买鱼苗") || text.contains("锦鲤已有新批次") },
            "待补种花卉".takeIf { text.contains("待补种花卉") },
            "待购买鱼苗".takeIf { text.contains("待购买鱼苗") },
        ).joinToString(" · ")
        val pending = text.contains("铜钱不足")
        val accent = when {
            result != "success" -> HEX_ERROR
            pending -> HEX_PAUSED
            else -> HEX_REWARD
        }
        val hint = when {
            result != "success" -> text.substringAfterLast('；')
            next == "已补种花卉 · 已购买鱼苗" -> "已补种花卉、买鱼苗"
            next == "待补种花卉 · 待购买鱼苗" -> "待补种花卉、买鱼苗"
            else -> next.ifEmpty { "整批出售完成" }
        }
        val tag = when {
            result != "success" -> "需检查"
            pending -> "铜钱不足"
            else -> "已出售"
        }
        return TaskResultPresentation(sold, "", "已出售",
            LiveNotificationRenderer.IslandHintSummary(hint, tag, accent), accent)
    }

    private fun presentCourtyardSuccess(compact: String): TaskResultPresentation {
        if (compact.contains("铜钱不足")) {
            val pending = listOf("待补种花卉", "待购买鱼苗").filter(compact::contains).joinToString(" · ")
            return TaskResultPresentation(
                content = pending.ifEmpty { "下一批待开启" }, subContent = "", shortText = "铜钱不足",
                hint = LiveNotificationRenderer.IslandHintSummary("铜钱不足", "待开启", HEX_PAUSED),
                accentHex = HEX_PAUSED,
            )
        }
        val segments = parseCourtyardSegments(compact)
        val hasWater = segments.any { it.kind == CourtyardCare.WATER_FLOWERS }
        val hasFeed = segments.any { it.kind == CourtyardCare.FEED_KOI }
        val singleAction = when {
            hasWater && hasFeed -> "浇灌与投食"
            hasFeed -> CourtyardCare.FEED_KOI
            hasWater -> CourtyardCare.WATER_FLOWERS
            else -> "养护"
        }
        val unconfirmed = COURTYARD_UNCONFIRMED.containsMatchIn(compact)
        val distinctCounts = segments.mapNotNull { it.count }.distinct()
        val countLabel = when {
            distinctCounts.size == 1 && segments.all { it.count != null } -> "已完成 ${distinctCounts.single()} 次"
            else -> segments.filter { it.count != null }.joinToString(" · ") { "${it.kind} ${it.count}" }
        }
        if (compact.contains("发生变异")) {
            val mutations = COURTYARD_MUTATION_REGEX.findAll(compact).toList()
            val transition = if (mutations.isNotEmpty()) {
                val first = mutations.first()
                val from = LiveNotificationRenderer.compactIslandSingleLine(first.groupValues[1].trim(), maxCjkUnits = 3)
                val to = LiveNotificationRenderer.compactIslandSingleLine(first.groupValues[2].trim(), maxCjkUnits = 3)
                if (mutations.size > 1) "$from → $to 等${mutations.size}处" else "$from → $to"
            } else {
                "庭院发生变异"
            }
            val single = segments.singleOrNull()
            val body = when {
                segments.size > 1 -> formatCourtyardOutcomes(segments)
                single?.count != null -> "${single.label()} · 已完成 ${single.count} 次"
                else -> "$singleAction · 品种发生变异"
            }
            return TaskResultPresentation(
                content = body,
                subContent = "",
                shortText = "发生变异",
                hint = LiveNotificationRenderer.IslandHintSummary(transition, if (unconfirmed) "另有待确认" else "发生变异", HEX_TERTIARY),
                accentHex = HEX_TERTIARY,
            )
        }
        val firstCount = distinctCounts.firstOrNull() ?: COURTYARD_COUNT_REGEX.find(compact)?.groupValues?.getOrNull(1)
        if (unconfirmed) {
            val body = when {
                segments.size > 1 -> formatCourtyardOutcomes(segments)
                segments.singleOrNull()?.kind == "上次批次" -> "上次养护批次已变更 · 变异情况待确认"
                segments.isEmpty() -> compact
                else -> "${singleAction}已执行 · 变异情况待确认"
            }
            return TaskResultPresentation(
                content = body,
                subContent = "",
                shortText = "待确认",
                hint = LiveNotificationRenderer.IslandHintSummary(
                    title = countLabel.ifEmpty { "变异情况待确认" },
                    tag = "待确认",
                    tagAccentHex = HEX_PAUSED,
                ),
                accentHex = HEX_PAUSED,
            )
        }
        val renewed = listOfNotNull(
            "花卉已补种".takeIf { compact.contains("已补种花卉") || compact.contains("花卉已有新批次") },
            "锦鲤已续养".takeIf { compact.contains("已购买鱼苗") || compact.contains("锦鲤已有新批次") },
        ).joinToString(" · ")
        if (renewed.isNotEmpty()) {
            return TaskResultPresentation(
                content = renewed, subContent = "", shortText = "新批次",
                hint = LiveNotificationRenderer.IslandHintSummary(renewed, "已开启", HEX_SUCCESS),
                accentHex = HEX_SUCCESS,
            )
        }
        val skipped = when {
            compact.startsWith("庭院尚未开通") -> "未开通"
            compact.startsWith("未选择庭院操作") || compact.startsWith("已启用的庭院项目暂无可操作批次") -> "已跳过"
            segments.isEmpty() && compact.contains("等待服务端锁定售价") -> "待定价"
            else -> null
        }
        if (skipped != null) return TaskResultPresentation(compact.substringBefore('；'), "", skipped,
            LiveNotificationRenderer.IslandHintSummary("本次未养护", skipped, HEX_SLATE), HEX_SLATE)
        val shortText = if (distinctCounts.size == 1) "养护${distinctCounts.single()}" else "养护完成"
        val body = when {
            segments.size >= 2 && segments.any { !it.species.isNullOrBlank() } ->
                segments.joinToString(" · ") { it.label(compact = true) }
            hasWater && hasFeed -> "浇灌与投食均已完成"
            segments.size == 1 && !segments.single().species.isNullOrBlank() ->
                segments.single().label()
            firstCount != null -> "${singleAction}完成 · 已完成 $firstCount 次"
            else -> "庭院养护已完成"
        }
        val hintTitle = countLabel.ifEmpty { "庭院养护已完成" }
        val tag = if (compact.contains("未变异")) "未变异" else "已养护"
        return TaskResultPresentation(
            content = body,
            subContent = "",
            shortText = shortText,
            hint = LiveNotificationRenderer.IslandHintSummary(hintTitle, tag, HEX_SUCCESS),
            accentHex = HEX_SUCCESS,
        )
    }

    private fun parseCourtyardSegments(compact: String): List<CourtyardSegment> =
        compact.split(COURTYARD_RESULT_SEPARATOR).mapNotNull { raw ->
            val seg = raw.trim()
            val kind = CourtyardCare.careResultLabel(seg) ?: return@mapNotNull null
            val species = COURTYARD_SPECIES_REGEX.find(seg)?.groupValues?.getOrNull(1)?.trim()
                ?.takeIf { it.isNotEmpty() && !it.contains("未确认") }
            CourtyardSegment(
                kind = kind,
                mutated = seg.contains("发生变异"),
                unconfirmed = COURTYARD_UNCONFIRMED.containsMatchIn(seg),
                count = COURTYARD_COUNT_REGEX.find(seg)?.groupValues?.getOrNull(1),
                plantIndices = COURTYARD_PLANT_INDEX_REGEX.findAll(seg).map { it.groupValues[1] }.toList(),
                species = species,
            )
        }

    private fun formatCourtyardOutcomes(segments: List<CourtyardSegment>): String {
        val countsDiffer = segments.map { it.count }.distinct().size > 1
        return segments.sortedByDescending { it.mutated }.joinToString(" · ") { segment ->
            val count = segment.count
            if (count != null && (segment.mutated || countsDiffer)) "${segment.label()}（$count）" else segment.label()
        }
    }

    internal fun dailyLoreClaimed(text: String): Boolean {
        val claim = text.removePrefix(TaskRetryNotice.from(text)?.prefix.orEmpty()).substringBefore(" · ").substringBefore("（")
        return !claim.contains("未确认") && !claim.contains("尚未") && !claim.contains("领取失败") &&
            (claim.contains("已领取") || claim.contains("领取成功") || claim.contains("已领奖"))
    }

    // Older cloud executors returned "success" to keep their retry schedule, even when the claim failed.
    internal fun notificationResult(taskType: String, result: String, text: String): String =
        if (taskType == "yeshe_checkin" && result == "success" && text.substringBefore("：").contains("奖励领取失败"))
            "failed" else result

    private fun presentCheckinSuccess(compact: String, itemsJson: String): TaskResultPresentation {
        val blessingSub = when {
            compact.contains("已祈禳：求运") || compact.contains("已祈禳求运") -> "已求运"
            compact.contains("已有求运") || compact.contains("沿用祈禳：求运") -> "沿用求运"
            compact.contains("保留供行商使用") -> "保留行商签"
            else -> ""
        }
        if (!dailyLoreClaimed(compact)) {
            val unlock = CHECKIN_UNLOCK_TIME_REGEX.find(compact)?.groupValues?.get(1)
            val locked = compact.contains("解锁")
            val label = when {
                locked -> "待解锁"
                compact.contains("待领取") -> "待领取"
                else -> "待确认"
            }
            return TaskResultPresentation(
                content = when {
                    unlock != null -> "奖励 $unlock 可领"
                    locked -> "奖励暂未解锁，稍后领取"
                    else -> compact.ifBlank { "轶闻领奖状态待确认" }
                },
                subContent = blessingSub,
                shortText = label,
                hint = LiveNotificationRenderer.IslandHintSummary(
                    title = if (unlock != null) "$unlock 可领" else "奖励$label",
                    tag = label,
                    tagAccentHex = HEX_PAUSED,
                ),
                accentHex = HEX_PAUSED,
            )
        }
        val itemsSummary = formatCompactRewardItems(itemsJson, compact, maxVisible = 3)
        val itemCount = cloudTaskResolvedItemCount(itemsJson, compact)
        val content = when {
            itemCount > 1 && itemsSummary.isNotEmpty() -> itemsSummary
            itemCount == 1 && itemsSummary.isNotEmpty() -> "轶闻完成 · 获得 $itemsSummary"
            else -> "今日轶闻已完成"
        }
        val highlight = cloudTaskTopRewardHighlight(itemsJson, compact, defaultEmptyQualityTag = "已领奖")
        val hint = highlight?.let {
            LiveNotificationRenderer.IslandHintSummary(it.headline, it.qualityTag, it.accentHex ?: HEX_REWARD)
        } ?: LiveNotificationRenderer.IslandHintSummary("每日轶闻已领奖", "已领奖", HEX_REWARD)
        return TaskResultPresentation(
            content = content,
            subContent = blessingSub,
            shortText = "已领奖",
            hint = hint,
            accentHex = hint.tagAccentHex,
        )
    }

    private fun presentDrawSuccess(compact: String, itemsJson: String): TaskResultPresentation {
        wishSkip(compact)?.let { skip ->
            val (short, headline) = when (skip) {
                WishSkip.DAILY_LIMIT -> "达上限" to "今日祈愿已达上限"
                WishSkip.NO_GEMS -> "无彩筹" to if (compact == "彩筹已用完") compact else "暂无可用彩筹"
                WishSkip.INSUFFICIENT -> "彩筹不足" to "本次祈愿未进行"
                WishSkip.WAITING -> "待触发" to "等待轶闻奖励"
            }
            return TaskResultPresentation(
                content = if (skip == WishSkip.NO_GEMS) "今日暂无可用彩筹" else compact,
                subContent = "",
                shortText = short,
                hint = LiveNotificationRenderer.IslandHintSummary(headline, if (skip == WishSkip.WAITING) "待触发" else "已跳过", HEX_SLATE),
                accentHex = HEX_SLATE,
            )
        }
        if (compact.startsWith("彩筹不足以完成本次祈愿；本次已祈愿 ")) {
            return TaskResultPresentation(
                content = compact.substringAfter("；"), subContent = "余下祈愿因彩筹不足未执行", shortText = "部分完成",
                hint = LiveNotificationRenderer.IslandHintSummary("本次祈愿未全部完成", "彩筹不足", HEX_SLATE),
                accentHex = HEX_SLATE,
            )
        }
        if (compact.endsWith("未返回奖励明细")) return TaskResultPresentation(
            content = compact, subContent = "", shortText = "祈愿完成",
            hint = LiveNotificationRenderer.IslandHintSummary("未返回奖励明细", "已完成", HEX_SLATE), accentHex = HEX_SLATE,
        )
        val itemsSummary = formatCompactRewardItems(itemsJson, compact, maxVisible = 3)
        val itemCount = cloudTaskResolvedItemCount(itemsJson, compact)
        val content = when {
            itemCount > 1 && itemsSummary.isNotEmpty() -> itemsSummary
            itemCount == 1 && itemsSummary.isNotEmpty() -> "本次祈愿获得 $itemsSummary"
            else -> compact.ifBlank { "自动祈愿已完成" }
        }
        val highlight = cloudTaskTopRewardHighlight(itemsJson, compact, defaultEmptyQualityTag = "已获得", wish = true)
        val hint = highlight?.let {
            LiveNotificationRenderer.IslandHintSummary(it.headline, it.qualityTag, it.accentHex ?: HEX_REWARD)
        } ?: LiveNotificationRenderer.IslandHintSummary("祈愿结果已保存", "已完成", HEX_REWARD)
        return TaskResultPresentation(
            content = content,
            subContent = "",
            shortText = "祈愿完成",
            hint = hint,
            accentHex = hint.tagAccentHex,
        )
    }

    private const val READ_REPORT_PREFIX = "已上报阅读时长："
    private val REPORTED_READ_DURATION = Regex(" · (\\d+ 分钟(?: \\d+ 秒)?|\\d+ 秒)$")

    fun autoReadNotificationText(text: String, result: String): String =
        if (result.equals("success", ignoreCase = true) && !text.startsWith(READ_REPORT_PREFIX) &&
            REPORTED_READ_DURATION.containsMatchIn(text)) "$READ_REPORT_PREFIX$text" else text

    private fun presentAutoReadSuccess(compact: String): TaskResultPresentation {
        val report = compact.removePrefix(READ_REPORT_PREFIX)
        val duration = REPORTED_READ_DURATION.find(report)?.groupValues?.get(1)
        if (duration == null && report.startsWith("今日阅读已达") && report.contains("目标")) return TaskResultPresentation(
            report.substringBeforeLast('，'), "", "已达标",
            LiveNotificationRenderer.IslandHintSummary("本次无需上报", "已达标", HEX_SUCCESS), HEX_SUCCESS,
        )
        if (duration == null && report.contains("上限")) {
            val mins = READ_MINUTES_REGEX.findAll(report).lastOrNull()?.groupValues?.getOrNull(1)
            return TaskResultPresentation(
                content = "已达今日阅读时长上限",
                subContent = "",
                shortText = "达上限",
                hint = LiveNotificationRenderer.IslandHintSummary(
                    title = if (mins != null) "已达 $mins 分钟" else "已达今日上限",
                    tag = "达上限",
                    tagAccentHex = HEX_SUCCESS,
                ),
                accentHex = HEX_SUCCESS,
            )
        }
        if (duration == null && report.contains("跳过")) return TaskResultPresentation(
            report, "", "已跳过", LiveNotificationRenderer.IslandHintSummary("本次未上报时长", "已跳过", HEX_SLATE), HEX_SLATE,
        )
        val isRandom = READ_RANDOM_PREFIX_REGEX.containsMatchIn(report)
        val amount = duration?.replace(" ", "")
        val shortText = when {
            amount == null -> "阅读完成"
            amount.length > 6 || amount.contains("分钟") && amount.endsWith("秒") -> "已上报"
            else -> "+$amount"
        }
        val body = report.replace(READ_RANDOM_PREFIX_REGEX, "")
        val booksPart = body.substringBefore(" · ", missingDelimiterValue = "").trim()
        val content = if (booksPart.isNotEmpty() && !booksPart.contains("分钟")) {
            val books = booksPart.split('、', '，', ',').map { it.trim() }.filter { it.isNotEmpty() }
            when {
                books.size == 1 -> {
                    val book = books.single().trim('《', '》')
                    if (isRandom) "$book · 随机时长" else "已上报《$book》时长"
                }
                books.size == 2 && "${books[0]}、${books[1]}".length <= 12 -> "${books[0]}、${books[1]}"
                books.size > 1 -> "${books.first()} 等${books.size}本"
                else -> body.ifBlank { "自动阅读任务已结束" }
            }
        } else {
            body.ifBlank { "自动阅读任务已结束" }
        }
        val hint = if (duration != null) {
            LiveNotificationRenderer.IslandHintSummary("已上报 $duration", "已记录", HEX_SUCCESS)
        } else {
            LiveNotificationRenderer.IslandHintSummary("阅读任务完成", "已完成", HEX_SUCCESS)
        }
        return TaskResultPresentation(content, "", shortText, hint, HEX_SUCCESS)
    }

    private fun presentPawnSuccess(compact: String): TaskResultPresentation {
        if (pawnWasSkipped(compact)) {
            val label = if (compact.startsWith("今日可典当次数已用完")) "次数用完" else "已跳过"
            return TaskResultPresentation(compact, "", label,
                LiveNotificationRenderer.IslandHintSummary("本次没有典当", label, HEX_SLATE), HEX_SLATE)
        }
        val propMatch = PAWN_PROP_REGEX.find(compact)
        val coin = PAWN_COIN_REGEX.find(compact)?.groupValues?.getOrNull(1)
        val shortText = if (coin != null && coin.length <= 4) "+${coin}文" else "典当完成"
        val content = if (propMatch != null) {
            "典当「${propMatch.groupValues[1]}」×${propMatch.groupValues[2]}"
        } else {
            compact.ifBlank { "典当交易已完成" }
        }
        val hint = LiveNotificationRenderer.IslandHintSummary(
            title = if (coin != null) "获得 $coin 文" else "典当交易已完成",
            tag = "已典当",
            tagAccentHex = HEX_REWARD,
        )
        return TaskResultPresentation(content, "", shortText, hint, HEX_REWARD)
    }

    fun pawnWasSkipped(text: String): Boolean = text.contains("跳过典当") || text.contains("不自动典当") ||
        text.startsWith("今日可典当次数已用完")

    private fun presentGenericTaskSuccess(compact: String, itemsJson: String): TaskResultPresentation {
        val itemsSummary = formatCompactRewardItems(itemsJson, compact, maxVisible = 3)
        val itemCount = cloudTaskResolvedItemCount(itemsJson, compact)
        val content = when {
            itemCount > 1 && itemsSummary.isNotEmpty() -> itemsSummary
            itemCount == 1 && itemsSummary.isNotEmpty() -> "获得 $itemsSummary"
            else -> compact.ifBlank { "自动任务已完成" }
        }
        val highlight = cloudTaskTopRewardHighlight(itemsJson, compact)
        val hint = highlight?.let {
            LiveNotificationRenderer.IslandHintSummary(it.headline, it.qualityTag, it.accentHex ?: HEX_REWARD)
        } ?: LiveNotificationRenderer.IslandHintSummary("自动任务已完成", "已完成", HEX_SUCCESS)
        return TaskResultPresentation(content, "", "任务完成", hint, hint.tagAccentHex)
    }

    fun isBookshelfBatch(bookName: String, notificationKey: String = ""): Boolean {
        val clean = bookName.replace(WHITESPACE_REGEX, " ").trim()
        return clean == "书架批量更新" || clean == "书架自动更新" ||
            clean.startsWith("书架批量更新 ·") || clean.startsWith("书架自动更新 ·") ||
            notificationKey.startsWith("update:bookshelf-")
    }

    fun isSingleChapterUpdate(bookName: String, status: String, notificationKey: String = ""): Boolean {
        if (isBookshelfBatch(bookName, notificationKey)) return false
        val compact = status.replace(WHITESPACE_REGEX, " ").trim()
        return notificationKey.startsWith("update:") || CHAPTER_UPDATE_STATUS_REGEX.containsMatchIn(compact)
    }

    fun parseBatchBookStep(status: String): BatchBookStep? {
        val compact = status.replace(WHITESPACE_REGEX, " ").trim()
        val match = BATCH_BOOK_STEP_REGEX.matchEntire(compact) ?: return null
        return BatchBookStep(
            bookProgress = match.groupValues[1].replace(" ", ""),
            childBook = match.groupValues[2].trim(),
            childStage = match.groupValues[3].trim(),
        )
    }

    fun failedChapterCount(status: String): Int =
        FAILED_CHAPTERS_REGEX.find(status)?.groupValues?.drop(1)
            ?.firstNotNullOfOrNull(String::toIntOrNull) ?: 0

    fun pendingChapterCount(status: String): Int =
        PENDING_CHAPTERS_REGEX.find(status)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

    fun isPausingInFlight(status: String): Boolean {
        val compact = status.replace(WHITESPACE_REGEX, " ").trim()
        return compact.startsWith("正在暂停") || compact.startsWith("暂停保存") ||
            compact.startsWith("已停止网络") || compact == "保存已下载章节"
    }

    fun onlineIslandLeftLabel(bookName: String, status: String, notificationKey: String = ""): String = when {
        isBookshelfBatch(bookName, notificationKey) -> "书架更新"
        isSingleChapterUpdate(bookName, status, notificationKey) -> "章节更新"
        else -> "在线下载"
    }

    fun onlineIslandShortText(
        progress: Int,
        status: String,
        done: Boolean,
        spec: OnlineDownloadLiveSpec,
        bookName: String = "",
        notificationKey: String = "",
    ): String {
        val compact = status.replace(WHITESPACE_REGEX, " ").trim()
        val failedCount = failedChapterCount(compact)
        val pendingCount = pendingChapterCount(compact)
        if (!done && !spec.isPaused && !spec.isFailed && !spec.isCancelled && isPausingInFlight(compact)) {
            return "暂停中"
        }
        if (done || spec.isFailed || spec.isPaused || spec.isCancelled || spec.isSuccess) {
            if (spec.isPaused) return "已暂停"
            if (spec.isCancelled) return "已取消"
            if (failedCount > 0 && !compact.startsWith("失败：")) {
                return if (failedCount <= 99) "${failedCount}章失败" else "部分失败"
            }
            if (pendingCount > 0 && !compact.startsWith("失败：")) return "待下载"
            if (spec.isFailed) {
                return if (isSingleChapterUpdate(bookName, compact, notificationKey)) "更新失败" else spec.shortText
            }
            UPDATED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.let { added ->
                return if (added.length <= 4) "+${added}章" else "有更新"
            }
            RETRIED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.let { retried ->
                return if (retried.length <= 2) "补回${retried}章" else "已补回"
            }
            if (compact.contains("已是最新")) return "已是最新"
            return spec.shortText
        }
        if (isBookshelfBatch(bookName, notificationKey) && progress <= 0 && compact.contains("读取书架")) {
            return "读取中"
        }
        return if (progress > 0) "${progress.coerceIn(0, 100)}%" else spec.shortText
    }

    fun onlineIslandContent(
        status: String,
        progress: Int,
        done: Boolean,
        compactTwoButtonLayout: Boolean,
        spec: OnlineDownloadLiveSpec,
        bookName: String = "",
        notificationKey: String = "",
    ): String {
        val compact = status.replace(WHITESPACE_REGEX, " ").trim()
        val pct = progress.coerceIn(0, 100)
        val isBatch = isBookshelfBatch(bookName, notificationKey)
        val isUpdate = isSingleChapterUpdate(bookName, compact, notificationKey)
        val savedChapters = SAVED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val failedCount = failedChapterCount(compact)
        val pendingCount = pendingChapterCount(compact)

        if (!done && !spec.isPaused && !spec.isFailed && !spec.isCancelled && isPausingInFlight(compact)) {
            return if (savedChapters > 0) "正在暂停 · 保存已下 $savedChapters 章" else "正在暂停 · 保存已完成章节"
        }
        if (spec.isPaused) {
            return when {
                savedChapters > 0 -> "已暂停 · 已保存 $savedChapters 章，可继续"
                compact.contains("未新增") || compact.contains("尚无完整章节") -> "已暂停 · 尚未新增完整章节"
                pct in 1..99 -> "已暂停在 $pct%，可继续"
                else -> if (isUpdate) "章节更新已暂停" else "已暂停下载"
            }
        }
        if (spec.isCancelled) {
            return when {
                compact.contains("已保留") -> "已取消 · 已保存章节已保留"
                isBatch -> "已取消书架批量更新"
                isUpdate -> "已取消本次章节更新"
                else -> "已取消本次下载"
            }
        }
        if (done && pendingCount > 0 && !compact.startsWith("失败：")) {
            return if (savedChapters > 0) "已保存 $savedChapters 章 · 剩余 $pendingCount 章待下载"
            else "剩余 $pendingCount 章待下载"
        }
        if (spec.isFailed) {
            if (!compact.startsWith("失败：") && failedCount > 0) {
                val updated = UPDATED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                return when {
                    updated > 0 -> "已更新 $updated 章 · $failedCount 章下载失败"
                    isUpdate -> "章节更新结束 · 仍有 $failedCount 章失败"
                    onlineCompletionConfirmsImport(compact) -> "已导入书架 · $failedCount 章下载失败"
                    else -> "下载结束 · $failedCount 章下载失败"
                }
            }
            return compact.removePrefix("失败：").trim().ifBlank { "下载中断，点击查看原因" }
        }
        if (done || spec.isSuccess) {
            val updated = UPDATED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val retried = RETRIED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            return when {
                updated > 0 && retried > 0 -> "已更新 $updated 章 · 补回 $retried 章"
                updated > 0 -> "章节更新完成 · 新增 $updated 章"
                retried > 0 -> "缺章重试完成 · 已补回 $retried 章"
                compact.contains("已是最新") && compact.contains("样式已同步") -> "章节已是最新 · 默认样式已同步"
                compact.contains("已是最新") -> "章节已是最新，无需更新"
                onlineCompletionConfirmsImport(compact) && compact.contains("逐章加载") -> "已导入书架 · 支持逐章加载"
                isBatch -> bookshelfPresentation("书架更新完成", compact).content
                onlineCompletionConfirmsImport(compact) -> "下载完成 · 已导入阅微书架"
                else -> compact.ifBlank { "下载已结束" }
            }
        }
        if (compact.startsWith("正在取消")) return if (isUpdate) "正在取消章节更新" else "正在取消本次下载"
        if (compact.startsWith("正在完成导入")) return "正在提交书架"
        if (isBatch) return formatBookshelfBatchRunningContent(compact, pct, compactTwoButtonLayout)

        if (compact.contains("上游") && compact.contains("等待")) {
            val waitSec = RETRY_WAIT_SECONDS_REGEX.find(compact)?.groupValues?.getOrNull(1)
            return if (waitSec != null) "源站繁忙 · 等待 ${waitSec}s 后重试" else "源站繁忙 · 等待自动重试"
        }
        CHAPTER_COUNT_REGEX.find(compact)?.let { match ->
            val verb = when {
                compact.contains("重试") -> "重试章节"
                compact.contains("新增章节") -> "下载新增章节"
                else -> "下载章节"
            }
            return "$verb ${match.groupValues[1]}/${match.groupValues[2]}"
        }
        return when {
            compact.contains("导入") || compact.contains("生成") -> "正在导入书架"
            compact.contains("检查新增") -> "正在检查新增章节"
            compact.contains("目录") -> if (isUpdate) "正在核对最新目录" else "正在获取目录"
            compact.startsWith("准备更新") -> "正在检查章节更新"
            compact.contains("详情") || compact.contains("准备") -> "正在获取书籍信息"
            pct > 0 -> if (compact.contains("重试")) "正在重试 $pct%" else "正在下载 $pct%"
            isUpdate -> "正在准备章节更新"
            else -> if (compactTwoButtonLayout) "准备开始下载" else "正在准备下载"
        }
    }

    private fun formatBookshelfBatchRunningContent(
        compact: String,
        pct: Int,
        compactTwoButtonLayout: Boolean,
    ): String {
        parseBatchBookStep(compact)?.let { step ->
            val shortBook = LiveNotificationRenderer.compactIslandSingleLine(
                step.childBook,
                maxCjkUnits = if (compactTwoButtonLayout) 4 else 7,
            )
            val stage = CHAPTER_COUNT_REGEX.find(step.childStage)?.let { m ->
                val verb = if (step.childStage.contains("重试")) "重试" else "下载"
                if (compactTwoButtonLayout) "${m.groupValues[1]}/${m.groupValues[2]}" else "$verb ${m.groupValues[1]}/${m.groupValues[2]}"
            } ?: when {
                step.childStage.contains("目录") || step.childStage.contains("检查") -> "核对目录"
                step.childStage.contains("导入") || step.childStage.contains("生成") -> "导入新章"
                step.childStage.contains("准备") -> "准备检查"
                else -> LiveNotificationRenderer.compactIslandSingleLine(step.childStage, maxCjkUnits = 4)
            }
            return if (compactTwoButtonLayout) "$shortBook $stage" else "$shortBook · $stage"
        }
        BATCH_UPDATING_NEW_REGEX.find(compact)?.let { m ->
            val count = m.groupValues[2].replace(" ", "")
            return if (compactTwoButtonLayout) {
                "更新${m.groupValues[1]}本 $count"
            } else {
                "正在更新 ${m.groupValues[1]} 本新章（$count）"
            }
        }
        CHECKED_BOOKS_REGEX.find(compact)?.let { m ->
            val checked = m.groupValues[1].replace(" ", "")
            return if (compactTwoButtonLayout) "已检查 $checked 本" else "已检查 $checked 本在线图书"
        }
        if (compact.contains("读取书架")) {
            return if (compactTwoButtonLayout) "正在读取书架" else "正在读取书架在线图书"
        }
        return if (pct > 0) "正在批量检查更新 $pct%" else "正在准备书架更新"
    }

    fun onlineIslandHint(
        spec: OnlineDownloadLiveSpec,
        progress: Int,
        status: String = "",
    ): LiveNotificationRenderer.IslandHintSummary {
        val compact = status.replace(WHITESPACE_REGEX, " ").trim()
        val savedChapters = SAVED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val failedCount = failedChapterCount(compact)
        val pendingCount = pendingChapterCount(compact)
        if (spec.isPaused) {
            val title = when {
                savedChapters > 0 -> "已保存 $savedChapters 章"
                progress in 1..99 -> "暂停在 ${progress}%"
                else -> "已暂停下载"
            }
            return LiveNotificationRenderer.IslandHintSummary(title, "可续传", HEX_PAUSED)
        }
        if (spec.isCancelled) {
            return if (compact.contains("已保留")) {
                LiveNotificationRenderer.IslandHintSummary("已保留已导章节", "已取消", HEX_SLATE)
            } else {
                LiveNotificationRenderer.IslandHintSummary("已取消下载", "已取消", HEX_SLATE)
            }
        }
        if (pendingCount > 0 && !compact.startsWith("失败：")) {
            if (failedCount > 0) {
                return LiveNotificationRenderer.IslandHintSummary("剩余 $pendingCount 章待下载", "${failedCount}章失败", HEX_ERROR)
            }
            return LiveNotificationRenderer.IslandHintSummary("剩余 $pendingCount 章", "待下载", HEX_PAUSED)
        }
        if (spec.isFailed) {
            if (!compact.startsWith("失败：") && failedCount > 0) {
                val updated = UPDATED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                return if (updated > 0) {
                    LiveNotificationRenderer.IslandHintSummary("已更新 $updated 章", "${failedCount}章失败", HEX_ERROR)
                } else {
                    LiveNotificationRenderer.IslandHintSummary("$failedCount 章待重试", "部分失败", HEX_ERROR)
                }
            }
            return LiveNotificationRenderer.IslandHintSummary("下载中断", "需重试", HEX_ERROR)
        }
        val updated = UPDATED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val retried = RETRIED_CHAPTERS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return when {
            updated > 0 -> LiveNotificationRenderer.IslandHintSummary("新增 $updated 章", "已更新", HEX_SUCCESS)
            retried > 0 -> LiveNotificationRenderer.IslandHintSummary("已补回 $retried 章", "已修复", HEX_SUCCESS)
            compact.contains("已是最新") -> LiveNotificationRenderer.IslandHintSummary(
                title = "已是最新章节",
                tag = if (compact.contains("样式已同步")) "已同步" else "无新章",
                tagAccentHex = HEX_SUCCESS,
            )
            spec.importConfirmed -> LiveNotificationRenderer.IslandHintSummary("已导入书架", "已完成", HEX_SUCCESS)
            else -> LiveNotificationRenderer.IslandHintSummary("下载已结束", "已完成", HEX_SUCCESS)
        }
    }

    private fun bookshelfRecoveredChapters(summary: String): Long =
        BOOKSHELF_RECOVERED_REGEX.find(summary.substringBefore('；'))?.groupValues?.get(1)?.toLongOrNull() ?: 0L

    fun bookshelfShortText(title: String, summary: String): String {
        if (title.contains("未完成")) return "更新未完成"
        if (title.contains("暂停")) return "更新已暂停"
        if (title.contains("停止")) return "更新已停止"
        if (title.contains("待下载")) return "待下载"
        val added = BOOKSHELF_ADDED_REGEX.find(summary)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        if (added > 0) return "新增 $added 章"
        val recovered = bookshelfRecoveredChapters(summary)
        return when {
            recovered == 0L -> "已是最新"
            recovered <= 99 -> "补回${recovered}章"
            else -> "已补回"
        }
    }

    fun bookshelfPresentation(title: String, summary: String): LiveNotificationRenderer.BookshelfIslandPresentation {
        val compact = summary.replace(WHITESPACE_REGEX, " ").trim()
        val added = BOOKSHELF_ADDED_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val recovered = bookshelfRecoveredChapters(compact)
        val updatedBooks = BOOKSHELF_UPDATED_BOOKS_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val checkedLabel = BOOKSHELF_CHECKED_REGEX.find(compact)?.groupValues?.getOrNull(1)
        val unfinished = BOOKSHELF_UNFINISHED_REGEX.find(compact)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        val detailPart = compact.substringAfter('；', missingDelimiterValue = "").trim()
        val bodyContent = when {
            detailPart.isNotBlank() -> {
                // Book titles may contain commas; the chapter count marks the end of each entry.
                val deltaEntries = BOOK_DELTA_TOKEN_REGEX.findAll(detailPart)
                    .map { it.groupValues[1].trim() }
                    .filter { it.isNotEmpty() }
                    .toList()
                val bookEntries = deltaEntries.ifEmpty {
                    detailPart.split('，', ',').map { it.trim() }.filter { it.isNotEmpty() }
                }
                val firstEntry = compactBookDeltaEntry(bookEntries.first(), maxTitleUnits = if (bookEntries.size > 1) 6 else 9)
                if (bookEntries.size > 1) {
                    val count = if (updatedBooks > 0) updatedBooks else bookEntries.size
                    "$firstEntry 等${count}本"
                } else {
                    firstEntry
                }
            }
            checkedLabel != null -> when {
                updatedBooks > 0 && unfinished > 0 -> "已检查 $checkedLabel 本，${updatedBooks}本更新，${unfinished}本未完成"
                updatedBooks > 0 -> "已检查 $checkedLabel 本，${updatedBooks}本更新"
                recovered > 0 -> "已补回 $recovered 章"
                unfinished > 0 -> "已检查 $checkedLabel 本，${unfinished}本未完成"
                else -> "已检查 $checkedLabel 本，暂无新章"
            }
            else -> compact
        }
        val unfinishedTag = if (unfinished > 0) "${unfinished}本未完成" else "未完成"
        val changes = listOfNotNull(
            "新增 $added 章".takeIf { added > 0 },
            "补回 $recovered 章".takeIf { recovered > 0 },
        ).joinToString(" · ")
        val completed = changes.takeIf { it.isNotEmpty() }?.let { "已$it" }
        val (hintTitle, hintTag) = when {
            title.contains("停止") ->
                (completed ?: "更新已停止") to "已停止"
            title.contains("未完成") ->
                (completed ?: if (unfinished > 0) "$unfinished 本更新异常" else "更新未完成") to unfinishedTag
            title.contains("暂停") ->
                (completed ?: "更新已暂停") to "已暂停"
            title.contains("待下载") ->
                (completed ?: "尚有待下载") to "待下载"
            added > 0 -> changes to (if (updatedBooks > 0) "${updatedBooks}本更新" else "已更新")
            recovered > 0 -> changes to "已补回"
            else -> "全部已是最新" to "无更新"
        }
        return LiveNotificationRenderer.BookshelfIslandPresentation(
            content = bodyContent,
            hintTitle = hintTitle,
            hintTag = hintTag,
        )
    }

    /** Keeps `+N章` intact when the leading book title is long so SystemUI `ellipsize=end` never clips the count. */
    private fun compactBookDeltaEntry(entry: String, maxTitleUnits: Int): String {
        val deltaIdx = entry.lastIndexOf(" +")
        if (deltaIdx <= 0) return entry
        val rawTitle = entry.substring(0, deltaIdx).trim()
        val deltaSuffix = entry.substring(deltaIdx)
        val compactTitle = LiveNotificationRenderer.compactIslandSingleLine(rawTitle, maxCjkUnits = maxTitleUnits)
        return "$compactTitle$deltaSuffix"
    }

    private fun extractCompactClock(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return CLOCK_TIME_REGEX.find(trimmed)?.groupValues?.getOrNull(1) ?: trimmed.take(10)
    }
}
