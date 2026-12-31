package com.reamicro.fix.cloud.api

import com.reamicro.fix.cloud.local.AutoReadTimeLock
import com.reamicro.fix.cloud.local.nonNegativeLongOrNull
import org.json.JSONArray
import org.json.JSONObject

data class CloudTask(
    val id: String,
    val taskType: String,
    val credentialId: String,
    val status: String,
    val enabled: Boolean,
    val timeOfDay: String,
    val durationMinutes: Int,
    val dailyDrawLimit: Int,
    val books: List<CloudTaskBook>,
    val nextRunAt: Long,
    val lastMessage: String,
    val executionMode: String,
    val merchantAutoComplete: Boolean = false,

    val blessingType: String = "",
    val merchantCityCode: String = "",
    val merchantPrincipal: Long = 0L,
    val merchantTransportId: Long? = null,
)

data class CloudTaskBook(
    val bookId: Long,
    val name: String,
)

data class ReaMicroCredential(
    val id: String,
    val label: String,
    val accountId: String,
    val updatedAt: Long,
    val lastVerifyMessage: String,
)

class CloudTaskManager(client: ApiServerClient) {
    private val client = client.snapshot()

    fun create(taskType: String, scheduleSeconds: Long, request: JSONObject = JSONObject()): CloudTask {
        val body = JSONObject()
            .put("taskType", taskType)
            .put("executionMode", cloudTaskExecutionMode(taskType))
            .put("schedule", JSONObject().put("intervalSeconds", scheduleSeconds.coerceAtLeast(60)))
            .put("request", request)
        return parseCloudTask(client.createTask(body).taskData())
    }

    fun saveAutomation(
        taskType: String,
        enabled: Boolean,
        credentialId: String,
        timeOfDay: String,
        request: JSONObject = JSONObject(),
    ): CloudTask {
        val body = JSONObject()
            .put("executionMode", cloudTaskExecutionMode(taskType))
            .put("enabled", enabled)
            .put("schedule", cloudAutomationSchedule(taskType, timeOfDay))
            .put("request", request.put("credentialId", credentialId))
        val existing = list().firstOrNull { it.taskType == taskType && it.credentialId == credentialId }
        val response = if (existing == null) {
            client.createTask(body.put("taskType", taskType))
        } else {
            client.configureTask(existing.id, body)
        }
        val saved = response.confirmedTask(existing?.id, enabled)
        check(saved.taskType == taskType && saved.credentialId == credentialId) {
            "云端返回的任务或账号不符，请刷新任务列表"
        }
        if (taskType == AutoReadTimeLock.TASK_TYPE) {
            val books = request.optJSONArray("books")
            check(saved.books.size == (books?.length() ?: 0) && saved.books.indices.all { index ->
                saved.books[index].bookId == books?.optJSONObject(index)?.nonNegativeLongOrNull("bookId")
            }) { "云端返回的书单与所选书籍不符，请刷新任务列表" }
        }
        return saved
    }

    fun list(): List<CloudTask> {
        // Only an explicit empty list means there is no existing task to update.
        val items = client.listTasks().taskData().optJSONArray("items") ?: error("未收到云端任务列表，请刷新后重试")
        return List(items.length()) { index ->
            val item = items.optJSONObject(index) ?: error("云端任务列表不完整，请刷新后重试")
            parseCloudTask(item)
        }
    }

    fun pause(id: String) = client.taskAction(id, "pause").confirmedTask(id, false)
    fun resume(id: String) = client.taskAction(id, "resume").confirmedTask(id, true)
    fun cancel(id: String) = parseCloudTask(client.taskAction(id, "cancel").taskData())

    fun runNow(id: String) = parseCloudTask(client.taskAction(id, "run").taskData())

    fun credentials(): List<ReaMicroCredential> {
        val items = client.listReaMicroCredentials().taskData().optJSONArray("items") ?: error("未收到云端账号列表，请刷新后重试")
        return List(items.length()) { index ->
            val item = items.optJSONObject(index) ?: error("云端账号列表不完整，请刷新后重试")
            item.credential()
        }
    }

    fun uploadCredential(token: String, label: String, accountId: String = ""): ReaMicroCredential {
        val root = client.saveReaMicroCredential(JSONObject()
            .put("token", token)
            .put("label", label)
            .put("accountId", accountId))
        val credential = root.taskData().credential()
        check(accountId.isBlank() || credential.accountId == accountId) { "云端返回的账号不符，请刷新任务列表" }
        return credential
    }
}

