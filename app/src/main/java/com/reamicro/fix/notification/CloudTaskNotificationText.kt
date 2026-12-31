package com.reamicro.fix.notification

import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import com.reamicro.fix.cloud.local.TaskRetryNotice
import org.json.JSONArray

private data class CloudTaskResultItem(
    val name: String,
    val quality: String,
    val count: Long,
)

// Wish quality colors align with the host palette: GREEN #4CAF50, BLUE #2196F3, RED #F44336, GOLD #AD813E.
private enum class WishQuality(val label: String, val ink: String) {
    GREY("灰色", "#666153"), GREEN("绿色", "#4CAF50"), BLUE("蓝色", "#2196F3"),
    RED("红色", "#F44336"), GOLD("金色", "#AD813E"), LIMIT("彩色", "#553C50");

    companion object {
        fun from(quality: String) = entries.firstOrNull { it.name == normalizeQuality(quality) }
    }
}

internal enum class WishSkip { DAILY_LIMIT, NO_GEMS, INSUFFICIENT, WAITING }

internal fun wishSkip(text: String): WishSkip? = when {
    text.startsWith("今日已达到") && text.endsWith("抽上限") -> WishSkip.DAILY_LIMIT
    text in setOf("彩筹已用完", "今日没有可用彩筹", "今日暂无可用彩筹", "彩筹余额为 0") -> WishSkip.NO_GEMS
    text == "彩筹不足以完成本次祈愿" -> WishSkip.INSUFFICIENT
    text == "等待签到奖励领取后触发" || text == "等待轶闻奖励领取后触发" -> WishSkip.WAITING
    else -> null
}

private fun rewardColor(hex: String, dark: Boolean): Int {
    val value = if (dark) HyperFocusProtocolV3.resolveDarkAccentHex(hex) else hex
    return 0xFF000000.toInt() or value.removePrefix("#").toInt(16)
}

internal fun wishNotificationAccent(taskType: String, result: String, text: String, itemsJson: String, dark: Boolean): Int? {
    if (taskType != WishResultPreview.TASK_TYPE || result != "success") return null
    return rewardColor(IslandStatusCopy.presentTaskResult(taskType, result, text, itemsJson).accentHex, dark)
}

private fun itemInk(quality: String, wish: Boolean, dark: Boolean): Int? =
    if (wish) WishQuality.from(quality)?.let { rewardColor(it.ink, dark) } else cloudTaskQualityColor(quality)

private val MERCHANT_MATERIAL_TEXT_REGEX = Regex("期物「([^」]+)」(?:\\s*[×xX]\\s*(\\d+))?")
internal val merchantPrizeTag = Regex("""【获得(马|船|宝物|奖励)】""")
private val MERCHANT_OLD_REWARD = Regex("""(?:获得)?(舆舸|宝物|马|船|奖励)「([^」]+)」""")

/** Older queued results contain both the host event title and a second copy of the prize. */
internal fun merchantNotificationText(raw: String): String {
    if (!raw.contains("舆舸") && !raw.contains("「")) return raw
    val text = MERCHANT_MATERIAL_TEXT_REGEX.replace(raw) { match ->
        val name = match.groupValues[1].trim()
        val count = match.groupValues[2].trim()
        if (count.isNotEmpty()) "$name×$count" else name
    }.replace("【获得舆舸】", "【获得奖励】")
    val heading = text.substringBefore("，")
    val hostTag = merchantPrizeTag.find(heading)?.takeIf { it.range.first == 0 }
    val parts = heading.split(" · ", "、")
    val normalized = parts.map { part ->
        val old = MERCHANT_OLD_REWARD.matchEntire(part)
        when {
            old != null -> {
                val kind = old.groupValues[1].takeUnless { it == "舆舸" || it == "奖励" }
                    ?: hostTag?.groupValues?.get(1) ?: "奖励"
                "【获得$kind】${old.groupValues[2]}"
            }
            part == "舆舸奖励" || part == "获得舆舸奖励" || part == "获得舆舸" -> hostTag?.let { parts.first() } ?: "【获得奖励】"
            else -> part
        }
    }
    val items = if (hostTag != null && normalized.drop(1).any { it.startsWith(hostTag.value) }) {
        normalized.drop(1)
    } else normalized
    return items.distinct().joinToString(" · ") + text.removePrefix(heading)
}

