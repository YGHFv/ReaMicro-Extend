package com.reamicro.fix.cloud.local

import org.json.JSONArray
import org.json.JSONObject

internal const val DAILY_LORE_DETAIL_KEY = "lore"

internal fun dailyLoreSnapshot(data: JSONObject, claimed: Boolean): JSONObject {
    val snapshot = JSONObject()
    for (key in DAILY_LORE_FIELDS) {
        if (data.has(key) && !data.isNull(key)) snapshot.put(key, data.get(key))
    }
    return snapshot.put("claimed", claimed)
}

internal fun dailyLoreRewardItems(data: JSONObject): JSONArray {
    val rewards = JSONArray()
    val experience = dailyLoreExperience(data)
    if (experience > 0L) rewards.put(rewardItem("阅历", "", experience))
    val coin = data.optLong("coin", 0L)
    if (coin > 0L) rewards.put(rewardItem("铜钱", "", coin))
    val gem = data.optLong("gem", 0L)
    if (gem > 0) rewards.put(rewardItem("彩筹", "", gem))
    val propName = data.optString("propName").trim()
    if (propName.isNotEmpty()) rewards.put(rewardItem(propName, data.optString("propQuality").trim(), 1L))
    return rewards
}

internal fun dailyLoreExperience(data: JSONObject): Long =
    if (data.has("yueli") && !data.isNull("yueli")) data.optLong("yueli", 0L) else data.optLong("exp", 0L)

private fun rewardItem(name: String, quality: String, count: Long): JSONObject =
    JSONObject().put("name", name).put("quality", quality).put("count", count)

private val DAILY_LORE_FIELDS = listOf(
    "id", "loreId", "title", "content", "category", "type", "quality", "level",
    "exp", "yueli", "coin", "gem", "propId", "propName", "propQuality",
    "startTime", "endTime", "endTimeString", "completeTime", "isFinish",
)
