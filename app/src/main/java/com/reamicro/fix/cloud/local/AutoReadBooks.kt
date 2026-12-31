package com.reamicro.fix.cloud.local

import org.json.JSONArray
import org.json.JSONObject

internal const val RECENT_BOOK_COUNT = 15
internal const val RECENT_BOOK_ENDPOINT = "rest/reader/get-read-record-list-by-all"

internal fun recentBookRequest(count: Int, endpoint: String = RECENT_BOOK_ENDPOINT): JSONObject =
    JSONObject().put("pageNum", 1).put("pageSize", count).apply {
        if (endpoint == RECENT_BOOK_ENDPOINT) put("sortBy", 0)
    }

/** Only the recent-reading page is deduplicated and capped. Saved selections keep their full rotation. */
internal fun JSONArray.taskBooks(recentLimit: Int? = null): List<LocalTaskBook> = buildList {
    val seen = recentLimit?.let { hashSetOf<Long>() }
    for (index in 0 until length()) {
        val item = optJSONObject(index) ?: continue
        val id = item.nonNegativeLongOrNull("bookId") ?: continue
        if (id == 0L || seen?.add(id) == false) continue
        val name = (item.opt("name") as? String).orEmpty().ifBlank {
            (item.opt("bookName") as? String).orEmpty()
        }
        add(LocalTaskBook(id, name))
        if (size == recentLimit) break
    }
}

internal fun List<LocalTaskBook>.toTaskBooksJson(): JSONArray =
    JSONArray(map { JSONObject().put("bookId", it.bookId).put("name", it.name) })
