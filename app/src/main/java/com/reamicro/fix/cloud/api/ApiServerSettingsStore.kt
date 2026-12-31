package com.reamicro.fix.cloud.api

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.security.KeyStore
import org.json.JSONArray
import org.json.JSONObject
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class ApiServerSettingsStore(private val contextProvider: () -> Context?) {
    fun get(): ApiServerSettings = synchronized(WRITE_LOCK) {
        val prefs = prefs() ?: return ApiServerSettings()
        ApiServerSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            baseUrl = prefs.getString(KEY_BASE_URL, "").orEmpty(),
            authMode = ApiAuthMode.fromWireValue(prefs.getString(KEY_AUTH_MODE, null)),
            apiKey = decrypt(prefs.getString(KEY_API_KEY, null)),
            accountName = prefs.getString(KEY_ACCOUNT_NAME, "").orEmpty(),
            accountPassword = decrypt(prefs.getString(KEY_ACCOUNT_PASSWORD, null)),
            hostAccountId = prefs.getString(KEY_HOST_ACCOUNT_ID, "").orEmpty(),
            allowHttp = prefs.getBoolean(KEY_ALLOW_HTTP, false),
            timeoutSeconds = prefs.getInt(KEY_TIMEOUT_SECONDS, 8).coerceIn(5, 60),
            autoCheckUpdates = prefs.getBoolean(KEY_AUTO_CHECK_UPDATES, true),
            updateChannel = ApiUpdateChannel.fromWireValue(prefs.getString(KEY_UPDATE_CHANNEL, null)),
        )
    }

    fun save(settings: ApiServerSettings) {
        synchronized(WRITE_LOCK) {
            val preferences = prefs() ?: error("API 服务器设置尚未就绪")
            val normalizedUrl = settings.baseUrl.trim().removeSuffix("/")
            // Finish both encryptions before editing preferences so a keystore failure cannot erase the saved login.
            val encryptedKey = encrypt(settings.apiKey)
            val encryptedPassword = encrypt(settings.accountPassword)
            check(preferences.edit()
                .putBoolean(KEY_ENABLED, settings.enabled)
                .putString(KEY_BASE_URL, normalizedUrl)
                .putString(KEY_AUTH_MODE, settings.authMode.wireValue)
                .putString(KEY_API_KEY, encryptedKey)
                .putString(KEY_ACCOUNT_NAME, settings.accountName.trim())
                .putString(KEY_ACCOUNT_PASSWORD, encryptedPassword)
                .putString(KEY_HOST_ACCOUNT_ID, settings.hostAccountId.trim())
                .putBoolean(KEY_ALLOW_HTTP, settings.allowHttp)
                .putInt(KEY_TIMEOUT_SECONDS, settings.timeoutSeconds.coerceIn(5, 60))
                .putBoolean(KEY_AUTO_CHECK_UPDATES, settings.autoCheckUpdates)
                .putString(KEY_UPDATE_CHANNEL, settings.updateChannel.wireValue)
                .commit()) { "API 服务器设置保存失败" }
        }
    }

    fun bindHostAccount(accountId: String) = synchronized(WRITE_LOCK) {
        val preferences = prefs() ?: error("API 服务器设置尚未就绪")
        check(preferences.edit().putString(KEY_HOST_ACCOUNT_ID, accountId.trim()).commit()) { "API 服务器账号绑定保存失败" }
    }

    fun clearCredentials() = synchronized(WRITE_LOCK) {
        val preferences = prefs() ?: return@synchronized
        check(preferences.edit().remove(KEY_API_KEY).remove(KEY_ACCOUNT_PASSWORD).commit()) {
            "API 服务器凭据清除失败"
        }
    }

    fun cacheMeta(meta: ApiServerMeta, request: ApiServerSettings) {
        val json = JSONObject()
            .put("requestIdentity", request.requestIdentity())
            .put("apiVersion", meta.apiVersion)
            .put("serverId", meta.serverId)
            .put("features", JSONArray(meta.features.toList()))
            .put("authModes", JSONArray(meta.authModes.map(ApiAuthMode::wireValue)))
            .put("minModuleVersion", meta.minModuleVersion)
            .put("serverTime", meta.serverTime)
            .put("signingPublicKey", meta.signingPublicKey)
            .put("authRequired", meta.authRequired)
        synchronized(WRITE_LOCK) {
            // A slow response from the previous server must not evict the current metadata.
            if (get().requestIdentity() == request.requestIdentity()) {
                prefs()?.edit()?.putString(KEY_CACHED_META, json.toString())?.apply()
            }
        }
    }

    private fun prefs(): SharedPreferences? =
        contextProvider()?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    internal class TaskSnapshot(
        val settings: ApiServerSettings,
        val accountBound: Boolean,
        val isCurrent: () -> Boolean,
    )

    /** Bind and capture the request under one lock. Only the stored values outlive the request. */
    internal fun taskSnapshot(accountId: String, bindAccount: Boolean = false): TaskSnapshot = synchronized(WRITE_LOCK) {
        val stored = get()
        val changed = stored.hostAccountId != accountId
        val bind = bindAccount && changed && stored.enabled && stored.baseUrl.isNotBlank()
        if (bind) bindHostAccount(accountId)
        val request = if (changed) stored.copy(hostAccountId = accountId) else stored
        val preferences = prefs()
        val original = preferences?.all.orEmpty()
        TaskSnapshot(request, bind) {
            // HTTP checks run while streaming. Avoid reopening the keystore on each chunk.
            val current = preferences?.all.orEmpty()
            current == original || current - KEY_CACHED_META == original - KEY_CACHED_META
        }
    }

    /** 跨设备备份先解开本机 Keystore，外层账号信封负责传输加密。 */
    internal fun portableSyncValues(): Map<String, Any?> = synchronized(WRITE_LOCK) {
        val values = prefs()?.all.orEmpty().toMutableMap().apply { remove(KEY_CACHED_META) }
        for (name in listOf(KEY_API_KEY, KEY_ACCOUNT_PASSWORD)) {
            val encrypted = values[name] as? String ?: continue
            val plain = decrypt(encrypted)
            check(encrypted.isBlank() || plain.isNotBlank()) { "API 凭据无法解密，未生成备份" }
            values[name] = plain
        }
        values
    }

    /** 在任何本机写入前准备新设备的密文，失败时保持原配置。 */
    internal fun preparePortableSyncValues(values: Map<String, Any>): Map<String, Any> = synchronized(WRITE_LOCK) {
        values.mapValues { (name, value) ->
            if (name in listOf(KEY_API_KEY, KEY_ACCOUNT_PASSWORD)) encrypt(value as String) else value
        }
    }

    private fun encrypt(value: String): String {
        if (value.isBlank()) return ""
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val body = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(ByteBuffer.allocate(4 + iv.size + body.size).apply {
                putInt(iv.size)
                put(iv)
                put(body)
            }.array(), Base64.NO_WRAP)
        }.getOrElse { throw IllegalStateException("API 服务器凭据加密失败，已保留原设置", it) }
    }

    private fun decrypt(value: String?): String {
        if (value.isNullOrBlank()) return ""
        return runCatching {
            val bytes = Base64.decode(value, Base64.NO_WRAP)
            val buffer = ByteBuffer.wrap(bytes)
            val ivSize = buffer.int
            require(ivSize in 12..32)
            val iv = ByteArray(ivSize).also(buffer::get)
            val body = ByteArray(buffer.remaining()).also(buffer::get)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(body), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply {
            init(KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build())
        }.generateKey()
    }

    companion object {
        private val WRITE_LOCK = Any()
        const val PREFS_NAME = "reamicro_api_server"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_AUTH_MODE = "auth_mode"
        private const val KEY_API_KEY = "api_key"
        private const val KEY_ACCOUNT_NAME = "account_name"
        private const val KEY_ACCOUNT_PASSWORD = "account_password"
        private const val KEY_HOST_ACCOUNT_ID = "host_account_id"
        private const val KEY_ALLOW_HTTP = "allow_http"
        private const val KEY_TIMEOUT_SECONDS = "timeout_seconds"
        private const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
        private const val KEY_UPDATE_CHANNEL = "update_channel"
        private const val KEY_CACHED_META = "cached_meta"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "reamicro-api-server-credentials"
    }
}