fun cloudTaskNotificationText(
    fallback: String,
    itemsJson: String,
    taskType: String = "",
    dark: Boolean = false,
    result: String = "success",
): CharSequence {
    val body = cloudTaskNotificationBody(fallback, itemsJson, taskType, result, dark)
    if (body.runs.none { it.argb != null }) return body.text
    return SpannableString(body.text).apply {
        body.runs.forEach { (start, end, argb) ->
            if (argb != null) setSpan(ForegroundColorSpan(argb), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}

internal data class CloudTaskNotificationBody(val text: String, val runs: List<RewardNameRun> = emptyList())

internal fun cloudTaskNotificationBody(
    fallback: String,
    itemsJson: String,
    taskType: String,
    result: String,
    dark: Boolean = false,
): CloudTaskNotificationBody {
    val prefix = TaskRetryNotice.from(fallback)?.prefix.orEmpty()
    val body = fallback.removePrefix(prefix)
    val displayFallback = when (taskType) {
        "cloud_auto_read" -> return CloudTaskNotificationBody(prefix + IslandStatusCopy.autoReadNotificationText(body, result))
        "traveling_merchant" -> prefix + merchantNotificationText(body)
        else -> fallback
    }
    // The settlement and courtyard actions already contain their own names, quantities and status.
    if (taskType == "traveling_merchant" || taskType == "courtyard_care") return CloudTaskNotificationBody(displayFallback)
    val wish = taskType == WishResultPreview.TASK_TYPE
    if (wish && (result != "success" || wishSkip(body) != null)) return CloudTaskNotificationBody(displayFallback)
    val items = parseCloudTaskResultItems(itemsJson)
    if (items.isEmpty()) return CloudTaskNotificationBody(displayFallback)
    val color: (String) -> Int? = { quality -> itemInk(quality, wish, dark) }
    val runs = rewardNameRuns(displayFallback, items, color)
    if (runs.isNotEmpty() || prefix.isNotEmpty()) return CloudTaskNotificationBody(displayFallback, runs)
    return cloudTaskItemsList(items, color)
}

internal data class CloudTaskRewardHighlight(
    val headline: String,
    val qualityTag: String,
    val accentHex: String?,
)

fun cloudTaskItemsSummary(itemsJson: String): String =
    parseCloudTaskResultItems(itemsJson).joinToString("、") { "${it.name} x${it.count}" }

internal fun cloudTaskResolvedItemCount(itemsJson: String, fallbackText: String = ""): Int =
    resolveCloudTaskResultItems(itemsJson, fallbackText).size

internal fun formatCompactRewardItems(
    itemsJson: String,
    fallbackText: String = "",
    maxVisible: Int = 3,
): String {
    val items = resolveCloudTaskResultItems(itemsJson, fallbackText)
    if (items.isEmpty()) return ""
    val shown = items.take(maxVisible).joinToString("、") { "${it.name} ×${it.count}" }
    return if (items.size > maxVisible) "$shown 等${items.size}项" else shown
}

internal fun cloudTaskTopRewardHighlight(
    itemsJson: String,
    fallbackText: String = "",
    defaultEmptyQualityTag: String = "奖励",
    wish: Boolean = false,
): CloudTaskRewardHighlight? {
    val items = resolveCloudTaskResultItems(itemsJson, fallbackText)
    val top = items.withIndex().maxWithOrNull(
        compareBy<IndexedValue<CloudTaskResultItem>>(
            { qualityPriority(it.value.quality) },
            { -it.index },
        ),
    )?.value ?: return null
    // Real HyperOS 3 hintInfo title renders at 18dp SemiBold beside tag + 4-char CTA pill,
    // so prioritize highest-rarity reward and keep name compact to prevent truncation.
    val compactName = LiveNotificationRenderer.compactIslandSingleLine(top.name, maxCjkUnits = 6)
    val headline = "$compactName ×${top.count}"
    val tier = WishQuality.from(top.quality)
    val hex = if (wish) tier?.ink else when (tier) {
        WishQuality.LIMIT -> "#D97706"
        WishQuality.GOLD -> "#C69516"
        WishQuality.RED -> "#D93025"
        WishQuality.BLUE -> "#006EFF"
        WishQuality.GREEN -> "#1A9862"
        WishQuality.GREY -> "#64748B"
        null -> null
    }
    return CloudTaskRewardHighlight(headline, tier?.label ?: defaultEmptyQualityTag, hex)
}

private val FALLBACK_REWARD_ITEM_REGEX = Regex("([^、，,；;（()）\\s]+?)(?:\\s+[xX]|\\s*×)\\s*(\\d+)(?!\\d)")
private val FALLBACK_PAREN_ITEMS_REGEX = Regex("[（(]([^）)]*(?:\\s+[xX]|×)\\s*\\d+[^）)]*)[）)]")

private fun resolveCloudTaskResultItems(itemsJson: String, fallbackText: String): List<CloudTaskResultItem> {
    val parsed = parseCloudTaskResultItems(itemsJson)
    if (parsed.isNotEmpty() || fallbackText.isBlank()) return parsed
    val scope = FALLBACK_PAREN_ITEMS_REGEX.find(fallbackText)?.groupValues?.getOrNull(1)
        ?: fallbackText.removePrefix("获得").trim()
    val merged = linkedMapOf<String, Long>()
    FALLBACK_REWARD_ITEM_REGEX.findAll(scope).forEach { match ->
        val name = match.groupValues[1].trim().take(80)
        val count = match.groupValues[2].toLongOrNull()?.coerceAtLeast(1L) ?: 1L
        if (name.isNotBlank()) merged[name] = (merged[name] ?: 0L) + count
    }
    return merged.map { (name, count) -> CloudTaskResultItem(name, "", count) }
}

internal data class RewardNameRun(val start: Int, val end: Int, val argb: Int?)

internal fun wishRewardNameRuns(text: String, itemsJson: String, dark: Boolean): List<RewardNameRun> =
    rewardNameRuns(text, parseCloudTaskResultItems(itemsJson)) { quality -> itemInk(quality, true, dark) }

private val ADJACENT_COUNT = Regex("""\s*[xX×]\s*(\d+)""")

private fun rewardNameRuns(text: String, items: List<CloudTaskResultItem>, colorOf: (String) -> Int?): List<RewardNameRun> {
    if (items.isEmpty() || text.isBlank()) return emptyList()
    val byName = items.groupBy { it.name }
    val names = byName.keys.sortedByDescending { it.length }
    return buildList {
        var offset = 0
        while (offset < text.length) {
            val name = names.firstOrNull { text.startsWith(it, offset) }
            if (name == null) { offset++; continue }
            val end = offset + name.length
            val candidates = byName.getValue(name)
            val count = ADJACENT_COUNT.matchAt(text, end)?.groupValues?.get(1)?.toLongOrNull()
            // A flat receipt cannot distinguish two same-name, same-count rewards of different qualities.
            val item = candidates.singleOrNull() ?: candidates.singleOrNull { it.count == count }
            add(RewardNameRun(offset, end, item?.let { colorOf(it.quality) }))
            offset = end
        }
    }
}

private fun cloudTaskItemsList(items: List<CloudTaskResultItem>, colorOf: (String) -> Int?): CloudTaskNotificationBody {
    val text = StringBuilder()
    val spans = mutableListOf<RewardNameRun>()
    items.forEachIndexed { index, item ->
        if (index > 0) text.append("、")
        val start = text.length
        text.append(item.name)
        val end = text.length
        colorOf(item.quality)?.let { spans += RewardNameRun(start, end, it) }
        text.append(" x").append(item.count)
    }
    return CloudTaskNotificationBody(text.toString(), spans)
}

private fun parseCloudTaskResultItems(itemsJson: String): List<CloudTaskResultItem> {
    if (itemsJson.isBlank()) return emptyList()
    val array = runCatching { JSONArray(itemsJson) }.getOrNull() ?: return emptyList()
    val merged = linkedMapOf<Pair<String, String>, Long>()
    for (index in 0 until array.length()) {
        val item = array.optJSONObject(index) ?: continue
        val name = item.optString("name").trim().take(80)
        if (name.isBlank()) continue
        val quality = normalizeQuality(item.optString("quality"))
        val count = item.optLong("count", 1L).coerceAtLeast(1L)
        val key = name to quality
        merged[key] = (merged[key] ?: 0L) + count
    }
    return merged.map { (key, count) -> CloudTaskResultItem(key.first, key.second, count) }
        .sortedWith(compareByDescending<CloudTaskResultItem> { qualityPriority(it.quality) }.thenBy { it.name })
}

// Normalize rank names from older local and cloud records to the host's quality colors.
private fun normalizeQuality(quality: String): String = when (quality.trim().uppercase()) {
    "红", "红色", "绝品", "传说" -> "RED"
    "彩", "彩色", "限定" -> "LIMIT"
    "橙", "橙色" -> "ORANGE"
    "金", "金色" -> "GOLD"
    "蓝", "蓝色", "精品" -> "BLUE"
    "绿", "绿色", "良品" -> "GREEN"
    "灰", "灰色", "普通", "GRAY" -> "GREY"
    else -> quality.trim().uppercase()
}

private fun qualityPriority(quality: String): Int = when (normalizeQuality(quality)) {
    "LIMIT" -> 60
    "GOLD" -> 50
    "RED" -> 40
    "BLUE" -> 30
    "GREEN" -> 20
    "GREY", "GRAY" -> 10
    else -> 0
}

// Keep inventory / pawn UI and its candidate ordering independent of the wish receipt.
private fun inventoryQuality(raw: String) = when (raw.trim()) {
    "橙", "橙色" -> "LIMIT"
    "彩", "彩色", "限定" -> ""
    else -> normalizeQuality(raw)
}

internal fun cloudTaskQualityColor(quality: String): Int? = when (inventoryQuality(quality)) {
    "LIMIT" -> 0xFFFF9800.toInt()
    "GOLD" -> 0xFFE0B84E.toInt()
    "RED" -> 0xFFF44336.toInt()
    "BLUE" -> 0xFF2196F3.toInt()
    "GREEN" -> 0xFF4CAF50.toInt()
    "GREY", "GRAY" -> 0xFF9E9E9E.toInt()
    else -> null
}

// The pawn candidate ordering predates wish presentation and is independent of it.
internal fun cloudTaskQualityPriority(quality: String): Int = qualityPriority(inventoryQuality(quality))