private fun JSONObject.taskData(): JSONObject {
    when (optString("code", "OK")) {
        "OK", "200", "0" -> return optJSONObject("data") ?: this
        else -> error(optString("message").ifBlank { "云端请求失败，请刷新任务列表" })
    }
}

private fun JSONObject.credential(): ReaMicroCredential {
    val id = opt("id") as? String
    check(!id.isNullOrBlank()) { "未收到云端账号凭据，请刷新任务列表" }
    return ReaMicroCredential(
        id = id,
        label = optString("label", "阅微账号"),
        accountId = optString("accountId"),
        updatedAt = optLong("updatedAt"),
        lastVerifyMessage = optString("lastVerifyMessage"),
    )
}

private fun JSONObject.confirmedTask(expectedId: String?, enabled: Boolean): CloudTask {
    val data = taskData()
    val task = parseCloudTask(data)
    check((expectedId == null || task.id == expectedId) && data.opt("enabled") == enabled) {
        "云端返回的任务或启用状态不符，请刷新任务列表"
    }
    return task
}

internal fun cloudTaskExecutionMode(@Suppress("UNUSED_PARAMETER") taskType: String): String = "server"

internal fun cloudAutomationSchedule(taskType: String, timeOfDay: String): JSONObject =
    when (taskType) {
        "yeshe_draw_card" -> JSONObject().put("event", "yeshe_checkin_reward_claimed")

        "traveling_merchant" -> JSONObject().put("intervalSeconds", TRAVELING_MERCHANT_POLL_SECONDS)
        else -> JSONObject()
            .put("intervalSeconds", 86_400)
            .put("timeOfDay", timeOfDay)
            .put("timezoneOffsetMinutes", 480)
    }

internal const val TRAVELING_MERCHANT_POLL_SECONDS = 4L * 3_600L

private fun parseCloudTask(data: JSONObject): CloudTask {
    val id = data.opt("id") as? String
    val taskType = data.opt("taskType") as? String
    check(!id.isNullOrBlank() && !taskType.isNullOrBlank()) { "云端任务信息不完整，请刷新任务列表" }
    val configuration = data.optJSONObject("configuration") ?: JSONObject()
    val booksJson = configuration.optJSONArray("books") ?: JSONArray()
    val books = (0 until booksJson.length()).mapNotNull { index ->
        val item = booksJson.optJSONObject(index) ?: return@mapNotNull null
        val bookId = item.nonNegativeLongOrNull("bookId") ?: item.nonNegativeLongOrNull("cloudBookId") ?: return@mapNotNull null
        if (bookId <= 0L) return@mapNotNull null
        CloudTaskBook(
            bookId = bookId,
            name = (item.opt("name") as? String).orEmpty().ifBlank { (item.opt("bookName") as? String).orEmpty() },
        )
    }
    return CloudTask(
        id = id,
        taskType = taskType,
        credentialId = data.optString("credentialId"),
        status = data.optString("status"),
        enabled = data.optBoolean("enabled", false),
        timeOfDay = data.optJSONObject("schedule")?.optString("timeOfDay").orEmpty(),
        durationMinutes = configuration.optInt("durationMinutes", 30).coerceIn(1, 720),
        dailyDrawLimit = configuration.optInt("dailyLimit", 3).coerceIn(0, 20),
        books = books,
        nextRunAt = data.optLong("nextRunAt", 0L),
        lastMessage = data.optString("lastMessage"),
        executionMode = data.optString("executionMode", "server"),
        merchantAutoComplete = configuration.optBoolean("merchantAutoComplete", false),
        blessingType = configuration.optString("blessingType").trim().uppercase(),
        merchantCityCode = configuration.optString("merchantCityCode"),
        merchantPrincipal = configuration.optLong("merchantPrincipal", 0L).coerceAtLeast(0L),
        // Older servers returned 0 for both an omitted preference and an explicit zero.
        merchantTransportId = configuration.opt("merchantTransportId")?.toString()?.toLongOrNull()?.takeIf {
            it > 0L || it == 0L && configuration.optBoolean("merchantTransportSpecified")
        },
    )
}
