package com.reamicro.fix.cloud.webdav

import android.content.Context
import java.net.URI
import java.net.URL
import java.util.Locale
import com.reamicro.fix.hook.webdav.*
import com.reamicro.fix.logging.logWebDav

internal fun cleartextHostOf(value: Any?): String =
    when (value) {
        null -> ""
        is URL -> value.host.orEmpty()
        is URI -> value.host.orEmpty()
        is String -> {
            val text = value.trim()
            if (text.isBlank()) {
                ""
            } else if (text.contains("://")) {
                runCatching { URI(text).host.orEmpty() }
                    .getOrDefault("")
                    .ifBlank { runCatching { URL(text).host.orEmpty() }.getOrDefault("") }
            } else {
                text.substringBefore('/').substringBefore(':').trim()
            }
        }
        else -> cleartextHostOf(value.toString())
    }

internal fun throwIfWebDavDownloadCancelled(token: CancellableWebDavDownload) {
    if (token.cancelRequested || Thread.currentThread().isInterrupted) {
        throw CloudDownloadCancelledException()
    }
    if (!com.reamicro.fix.hook.AccountHostRuntime.isCurrentStorage(token.storageIdentity)) {
        throw CloudDownloadCancelledException("账号已切换，已停止旧账号下载")
    }
}

internal fun webDavDownloadKey(path: String, name: String): String =
    normalizeWebDavPath(path.ifBlank { name })

internal fun webDavDownloadKey(
    identity: com.reamicro.fix.hook.AccountHostRuntime.Identity, path: String, name: String,
): String = "${identity.accountId}:${identity.generation}|${webDavDownloadKey(path, name)}"

internal fun syntheticWebDavBookEntry(path: String): WebDavEntry {
    val normalized = normalizeWebDavPath(path)
    val name = normalized.substringAfterLast('/').ifBlank { WEBDAV_TITLE }
    logWebDav("getInfo fallback synthetic path=$normalized")
    return WebDavEntry(
        name = name,
        path = normalized,
        isDirectory = false,
        size = 0L,
        updatedAt = System.currentTimeMillis(),
    )
}

internal fun webDavBookUrl(path: String): String =
    WEBDAV_SOURCE_PREFIX + normalizeWebDavPath(path)

internal fun hasWebDavLogin(context: Context?): Boolean {
    val prefs = webDavPrefs(context) ?: return false
    val hasCredentials = !prefs.getString(KEY_URL, "").isNullOrBlank() &&
        !prefs.getString(KEY_USERNAME, "").isNullOrBlank() &&
        !prefs.getString(KEY_PASSWORD, "").isNullOrBlank()
    return hasCredentials && prefs.getBoolean(KEY_AUTHORIZED, hasCredentials)
}

internal fun webDavPrefs(context: Context?): android.content.SharedPreferences? {
    val appContext = context ?: runCatching {
        Class.forName("android.app.ActivityThread")
            .getDeclaredMethod("currentApplication")
            .apply { isAccessible = true }
            .invoke(null) as? Context
    }.getOrNull()?.applicationContext
    return appContext?.getSharedPreferences(WEBDAV_PREFS, Context.MODE_PRIVATE)
}

internal fun webDavDisplayDir(path: String): String {
    val normalized = normalizeWebDavPath(path.ifBlank { "/" })
    if (normalized == "/") return ROOT_DIR_NAME
    return (ROOT_DIR_NAME + normalized)
        .trimEnd('/')
        .replace("/", " \u25cb ")
        .uppercase(Locale.ROOT)
}

internal fun childWebDavPath(parent: String, name: String): String {
    val cleanName = name.trim().trim('/')
    return normalizeWebDavPath("${normalizeWebDavPath(parent).trimEnd('/')}/$cleanName")
}

internal fun webDavPathArg(path: String): String =
    if (path.isBlank() || path == "root") "/" else normalizeWebDavPath(path)

internal fun parentWebDavPath(path: String): String {
    val normalized = normalizeWebDavPath(path)
    return normalized.substringBeforeLast('/', "").ifBlank { "/" }
}

internal fun normalizeWebDavPath(path: String): String {
    val trimmed = path.trim()
    if (trimmed.isBlank() || trimmed == "root") return "/"
    return "/" + trimmed.trim('/').replace(Regex("/{2,}"), "/")
}
