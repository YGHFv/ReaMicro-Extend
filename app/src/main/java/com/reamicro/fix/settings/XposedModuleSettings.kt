package com.reamicro.fix.settings

import android.content.Context
import android.content.SharedPreferences
import com.reamicro.fix.logging.ModuleLogState
import com.reamicro.fix.xposed.HookRuntime
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject

class XposedModuleSettings(
    private val contextProvider: () -> Context? = { null },
) {
    @Volatile var onModuleEnabledChanged: ((Boolean) -> Unit)? = null
    @Volatile var onModuleExecutionInvalidated: (() -> Unit)? = null
    @Volatile var onFontSettingsChanged: (() -> Unit)? = null
    private var lastModuleEnabled: Boolean? = null
    @Volatile private var attachedContext: Context? = null
    private val snapshotCache = PreferenceSnapshotCache<ModuleSettingsSnapshot>()
    private val fontSettingsCache = PreferenceSnapshotCache<FontSettingsSnapshot>()
    @Volatile private var cachedDialogueHighlightSettings: ReaderDialogueHighlightSettingsSnapshot? = null
    @Volatile private var cachedDialogueHighlightSettingsAtMs: Long = 0L
    @Volatile private var cachedHighlightSettings: ReaderHighlightSettingsSnapshot? = null
    @Volatile private var cachedHighlightSettingsAtMs: Long = 0L
    private val highlightConfigCache = HighlightConfigCache<ReaderHighlightSettingsSnapshot>()
    @Volatile private var observedPrefs: SharedPreferences? = null
    private val preferenceHandler = com.reamicro.fix.reload.ModuleResources.handler(android.os.Looper.getMainLooper())
    private val notifyPreferenceChange = Runnable { ReaderHighlightBookContext.refreshRequester?.invoke("highlight-preferences") }
    private val pendingChanges = ThreadLocal<MutableSet<String?>>()
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        val pending = pendingChanges.get()
        if (pending != null) pending.add(key) else preferenceChanged(prefs, key)
    }

    private fun preferenceChanged(prefs: SharedPreferences, key: String?) {
        snapshotCache.clear()
        fontSettingsCache.clear()
        if (key == null || key in FONT_SETTING_KEYS) {
            preferenceHandler.post {
                runCatching { onFontSettingsChanged?.invoke() }
                    .onFailure { HookRuntime.logError("ReaMicro font preview refresh failed", it) }
            }
        }
        if (key == null || key == ModuleSettings.KEY_MODULE_ENABLED) {
            publishModuleEnabled(synchronized(prefs) {
                prefs.getBoolean(ModuleSettings.KEY_MODULE_ENABLED, ModuleSettings.DEFAULT_MODULE_ENABLED)
            })
        }
        if (HighlightPreferencePolicy.affectsReader(key)) {
            ReaderHighlightBookContext.bumpVersion("highlight-preferences", requestRefresh = false)
            preferenceHandler.removeCallbacks(notifyPreferenceChange)
            preferenceHandler.post(notifyPreferenceChange)
        }
    }
    @Volatile private var lastLogKey: String = ""

    fun closeForReload() {
        observedPrefs?.unregisterOnSharedPreferenceChangeListener(preferenceListener)
        observedPrefs = null
        preferenceHandler.removeCallbacksAndMessages(null)
        attachedContext = null
        snapshotCache.clear()
        fontSettingsCache.clear()
        onModuleEnabledChanged = null
        onModuleExecutionInvalidated = null
        onFontSettingsChanged = null
        synchronized(this) { lastModuleEnabled = null }
    }

    private fun publishModuleEnabled(enabled: Boolean) {
        synchronized(this) {
            HookRuntime.setFeaturesEnabled(enabled)
            if (lastModuleEnabled == enabled) return
            lastModuleEnabled = enabled
            if (!enabled) {
                runCatching { onModuleExecutionInvalidated?.invoke() }
                    .onFailure { HookRuntime.logError("ReaMicro module execution invalidation failed", it) }
            }
            val listener = onModuleEnabledChanged ?: return
            // Publish in the same order as the synchronous invalidations, including background writers.
            preferenceHandler.post {
                runCatching { listener(enabled) }
                    .onFailure { HookRuntime.logError("ReaMicro module activation listener failed", it) }
            }
        }
    }

    fun attachContext(context: Context) {
        highlightConfigCache.clear()
        attachedContext = context.applicationContext ?: context
        snapshotCache.clear()
        fontSettingsCache.clear()
        cachedDialogueHighlightSettings = null
        cachedDialogueHighlightSettingsAtMs = 0L
        cachedHighlightSettings = null
        cachedHighlightSettingsAtMs = 0L
        publishModuleEnabled(snapshot().moduleEnabled)
    }

    fun snapshot(): ModuleSettingsSnapshot {
        return snapshotCache.getOrBuild {
            prefs()?.let { store -> synchronized(store) { readSnapshot(store) } }?.also { snapshot ->
                ModuleLogState.conciseLogEnabled = snapshot.conciseLogEnabled
                logSnapshot(snapshot)
            }
        } ?: ModuleSettingsSnapshot()
    }

    fun setModuleEnabled(enabled: Boolean): Boolean {
        return runCatching {
            commitSettings(ModuleSettings.KEY_MODULE_ENABLED to enabled)
            val actual = snapshot().moduleEnabled
            publishModuleEnabled(actual)
            actual == enabled
        }.onFailure { HookRuntime.logError("ReaMicro activation setting save failed", it) }.getOrDefault(false)
    }

    fun setApiDebugUnlocked(unlocked: Boolean) {
        putBoolean(ModuleSettings.KEY_API_DEBUG_UNLOCKED, unlocked)
    }

    fun setAssociationManualEditEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_ASSOCIATION_MANUAL_EDIT_ENABLED, enabled)
    }

    fun setAssociationManualEditUnlocked(unlocked: Boolean): Boolean {
        val unlock = ModuleSettings.KEY_ASSOCIATION_MANUAL_EDIT_UNLOCKED to unlocked
        return runCatching {
            if (unlocked) commitSettings(unlock)
            else commitSettings(unlock, ModuleSettings.KEY_ASSOCIATION_MANUAL_EDIT_ENABLED to false)
        }.onFailure { HookRuntime.logError("ReaMicro manual edit setting save failed", it) }.isSuccess
    }

    fun setAssociationUnlinkEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_ASSOCIATION_UNLINK_ENABLED, enabled)
    }

    fun setAssociationCoverFixEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_ASSOCIATION_COVER_FIX_ENABLED, enabled)
    }

    fun setReaderAutoPageEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_READER_AUTO_PAGE_ENABLED, enabled)
    }

    fun setReaderPageAnimationEnabled(enabled: Boolean) = putBoolean(ModuleSettings.KEY_READER_PAGE_ANIMATION_ENABLED, enabled)
    fun setHomeDefaultPageEnabled(enabled: Boolean) = putBoolean(ModuleSettings.KEY_HOME_DEFAULT_PAGE_ENABLED, enabled)
    fun setOnlineDiscoverEnabled(enabled: Boolean) = putBoolean(ModuleSettings.KEY_ONLINE_DISCOVER_ENABLED, enabled)
    fun setBookLocalExportEnabled(enabled: Boolean) = putBoolean(ModuleSettings.KEY_BOOK_LOCAL_EXPORT_ENABLED, enabled)
    fun setAccountPreferenceRestoreEnabled(enabled: Boolean) = putBoolean(ModuleSettings.KEY_ACCOUNT_PREFERENCE_RESTORE_ENABLED, enabled)
    fun setAccountSwitchEntryEnabled(enabled: Boolean) = putBoolean(ModuleSettings.KEY_ACCOUNT_SWITCH_ENTRY_ENABLED, enabled)

    fun setReaderOverwriteCheckEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_READER_OVERWRITE_CHECK_ENABLED, enabled)
    }

    fun setReaderEditOverwriteEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_READER_EDIT_OVERWRITE_ENABLED, enabled)
    }

    fun setReaderDictionaryEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_READER_DICTIONARY_ENABLED, enabled)
    }

    fun setReaderCompactSelectionMenuEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_READER_COMPACT_SELECTION_MENU_ENABLED, enabled)
    }

    fun setReaderDialogueHighlightEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_READER_DIALOGUE_HIGHLIGHT_ENABLED, enabled)
        notifyReaderHighlightChanged("dialogue-highlight-enabled")
    }

    fun setReaderSelectionHighlightEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_READER_SELECTION_HIGHLIGHT_ENABLED, enabled)
    }

    fun setReaderHighlightPerformanceLogEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_READER_HIGHLIGHT_PERFORMANCE_LOG_ENABLED, enabled)
    }

    fun setConciseLogEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_CONCISE_LOG_ENABLED, enabled)
    }

    fun setInlineSearchIconEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_INLINE_SEARCH_ICON_ENABLED, enabled)
    }

    fun setFontSettingsEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_FONT_SETTINGS_ENABLED, enabled)
    }

    fun setAccountExportEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_ACCOUNT_EXPORT_ENABLED, enabled)
    }

    fun setAccountCacheCleanupEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_ACCOUNT_CACHE_CLEANUP_ENABLED, enabled)
    }

    fun setEditFileEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_EDIT_FILE_ENABLED, enabled)
    }

    fun setCloudWebDavEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_CLOUD_WEBDAV_ENABLED, enabled)
    }

    fun setCloudSyncExtensionEnabled(enabled: Boolean) {
        val store = checkNotNull(prefs()) { "设置不可用" }
        val webDav = ModuleSettings.KEY_CLOUD_SYNC_EXTENSION_ENABLED to enabled
        synchronized(store) {
            if (store.contains(ModuleSettings.KEY_CLOUD_GITHUB_SYNC_ENABLED)) commitSettings(webDav)
            else commitSettings(webDav, ModuleSettings.KEY_CLOUD_GITHUB_SYNC_ENABLED to
                store.getBoolean(webDav.first, ModuleSettings.DEFAULT_CLOUD_SYNC_EXTENSION_ENABLED))
        }
    }

    fun setCloudGitHubSyncEnabled(enabled: Boolean) =
        putBoolean(ModuleSettings.KEY_CLOUD_GITHUB_SYNC_ENABLED, enabled)

    fun setSyncBookLimitEnabled(enabled: Boolean) =
        putBoolean(ModuleSettings.KEY_SYNC_BOOK_LIMIT_ENABLED, enabled)

    fun setSyncBookLimit(value: Int) {
        require(value in 1..ModuleSettings.MAX_SYNC_BOOK_LIMIT) { "同步图书数量超出范围" }
        commitSettings(ModuleSettings.KEY_SYNC_BOOK_LIMIT to value)
    }

    fun setCloudLocalLibraryEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_CLOUD_LOCAL_LIBRARY_ENABLED, enabled)
    }

    fun setCloudExtendedDisplayEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_CLOUD_EXTENDED_DISPLAY_ENABLED, enabled)
    }

    fun setCloudDownloadCancelEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_CLOUD_DOWNLOAD_CANCEL_ENABLED, enabled)
    }

    fun setRotationAutoEnabled(enabled: Boolean) {
        putExclusiveRotationBase(ModuleSettings.KEY_ROTATION_AUTO_ENABLED, enabled)
    }

    fun setRotationPortraitLockEnabled(enabled: Boolean) {
        putExclusiveRotationBase(ModuleSettings.KEY_ROTATION_PORTRAIT_LOCK_ENABLED, enabled)
    }

    fun setRotationLandscapeLockEnabled(enabled: Boolean) {
        putExclusiveRotationBase(ModuleSettings.KEY_ROTATION_LANDSCAPE_LOCK_ENABLED, enabled)
    }

    fun setRotationReverseEnabled(enabled: Boolean) {
        putBoolean(ModuleSettings.KEY_ROTATION_REVERSE_ENABLED, enabled)
    }

    fun setProfileBackgroundEnabled(enabled: Boolean) {
        if (enabled) commitSettings(ModuleSettings.KEY_PROFILE_BACKGROUND_ENABLED to true, ModuleSettings.KEY_PROFILE_BACKGROUND_USE_IMAGE to true)
        else putBoolean(ModuleSettings.KEY_PROFILE_BACKGROUND_ENABLED, false)
    }

    fun setProfileBackgroundUseImage(useImage: Boolean) {
        putBoolean(ModuleSettings.KEY_PROFILE_BACKGROUND_USE_IMAGE, useImage)
    }

    fun setProfileBackgroundImage(path: String) {
        putString(ModuleSettings.KEY_PROFILE_BACKGROUND_IMAGE, path)
    }

    fun setProfileBackgroundImageUrl(url: String) {
        putString(ModuleSettings.KEY_PROFILE_BACKGROUND_IMAGE_URL, url.trim())
    }

    fun setProfileBackgroundCropPosition(position: String) {
        putString(ModuleSettings.KEY_PROFILE_BACKGROUND_CROP_POSITION, normalizeProfileBackgroundCropPosition(position))
    }

    fun setProfileBackgroundDisplayMode(mode: String) {
        putString(ModuleSettings.KEY_PROFILE_BACKGROUND_DISPLAY_MODE, normalizeProfileBackgroundDisplayMode(mode))
    }

    fun setProfileBackgroundCardTransparency(value: Int) {
        putInt(ModuleSettings.KEY_PROFILE_BACKGROUND_CARD_TRANSPARENCY, normalizePercent(value))
    }

    fun setAssociationSearchSourceEnabled(groupId: String, enabled: Boolean) {
        putBoolean(ModuleSettings.searchSourceKey(groupId), enabled)
    }

    fun setOnlineSourceEnabled(sourceId: String, enabled: Boolean) {
        putBoolean(ModuleSettings.onlineSourceKey(sourceId), enabled)
    }

    fun isOnlineSourceEnabled(sourceId: String): Boolean =
        prefs()?.getBoolean(ModuleSettings.onlineSourceKey(sourceId), false) ?: false

    fun fontSettings(): FontSettingsSnapshot {
        return fontSettingsCache.getOrBuild {
            val prefs = prefs() ?: return@getOrBuild null
            FontSettingsSnapshot(
                globalFamily = prefs.getString(ModuleSettings.KEY_FONT_GLOBAL_FAMILY, "").orEmpty(),
                songMapping = prefs.getString(ModuleSettings.KEY_FONT_MAPPING_SONG, "").orEmpty(),
                kaiMapping = prefs.getString(ModuleSettings.KEY_FONT_MAPPING_KAI, "").orEmpty(),
            )
        } ?: FontSettingsSnapshot()
    }

    fun refreshFontSettings(): FontSettingsSnapshot {
        fontSettingsCache.clear()
        return fontSettings()
    }

    fun setFontGlobalFamily(family: String) {
        commitSettings(ModuleSettings.KEY_FONT_GLOBAL_FAMILY to family)
        fontSettingsCache.clear()
    }

    fun setFontSongMapping(family: String) {
        commitSettings(ModuleSettings.KEY_FONT_MAPPING_SONG to family)
        fontSettingsCache.clear()
    }

    fun setFontKaiMapping(family: String) {
        commitSettings(ModuleSettings.KEY_FONT_MAPPING_KAI to family)
        fontSettingsCache.clear()
    }

    fun dialogueHighlightSettings(): ReaderDialogueHighlightSettingsSnapshot {
        val defaultStyle = highlightSettings().styleById(ModuleSettings.DEFAULT_READER_HIGHLIGHT_STYLE_ID)
        return ReaderDialogueHighlightSettingsSnapshot(
            color = defaultStyle.color,
            fontFamily = defaultStyle.fontFamily,
        )
    }

    @Synchronized
    fun highlightSettings(): ReaderHighlightSettingsSnapshot {
        val now = System.currentTimeMillis()
        val prefs = prefs() ?: return ReaderHighlightSettingsSnapshot()
        val input = listOf(
            ModuleSettings.KEY_READER_HIGHLIGHT_STYLES, ModuleSettings.KEY_READER_HIGHLIGHT_RULES,
            ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_LIGHT_STYLE_ID, ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_DARK_STYLE_ID,
            ModuleSettings.KEY_READER_HIGHLIGHT_BOOK_GLOBAL_RULES, ModuleSettings.KEY_READER_DIALOGUE_HIGHLIGHT_COLOR,
            ModuleSettings.KEY_READER_DIALOGUE_HIGHLIGHT_FONT,
        ).map { prefs.getString(it, null) }
        // 比较实际配置而非时间，备份恢复、迁移和不同入口写入也不会永久命中旧快照。
        return highlightConfigCache.get(input) {
        val color = normalizeHighlightColor(
            prefs.getString(
                ModuleSettings.KEY_READER_DIALOGUE_HIGHLIGHT_COLOR,
                ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR,
            ).orEmpty(),
        )
        val fontFamily = prefs.getString(
            ModuleSettings.KEY_READER_DIALOGUE_HIGHLIGHT_FONT,
            ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_FONT,
        ).orEmpty()
        val styles = readHighlightStyles(prefs, color, fontFamily)
        val defaultLightStyleId = validHighlightStyleId(
            prefs.getString(ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_LIGHT_STYLE_ID, "").orEmpty(),
            styles,
            ModuleSettings.DEFAULT_READER_HIGHLIGHT_LIGHT_STYLE_ID,
        )
        val defaultDarkStyleId = validHighlightStyleId(
            prefs.getString(ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_DARK_STYLE_ID, "").orEmpty(),
            styles,
            ModuleSettings.DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID,
        )
        ReaderHighlightSettingsSnapshot(
            styles = styles,
            rules = readHighlightRules(prefs, defaultLightStyleId, defaultDarkStyleId),
            defaultLightStyleId = defaultLightStyleId,
            defaultDarkStyleId = defaultDarkStyleId,
            bookGlobalRules = readBookGlobalRules(prefs),
        ).also {
            cachedHighlightSettings = it
            cachedHighlightSettingsAtMs = now
        }
        }
    }

    fun setReaderDialogueHighlightColor(color: String) {
        updateDefaultHighlightStyle { style -> style.copy(color = normalizeHighlightColor(color)) }
    }

    fun setReaderDialogueHighlightFontFamily(family: String) {
        updateDefaultHighlightStyle { style -> style.copy(fontFamily = family) }
    }

    fun setReaderHighlightStyle(style: ReaderHighlightStyle) =
        setReaderHighlightStyle(style, asLightDefault = false, asDarkDefault = false)

    fun setReaderHighlightStyle(style: ReaderHighlightStyle, asLightDefault: Boolean, asDarkDefault: Boolean) {
        val next = highlightSettings().withSavedStyle(normalizeSavedHighlightStyle(style), asLightDefault, asDarkDefault)
        // 新样式与默认引用一起落盘，避免默认引用指向尚未保存的样式。
        val changes = buildList<Pair<String, Any>> {
            add(ModuleSettings.KEY_READER_HIGHLIGHT_STYLES to encodeHighlightStyles(next.styles))
            if (asLightDefault) add(ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_LIGHT_STYLE_ID to next.defaultLightStyleId)
            if (asDarkDefault) add(ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_DARK_STYLE_ID to next.defaultDarkStyleId)
        }
        commitSettings(*changes.toTypedArray())
        notifyReaderHighlightChanged("highlight-style")
    }

    fun removeReaderHighlightStyle(styleId: String) {
        val normalizedStyleId = normalizeHighlightStyleId(styleId)
        if (normalizedStyleId in builtinReaderHighlightStyleIds()) return
        val current = highlightSettings()
        val nextStyles = current.styles.filterNot { it.id == normalizedStyleId }
        val nextDefaultLightStyleId = current.defaultLightStyleId
            .takeIf { it != normalizedStyleId && nextStyles.any { style -> style.id == it } }
            ?: ModuleSettings.DEFAULT_READER_HIGHLIGHT_LIGHT_STYLE_ID
        val nextDefaultDarkStyleId = current.defaultDarkStyleId
            .takeIf { it != normalizedStyleId && nextStyles.any { style -> style.id == it } }
            ?: ModuleSettings.DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID
        val nextRules = current.rules.map { rule ->
            if (rule.styleId == normalizedStyleId || rule.darkStyleId == normalizedStyleId) {
                rule.copy(
                    styleId = if (rule.styleId == normalizedStyleId) nextDefaultLightStyleId else rule.styleId,
                    darkStyleId = if (rule.darkStyleId == normalizedStyleId) nextDefaultDarkStyleId else rule.darkStyleId,
                )
            } else {
                rule
            }
        }
        putHighlightSettings(nextStyles, nextRules, nextDefaultLightStyleId, nextDefaultDarkStyleId)
        notifyReaderHighlightChanged("highlight-style-remove")
    }

    fun setReaderHighlightRule(rule: ReaderHighlightRule) {
        val current = highlightSettings()
        val sanitizedRule = rule.copy(
            styleId = normalizeHighlightRuleStyleId(
                id = rule.styleId,
                defaultReferenceId = ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID,
            ),
            darkStyleId = normalizeHighlightRuleStyleId(
                id = rule.darkStyleId,
                defaultReferenceId = ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID,
            ),
        )
        val next = current.rules
            .filterNot { it.id == sanitizedRule.id }
            .plus(sanitizedRule)
        commitSettings(ModuleSettings.KEY_READER_HIGHLIGHT_RULES to encodeHighlightRules(next))
        notifyReaderHighlightChanged("highlight-rule")
    }

    fun setReaderHighlightDefaultLightStyle(styleId: String) {
        val normalizedStyleId = normalizeHighlightStyleId(styleId)
        check(highlightSettings().styles.any { it.id == normalizedStyleId }) { "样式尚未保存或已删除" }
        commitSettings(ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_LIGHT_STYLE_ID to normalizedStyleId)
        notifyReaderHighlightChanged("highlight-default-light")
    }

    fun setReaderHighlightDefaultDarkStyle(styleId: String) {
        val normalizedStyleId = normalizeHighlightStyleId(styleId)
        check(highlightSettings().styles.any { it.id == normalizedStyleId }) { "样式尚未保存或已删除" }
        commitSettings(ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_DARK_STYLE_ID to normalizedStyleId)
        notifyReaderHighlightChanged("highlight-default-dark")
    }

    fun setReaderHighlightBookGlobalRuleEnabled(bookKey: String, ruleId: String, enabled: Boolean) {
        require(bookKey.isNotBlank() && ruleId.isNotBlank())
        val current = highlightSettings()
        val globalRuleIds = current.globalRules().map { it.id }.toSet()
        check(ruleId in globalRuleIds) { "规则已不存在" }
        val currentSet = current.globalRulesEnabledForBook(bookKey) ?: current.enabledGlobalRuleIds()
        val nextSet = if (enabled) currentSet + ruleId else currentSet - ruleId
        commitSettings(ModuleSettings.KEY_READER_HIGHLIGHT_BOOK_GLOBAL_RULES to encodeBookGlobalRules(current.bookGlobalRules + (bookKey to nextSet)))
        notifyReaderHighlightChanged("highlight-book-global-rule")
    }

    fun setReaderHighlightBookFollowsGlobalRules(bookKey: String, follows: Boolean) {
        require(bookKey.isNotBlank())
        val current = highlightSettings()
        val nextRules = if (follows) {
            current.bookGlobalRules - bookKey
        } else {
            current.bookGlobalRules + (bookKey to current.enabledGlobalRuleIds())
        }
        commitSettings(ModuleSettings.KEY_READER_HIGHLIGHT_BOOK_GLOBAL_RULES to encodeBookGlobalRules(nextRules))
        notifyReaderHighlightChanged("highlight-book-global-follow")
    }

    fun addReaderBookHighlightRule(bookKey: String, bookTitle: String, text: String): ReaderHighlightRule? {
        val pattern = text.trim()
        if (bookKey.isBlank() || pattern.isBlank()) return null
        val normalizedBookTitle = readableReaderBookTitle(bookTitle, *bookKey.split('|').toTypedArray())
        val current = highlightSettings()
        current.rules.firstOrNull {
            it.appliesToBook(bookKey, normalizedBookTitle) &&
                it.type == ReaderHighlightRuleType.FixedText &&
                it.pattern == pattern
        }?.let { existing ->
            val updated = existing.copy(
                enabled = true,
                bookKey = bookKey,
                bookTitle = normalizedBookTitle.ifBlank { existing.bookTitle },
            )
            if (updated != existing) setReaderHighlightRule(updated)
            return updated
        }
        val rule = ReaderHighlightRule(
            id = "book_${System.currentTimeMillis()}_${Integer.toHexString(pattern.hashCode())}",
            name = pattern.take(24).ifBlank { "本书高亮" },
            type = ReaderHighlightRuleType.FixedText,
            styleId = ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID,
            darkStyleId = ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID,
            enabled = true,
            pattern = pattern,
            bookKey = bookKey,
            bookTitle = normalizedBookTitle,
        )
        setReaderHighlightRule(rule)
        return rule
    }

    private fun readableReaderBookTitle(vararg candidates: String): String =
        candidates
            .asSequence()
            .map(::cleanReaderBookTitleCandidate)
            .firstOrNull { it.isNotBlank() && !isInternalReaderBookTitle(it) && !isGenericReaderBookTitle(it) }
            .orEmpty()

    private fun cleanReaderBookTitleCandidate(value: String): String =
        value.trim()
            .substringAfterLast('|')
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .removeSuffix(".epub")
            .removeSuffix(".EPUB")
            .trim()

    private fun isInternalReaderBookTitle(value: String): Boolean =
        value.contains('|') ||
            value.matches(Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")) ||
            value.matches(Regex("^[0-9a-fA-F]{16,}$"))

    private fun isGenericReaderBookTitle(value: String): Boolean =
        value == "\u672c\u4e66" || value == "\u56fe\u4e66"

    fun removeReaderHighlightRule(ruleId: String) {
        if (ruleId == ModuleSettings.DEFAULT_READER_DOUBLE_QUOTE_RULE_ID ||
            ruleId == ModuleSettings.DEFAULT_READER_SINGLE_QUOTE_RULE_ID
        ) {
            setReaderHighlightRuleEnabled(ruleId, false)
            return
        }
        val current = highlightSettings()
        putString(
            ModuleSettings.KEY_READER_HIGHLIGHT_RULES,
            encodeHighlightRules(current.rules.filterNot { it.id == ruleId }),
        )
        notifyReaderHighlightChanged("highlight-rule-remove")
    }

    fun setReaderHighlightRuleEnabled(ruleId: String, enabled: Boolean) {
        val rule = checkNotNull(highlightSettings().rules.firstOrNull { it.id == ruleId }) { "规则已不存在" }
        setReaderHighlightRule(rule.copy(enabled = enabled))
    }

    private fun putBoolean(key: String, value: Boolean) = commitSettings(key to value)

    private fun commitSettings(vararg changes: Pair<String, Any>) {
        val store = checkNotNull(prefs()) { "设置不可用" }
        val pending = mutableSetOf<String?>()
        synchronized(store) {
            pendingChanges.set(pending)
            try {
                store.commitChecked(*changes)
            } finally {
                pendingChanges.remove()
                snapshotCache.clear()
            }
        }
        pending.forEach { preferenceChanged(store, it) }
        snapshot()
    }

    fun setShelfHideSync(enabled: Boolean) = putBoolean(ModuleSettings.KEY_SHELF_HIDE_SYNC, enabled)
    fun setShelfStyleButton(enabled: Boolean) = putBoolean(ModuleSettings.KEY_SHELF_STYLE_BUTTON, enabled)
    fun setShelfDisableCoverFade(enabled: Boolean) = putBoolean(ModuleSettings.KEY_SHELF_DISABLE_COVER_FADE, enabled)
    fun setShelfBatchUpdate(enabled: Boolean) = putBoolean(ModuleSettings.KEY_SHELF_BATCH_UPDATE, enabled)
    fun setShelfAutoUpdate(enabled: Boolean) = putBoolean(ModuleSettings.KEY_SHELF_AUTO_UPDATE, enabled)
    fun setShelfCurrentOnly(enabled: Boolean) = putBoolean(ModuleSettings.KEY_SHELF_CURRENT_ONLY, enabled)
    fun setShelfSkipCompleted(enabled: Boolean) = putBoolean(ModuleSettings.KEY_SHELF_SKIP_COMPLETED, enabled)

    private fun putInt(key: String, value: Int) {
        prefs()?.edit()?.putInt(key, value)?.commit()
        snapshotCache.clear()
        snapshot()
    }

    private fun putString(key: String, value: String) {
        prefs()?.edit()?.putString(key, value)?.commit()
        snapshotCache.clear()
        fontSettingsCache.clear()
        cachedDialogueHighlightSettings = null
        cachedDialogueHighlightSettingsAtMs = 0L
        cachedHighlightSettings = null
        cachedHighlightSettingsAtMs = 0L
        snapshot()
    }

    private fun putHighlightSettings(
        styles: List<ReaderHighlightStyle>,
        rules: List<ReaderHighlightRule>,
        defaultLightStyleId: String? = null,
        defaultDarkStyleId: String? = null,
    ) {
        val changes = buildList<Pair<String, Any>> {
            add(ModuleSettings.KEY_READER_HIGHLIGHT_STYLES to encodeHighlightStyles(styles))
            add(ModuleSettings.KEY_READER_HIGHLIGHT_RULES to encodeHighlightRules(rules))
            defaultLightStyleId?.let { add(ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_LIGHT_STYLE_ID to it) }
            defaultDarkStyleId?.let { add(ModuleSettings.KEY_READER_HIGHLIGHT_DEFAULT_DARK_STYLE_ID to it) }
        }
        commitSettings(*changes.toTypedArray())
    }

    private fun notifyReaderHighlightChanged(source: String) {
        // setter 立即失效标记；同一批 SharedPreferences 通知统一安排最终刷新。
        ReaderHighlightBookContext.bumpVersion(source, requestRefresh = false)
    }

    private fun putExclusiveRotationBase(key: String, enabled: Boolean) {
        commitSettings(*ModuleSettings.ROTATION_BASE_KEYS.map { it to (enabled && it == key) }.toTypedArray())
    }

    private fun prefs(): SharedPreferences? {
        val context = contextProvider() ?: attachedContext ?: return null
        val prefs = context.getSharedPreferences(ModuleSettings.PREFS_NAME, Context.MODE_PRIVATE)
        if (observedPrefs !== prefs) synchronized(this) {
            if (observedPrefs !== prefs) {
                observedPrefs?.unregisterOnSharedPreferenceChangeListener(preferenceListener)
                prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
                observedPrefs = prefs
                snapshotCache.clear()
                fontSettingsCache.clear()
            }
        }
        return prefs
    }

    private fun readSnapshot(prefs: SharedPreferences): ModuleSettingsSnapshot {
        migrateLegacyParentSwitches(prefs)
        migrateHiddenWanFengLiSource(prefs)
        val rotation = ModuleSettings.normalizeRotationSelection(
            autoEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ROTATION_AUTO_ENABLED,
                ModuleSettings.DEFAULT_ROTATION_AUTO_ENABLED,
            ),
            portraitLockEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ROTATION_PORTRAIT_LOCK_ENABLED,
                ModuleSettings.DEFAULT_ROTATION_PORTRAIT_LOCK_ENABLED,
            ),
            landscapeLockEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ROTATION_LANDSCAPE_LOCK_ENABLED,
                ModuleSettings.DEFAULT_ROTATION_LANDSCAPE_LOCK_ENABLED,
            ),
        )
        if (prefs.getBoolean(ModuleSettings.KEY_READER_LONG_PRESS_ENABLED, false)) {
            prefs.edit().putBoolean(ModuleSettings.KEY_READER_LONG_PRESS_ENABLED, false).commit()
            HookRuntime.log("ReaMicro LSP reader long-press menu disabled by migration")
        }
        val readerLongPressEnabled = false
        val readerAutoPageEnabled = prefs.getBoolean(
            ModuleSettings.KEY_READER_AUTO_PAGE_ENABLED,
            ModuleSettings.DEFAULT_READER_AUTO_PAGE_ENABLED,
        )
        val readerOverwriteCheckEnabled = prefs.getBoolean(
            ModuleSettings.KEY_READER_OVERWRITE_CHECK_ENABLED,
            ModuleSettings.DEFAULT_READER_OVERWRITE_CHECK_ENABLED,
        )
        val readerEditOverwriteEnabled = prefs.getBoolean(
            ModuleSettings.KEY_READER_EDIT_OVERWRITE_ENABLED,
            ModuleSettings.DEFAULT_READER_EDIT_OVERWRITE_ENABLED,
        )
        val readerDictionaryEnabled = prefs.getBoolean(
            ModuleSettings.KEY_READER_DICTIONARY_ENABLED,
            ModuleSettings.DEFAULT_READER_DICTIONARY_ENABLED,
        )
        val readerCompactSelectionMenuEnabled = prefs.getBoolean(
            ModuleSettings.KEY_READER_COMPACT_SELECTION_MENU_ENABLED,
            ModuleSettings.DEFAULT_READER_COMPACT_SELECTION_MENU_ENABLED,
        )
        val readerDialogueHighlightEnabled = prefs.getBoolean(
            ModuleSettings.KEY_READER_DIALOGUE_HIGHLIGHT_ENABLED,
            ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_ENABLED,
        )
        val readerSelectionHighlightEnabled = prefs.getBoolean(
            ModuleSettings.KEY_READER_SELECTION_HIGHLIGHT_ENABLED,
            ModuleSettings.DEFAULT_READER_SELECTION_HIGHLIGHT_ENABLED,
        )
        val readerHighlightPerformanceLogEnabled = prefs.getBoolean(
            ModuleSettings.KEY_READER_HIGHLIGHT_PERFORMANCE_LOG_ENABLED,
            ModuleSettings.DEFAULT_READER_HIGHLIGHT_PERFORMANCE_LOG_ENABLED,
        )
        val conciseLogEnabled = prefs.getBoolean(
            ModuleSettings.KEY_CONCISE_LOG_ENABLED,
            ModuleSettings.DEFAULT_CONCISE_LOG_ENABLED,
        )
        val inlineSearchIconEnabled = prefs.getBoolean(
            ModuleSettings.KEY_INLINE_SEARCH_ICON_ENABLED,
            ModuleSettings.DEFAULT_INLINE_SEARCH_ICON_ENABLED,
        )
        val editFileEnabled = prefs.getBoolean(
            ModuleSettings.KEY_EDIT_FILE_ENABLED,
            ModuleSettings.DEFAULT_EDIT_FILE_ENABLED,
        )
        val cloudWebDavEnabled = prefs.getBoolean(
            ModuleSettings.KEY_CLOUD_WEBDAV_ENABLED,
            ModuleSettings.DEFAULT_CLOUD_WEBDAV_ENABLED,
        )
        val cloudLocalLibraryEnabled = prefs.getBoolean(
            ModuleSettings.KEY_CLOUD_LOCAL_LIBRARY_ENABLED,
            ModuleSettings.DEFAULT_CLOUD_LOCAL_LIBRARY_ENABLED,
        )
        val cloudExtendedDisplayEnabled = prefs.getBoolean(
            ModuleSettings.KEY_CLOUD_EXTENDED_DISPLAY_ENABLED,
            ModuleSettings.DEFAULT_CLOUD_EXTENDED_DISPLAY_ENABLED,
        )
        val cloudDownloadCancelEnabled = prefs.getBoolean(
            ModuleSettings.KEY_CLOUD_DOWNLOAD_CANCEL_ENABLED,
            ModuleSettings.DEFAULT_CLOUD_DOWNLOAD_CANCEL_ENABLED,
        )
        return ModuleSettingsSnapshot(
            moduleEnabled = prefs.getBoolean(
                ModuleSettings.KEY_MODULE_ENABLED,
                ModuleSettings.DEFAULT_MODULE_ENABLED,
            ),
            apiDebugUnlocked = prefs.getBoolean(
                ModuleSettings.KEY_API_DEBUG_UNLOCKED,
                ModuleSettings.DEFAULT_API_DEBUG_UNLOCKED,
            ),
            associationEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ASSOCIATION_ENABLED,
                ModuleSettings.DEFAULT_ASSOCIATION_ENABLED,
            ),
            associationManualEditEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ASSOCIATION_MANUAL_EDIT_ENABLED,
                ModuleSettings.DEFAULT_ASSOCIATION_MANUAL_EDIT_ENABLED,
            ),
            associationManualEditUnlocked = prefs.getBoolean(
                ModuleSettings.KEY_ASSOCIATION_MANUAL_EDIT_UNLOCKED,
                ModuleSettings.DEFAULT_ASSOCIATION_MANUAL_EDIT_UNLOCKED,
            ),
            associationUnlinkEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ASSOCIATION_UNLINK_ENABLED,
                ModuleSettings.DEFAULT_ASSOCIATION_UNLINK_ENABLED,
            ),
            associationCoverFixEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ASSOCIATION_COVER_FIX_ENABLED,
                ModuleSettings.DEFAULT_ASSOCIATION_COVER_FIX_ENABLED,
            ),
            readerEnabled = prefs.getBoolean(
                ModuleSettings.KEY_READER_ENABLED,
                readerLongPressEnabled ||
                    readerAutoPageEnabled ||
                    readerOverwriteCheckEnabled ||
                    readerEditOverwriteEnabled ||
                    editFileEnabled ||
                    readerDialogueHighlightEnabled ||
                    readerSelectionHighlightEnabled ||
                    ModuleSettings.DEFAULT_READER_ENABLED,
            ),
            readerLongPressEnabled = readerLongPressEnabled,
            readerAutoPageEnabled = readerAutoPageEnabled,
            readerPageAnimationEnabled = prefs.getBoolean(ModuleSettings.KEY_READER_PAGE_ANIMATION_ENABLED, true),
            homeDefaultPageEnabled = prefs.getBoolean(ModuleSettings.KEY_HOME_DEFAULT_PAGE_ENABLED, true),
            onlineDiscoverEnabled = prefs.getBoolean(ModuleSettings.KEY_ONLINE_DISCOVER_ENABLED, true),
            // 编辑补全页面已移除，这两项固定启用，不再读取旧开关。
            bookImageSelectionEnabled = true,
            bookLocalExportEnabled = prefs.getBoolean(ModuleSettings.KEY_BOOK_LOCAL_EXPORT_ENABLED, true),
            bookBackupScrollEnabled = true,
            accountPreferenceRestoreEnabled = prefs.getBoolean(ModuleSettings.KEY_ACCOUNT_PREFERENCE_RESTORE_ENABLED, true),
            accountSwitchEntryEnabled = prefs.getBoolean(ModuleSettings.KEY_ACCOUNT_SWITCH_ENTRY_ENABLED, true),
            readerOverwriteCheckEnabled = readerOverwriteCheckEnabled,
            readerEditOverwriteEnabled = readerEditOverwriteEnabled,
            readerDictionaryEnabled = readerDictionaryEnabled,
            readerCompactSelectionMenuEnabled = readerCompactSelectionMenuEnabled,
            readerDialogueHighlightEnabled = readerDialogueHighlightEnabled,
            readerSelectionHighlightEnabled = readerSelectionHighlightEnabled,
            readerHighlightPerformanceLogEnabled = readerHighlightPerformanceLogEnabled,
            hostCrashUploadEnabled = HostCrashUploadSettings.uploadsAllowed(prefs),
            conciseLogEnabled = conciseLogEnabled,
            inlineSearchIconEnabled = inlineSearchIconEnabled,
            shelfHideSync = prefs.getBoolean(ModuleSettings.KEY_SHELF_HIDE_SYNC, false),
            shelfStyleButton = prefs.getBoolean(ModuleSettings.KEY_SHELF_STYLE_BUTTON, false),
            shelfDisableCoverFade = prefs.getBoolean(ModuleSettings.KEY_SHELF_DISABLE_COVER_FADE, false),
            shelfBatchUpdate = prefs.getBoolean(ModuleSettings.KEY_SHELF_BATCH_UPDATE, false),
            shelfAutoUpdate = prefs.getBoolean(ModuleSettings.KEY_SHELF_AUTO_UPDATE, false),
            shelfCurrentOnly = prefs.getBoolean(ModuleSettings.KEY_SHELF_CURRENT_ONLY, false),
            shelfSkipCompleted = prefs.getBoolean(ModuleSettings.KEY_SHELF_SKIP_COMPLETED, false),
            fontEnabled = prefs.getBoolean(
                ModuleSettings.KEY_FONT_ENABLED,
                ModuleSettings.DEFAULT_FONT_ENABLED,
            ),
            fontSettingsEnabled = prefs.getBoolean(
                ModuleSettings.KEY_FONT_SETTINGS_ENABLED,
                ModuleSettings.DEFAULT_FONT_SETTINGS_ENABLED,
            ),
            accountEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ACCOUNT_ENABLED,
                ModuleSettings.DEFAULT_ACCOUNT_ENABLED,
            ),
            accountExportEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ACCOUNT_EXPORT_ENABLED,
                ModuleSettings.DEFAULT_ACCOUNT_EXPORT_ENABLED,
            ),
            accountCacheCleanupEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ACCOUNT_CACHE_CLEANUP_ENABLED,
                ModuleSettings.DEFAULT_ACCOUNT_CACHE_CLEANUP_ENABLED,
            ),
            editEnabled = prefs.getBoolean(
                ModuleSettings.KEY_EDIT_ENABLED,
                ModuleSettings.DEFAULT_EDIT_ENABLED,
            ),
            editFileEnabled = editFileEnabled,
            cloudEnabled = prefs.getBoolean(
                ModuleSettings.KEY_CLOUD_ENABLED,
                cloudWebDavEnabled || cloudLocalLibraryEnabled || ModuleSettings.DEFAULT_CLOUD_ENABLED,
            ),
            cloudWebDavEnabled = cloudWebDavEnabled,
            cloudSyncExtensionEnabled = prefs.getBoolean(
                ModuleSettings.KEY_CLOUD_SYNC_EXTENSION_ENABLED,
                ModuleSettings.DEFAULT_CLOUD_SYNC_EXTENSION_ENABLED,
            ),
            cloudGitHubSyncEnabled = prefs.getBoolean(ModuleSettings.KEY_CLOUD_GITHUB_SYNC_ENABLED,
                prefs.getBoolean(ModuleSettings.KEY_CLOUD_SYNC_EXTENSION_ENABLED,
                    ModuleSettings.DEFAULT_CLOUD_SYNC_EXTENSION_ENABLED)),
            syncBookLimitEnabled = prefs.getBoolean(ModuleSettings.KEY_SYNC_BOOK_LIMIT_ENABLED, false),
            syncBookLimit = prefs.getInt(ModuleSettings.KEY_SYNC_BOOK_LIMIT,
                ModuleSettings.DEFAULT_SYNC_BOOK_LIMIT).coerceIn(1, ModuleSettings.MAX_SYNC_BOOK_LIMIT),
            cloudLocalLibraryEnabled = cloudLocalLibraryEnabled,
            cloudExtendedDisplayEnabled = cloudExtendedDisplayEnabled,
            cloudDownloadCancelEnabled = cloudDownloadCancelEnabled,
            rotationEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ROTATION_ENABLED,
                ModuleSettings.DEFAULT_ROTATION_ENABLED,
            ),
            rotation = rotation,
            rotationReverseEnabled = prefs.getBoolean(
                ModuleSettings.KEY_ROTATION_REVERSE_ENABLED,
                ModuleSettings.DEFAULT_ROTATION_REVERSE_ENABLED,
            ),
            profileBackgroundEnabled = prefs.getBoolean(
                ModuleSettings.KEY_PROFILE_BACKGROUND_ENABLED,
                ModuleSettings.DEFAULT_PROFILE_BACKGROUND_ENABLED,
            ),
            profileBackgroundColor = normalizeProfileBackgroundColor(
                prefs.getString(
                    ModuleSettings.KEY_PROFILE_BACKGROUND_COLOR,
                    ModuleSettings.DEFAULT_PROFILE_BACKGROUND_COLOR,
                ) ?: ModuleSettings.DEFAULT_PROFILE_BACKGROUND_COLOR,
            ),
            profileBackgroundUseImage = prefs.getBoolean(
                ModuleSettings.KEY_PROFILE_BACKGROUND_USE_IMAGE,
                ModuleSettings.DEFAULT_PROFILE_BACKGROUND_USE_IMAGE,
            ),
            profileBackgroundImage = prefs.getString(
                ModuleSettings.KEY_PROFILE_BACKGROUND_IMAGE,
                ModuleSettings.DEFAULT_PROFILE_BACKGROUND_IMAGE,
            ) ?: ModuleSettings.DEFAULT_PROFILE_BACKGROUND_IMAGE,
            profileBackgroundImageUrl = prefs.getString(
                ModuleSettings.KEY_PROFILE_BACKGROUND_IMAGE_URL,
                ModuleSettings.DEFAULT_PROFILE_BACKGROUND_IMAGE_URL,
            )?.trim() ?: ModuleSettings.DEFAULT_PROFILE_BACKGROUND_IMAGE_URL,
            profileBackgroundCropPosition = normalizeProfileBackgroundCropPosition(
                prefs.getString(
                    ModuleSettings.KEY_PROFILE_BACKGROUND_CROP_POSITION,
                    ModuleSettings.DEFAULT_PROFILE_BACKGROUND_CROP_POSITION,
                ) ?: ModuleSettings.DEFAULT_PROFILE_BACKGROUND_CROP_POSITION,
            ),
            profileBackgroundDisplayMode = normalizeProfileBackgroundDisplayMode(
                prefs.getString(
                    ModuleSettings.KEY_PROFILE_BACKGROUND_DISPLAY_MODE,
                    ModuleSettings.DEFAULT_PROFILE_BACKGROUND_DISPLAY_MODE,
                ) ?: ModuleSettings.DEFAULT_PROFILE_BACKGROUND_DISPLAY_MODE,
            ),
            profileBackgroundBlur = normalizePercent(
                prefs.getInt(
                    ModuleSettings.KEY_PROFILE_BACKGROUND_BLUR,
                    ModuleSettings.DEFAULT_PROFILE_BACKGROUND_BLUR,
                ),
            ),
            profileBackgroundTransparency = normalizePercent(
                prefs.getInt(
                    ModuleSettings.KEY_PROFILE_BACKGROUND_TRANSPARENCY,
                    ModuleSettings.DEFAULT_PROFILE_BACKGROUND_TRANSPARENCY,
                ),
            ),
            profileBackgroundCardBlur = normalizePercent(
                prefs.getInt(
                    ModuleSettings.KEY_PROFILE_BACKGROUND_CARD_BLUR,
                    ModuleSettings.DEFAULT_PROFILE_BACKGROUND_CARD_BLUR,
                ),
            ),
            profileBackgroundCardTransparency = normalizePercent(
                prefs.getInt(
                    ModuleSettings.KEY_PROFILE_BACKGROUND_CARD_TRANSPARENCY,
                    ModuleSettings.DEFAULT_PROFILE_BACKGROUND_CARD_TRANSPARENCY,
                ),
            ),
            readerBgLightImages = readStringList(prefs, ModuleSettings.KEY_READER_BG_LIGHT_IMAGES),
            readerBgDarkImages = readStringList(prefs, ModuleSettings.KEY_READER_BG_DARK_IMAGES),
            readerBgLightCurrent = prefs.getString(
                ModuleSettings.KEY_READER_BG_LIGHT_CURRENT,
                ModuleSettings.DEFAULT_READER_BG_CURRENT,
            ).orEmpty(),
            readerBgDarkCurrent = prefs.getString(
                ModuleSettings.KEY_READER_BG_DARK_CURRENT,
                ModuleSettings.DEFAULT_READER_BG_CURRENT,
            ).orEmpty(),
            associationSearchSources = readAssociationSearchSources(prefs),
        )
    }

    private fun readStringList(prefs: SharedPreferences, key: String): List<String> =
        runCatching {
            val raw = prefs.getString(key, null)?.takeIf { it.isNotBlank() } ?: return emptyList()
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optString(index, "").takeIf { it.isNotBlank() }
            }
        }.getOrDefault(emptyList())

    private fun readAssociationSearchSources(prefs: SharedPreferences): Map<String, Boolean> {
        val values = ModuleSettings.defaultAssociationSearchSources().toMutableMap()
        prefs.all.keys
            .filter { it.startsWith(ASSOCIATION_SOURCE_KEY_PREFIX) }
            .forEach { key ->
                val groupId = key.removePrefix(ASSOCIATION_SOURCE_KEY_PREFIX)
                if (groupId.isNotBlank()) {
                    values[groupId] = prefs.getBoolean(
                        key,
                        ModuleSettings.isSearchSourceGroupDefaultEnabled(groupId),
                    )
                }
            }
        return values
    }

    private fun migrateHiddenWanFengLiSource(prefs: SharedPreferences) {
        if (prefs.contains(ModuleSettings.KEY_WANFENGLI_HIDDEN_MIGRATED)) return
        val wanFengLiKey = ModuleSettings.searchSourceKey(ModuleSettings.WANFENGLI_SOURCE_GROUP_ID)
        if (prefs.contains(wanFengLiKey)) {
            prefs.edit().putBoolean(ModuleSettings.KEY_WANFENGLI_HIDDEN_MIGRATED, true).commit()
            return
        }
        val hadExistingSettings = prefs.all.keys.any { it != ModuleSettings.KEY_WANFENGLI_HIDDEN_MIGRATED }
        prefs.edit()
            .putBoolean(ModuleSettings.KEY_WANFENGLI_HIDDEN_MIGRATED, true)
            .apply {
                if (hadExistingSettings) {
                    putBoolean(wanFengLiKey, true)
                }
            }
            .commit()
        if (hadExistingSettings) {
            HookRuntime.log("ReaMicro LSP WanFengLi source kept enabled by migration")
        }
    }

    private fun migrateLegacyParentSwitches(prefs: SharedPreferences) {
        val disabledKeys = LEGACY_PARENT_SWITCH_KEYS.filter { key ->
            !prefs.getBoolean(key, true)
        }
        if (disabledKeys.isEmpty()) return
        val editor = prefs.edit()
        disabledKeys.forEach { key -> editor.putBoolean(key, true) }
        editor.commit()
        HookRuntime.log("ReaMicro LSP legacy parent switches forced on: ${disabledKeys.joinToString()}")
    }

    private fun normalizeProfileBackgroundColor(value: String): String {
        val trimmed = value.trim()
        val hex = when {
            trimmed.matches(Regex("^#[0-9a-fA-F]{8}$")) -> trimmed
            trimmed.matches(Regex("^#[0-9a-fA-F]{6}$")) -> "#FF${trimmed.drop(1)}"
            trimmed.matches(Regex("^[0-9a-fA-F]{8}$")) -> "#$trimmed"
            trimmed.matches(Regex("^[0-9a-fA-F]{6}$")) -> "#FF$trimmed"
            else -> ModuleSettings.DEFAULT_PROFILE_BACKGROUND_COLOR
        }
        return hex.uppercase()
    }

    private fun normalizeProfileBackgroundCropPosition(value: String): String =
        when (value.trim().lowercase()) {
            ModuleSettings.PROFILE_BACKGROUND_CROP_TOP -> ModuleSettings.PROFILE_BACKGROUND_CROP_TOP
            ModuleSettings.PROFILE_BACKGROUND_CROP_CENTER -> ModuleSettings.PROFILE_BACKGROUND_CROP_CENTER
            ModuleSettings.PROFILE_BACKGROUND_CROP_BOTTOM -> ModuleSettings.PROFILE_BACKGROUND_CROP_BOTTOM
            else -> ModuleSettings.DEFAULT_PROFILE_BACKGROUND_CROP_POSITION
        }

    private fun normalizeProfileBackgroundDisplayMode(value: String): String =
        when (value.trim().lowercase()) {
            ModuleSettings.PROFILE_BACKGROUND_DISPLAY_COVER -> ModuleSettings.PROFILE_BACKGROUND_DISPLAY_COVER
            ModuleSettings.PROFILE_BACKGROUND_DISPLAY_FIT_WIDTH -> ModuleSettings.PROFILE_BACKGROUND_DISPLAY_FIT_WIDTH
            ModuleSettings.PROFILE_BACKGROUND_DISPLAY_FIT_HEIGHT -> ModuleSettings.PROFILE_BACKGROUND_DISPLAY_FIT_HEIGHT
            else -> ModuleSettings.DEFAULT_PROFILE_BACKGROUND_DISPLAY_MODE
        }

    private fun normalizePercent(value: Int): Int =
        value.coerceIn(0, 100)

    private fun updateDefaultHighlightStyle(update: (ReaderHighlightStyle) -> ReaderHighlightStyle) {
        val current = highlightSettings()
        val defaultStyle = current.styleById(ModuleSettings.DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID)
        setReaderHighlightStyle(update(defaultStyle.copy(id = ModuleSettings.DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID)))
    }

    private fun readHighlightStyles(
        prefs: SharedPreferences,
        defaultColor: String,
        defaultFontFamily: String,
    ): List<ReaderHighlightStyle> {
        val raw = prefs.getString(ModuleSettings.KEY_READER_HIGHLIGHT_STYLES, "").orEmpty()
        val builtIns = ReaderHighlightStyle.builtIns().map { builtIn ->
            if (builtIn.id == ModuleSettings.DEFAULT_READER_HIGHLIGHT_STYLE_ID) {
                builtIn.copy(color = defaultColor, fontFamily = defaultFontFamily)
            } else builtIn
        }
        val decoded = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = normalizeHighlightStyleId(item.optString("id"))
                    if (id.isBlank()) continue
                    val builtIn = builtIns.firstOrNull { it.id == id }
                    add(readSavedReaderHighlightStyle(item, builtIn))
                }
            }
        }.getOrDefault(emptyList())
        val referencedStyleIds = readerHighlightReferencedStyleIds(prefs)
        val finalStyles = dedupeReaderHighlightStyles(
            mergeReaderHighlightBuiltIns(builtIns, decoded),
            referencedStyleIds.map(::normalizeHighlightStyleId).toSet(),
        )
        val encoded = encodeHighlightStyles(finalStyles)
        if (raw.isNotBlank() && encoded != raw) {
            prefs.edit()
                .putString(ModuleSettings.KEY_READER_HIGHLIGHT_STYLES, encoded)
                .apply()
        }
        return finalStyles
    }

    private fun dedupeReaderHighlightStyles(
        styles: List<ReaderHighlightStyle>,
        referencedStyleIds: Set<String>,
    ): List<ReaderHighlightStyle> {
        val result = ArrayList<ReaderHighlightStyle>(styles.size)
        val indexByKey = HashMap<String, Int>()
        styles.forEach { style ->
            val key = readerHighlightStyleImportKey(style)
            if (key == null) {
                result.add(style)
                return@forEach
            }
            val existingIndex = indexByKey[key]
            if (existingIndex == null) {
                indexByKey[key] = result.size
                result.add(style)
                return@forEach
            }
            val existing = result[existingIndex]
            if (style.id in referencedStyleIds && existing.id !in referencedStyleIds) {
                result[existingIndex] = style
            }
        }
        return result
    }

    private fun readerHighlightReferencedStyleIds(prefs: SharedPreferences): Set<String> {
        val raw = prefs.getString(ModuleSettings.KEY_READER_HIGHLIGHT_RULES, "").orEmpty()
        return runCatching {
            val array = JSONArray(raw)
            buildSet {
                for (index in 0 until array.length()) {
                    val styleId = array.optJSONObject(index)
                        ?.optString("styleId")
                        .orEmpty()
                    if (styleId.isNotBlank()) add(normalizeHighlightStyleId(styleId))
                    val darkStyleId = array.optJSONObject(index)
                        ?.optString("darkStyleId")
                        .orEmpty()
                    if (darkStyleId.isNotBlank()) add(normalizeHighlightStyleId(darkStyleId))
                }
            }
        }.getOrDefault(emptySet())
    }

    private fun normalizeHighlightRuleStyleId(
        id: String,
        defaultReferenceId: String,
    ): String {
        val trimmed = id.trim()
        if (trimmed.isBlank() || trimmed == defaultReferenceId) return defaultReferenceId
        return normalizeHighlightStyleId(trimmed)
    }

    private fun builtinReaderHighlightStyleIds(): Set<String> =
        setOf(
            ModuleSettings.BUILTIN_READER_HIGHLIGHT_RAINBOW_GLASS_STYLE_ID,
            ModuleSettings.DEFAULT_READER_HIGHLIGHT_STYLE_ID,
        )

    private fun validHighlightStyleId(candidate: String, styles: List<ReaderHighlightStyle>, fallback: String): String {
        val normalizedCandidate = normalizeHighlightStyleId(candidate)
        val normalizedFallback = normalizeHighlightStyleId(fallback)
        return normalizedCandidate.takeIf { id -> styles.any { it.id == id } }
            ?: normalizedFallback.takeIf { id -> styles.any { it.id == id } }
            ?: styles.firstOrNull()?.id.orEmpty()
    }

    private fun readerHighlightStyleImportKey(style: ReaderHighlightStyle): String? {
        if (!style.darkUsesLight || listOf(style.darkColor, style.darkFontFamily, style.darkCss,
                style.darkNinePatchPath, style.darkNinePatchSlice).any(String::isNotBlank)) return null
        val css = sanitizeHighlightCss(style.css)
        val path = style.ninePatchPath.trim()
        if (css.isBlank() || path.isBlank() || path.startsWith("asset://")) return null
        val file = File(path)
        if (!file.isFile) return null
        val hash = runCatching { md5Hex(file.readBytes()) }.getOrNull() ?: return null
        return "$css|$hash"
    }

    private fun sanitizeHighlightCss(css: String): String =
        com.reamicro.fix.reader.ReaderHighlightCss.sanitize(css)

    private fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5")
            .digest(bytes)
            .joinToString("") { "%02X".format(it) }

    private fun readHighlightRules(
        prefs: SharedPreferences,
        defaultLightStyleId: String,
        defaultDarkStyleId: String,
    ): List<ReaderHighlightRule> {
        val defaults = ReaderHighlightRule.defaults()
        val raw = prefs.getString(ModuleSettings.KEY_READER_HIGHLIGHT_RULES, "").orEmpty()
        val decoded = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id")
                    if (id.isBlank() || id.startsWith("rule_reeden_")) continue
                    val type = runCatching {
                        ReaderHighlightRuleType.valueOf(item.optString("type"))
                    }.getOrNull() ?: defaults.firstOrNull { it.id == id }?.type ?: continue
                    add(
                        ReaderHighlightRule(
                            id = id,
                            name = item.optString("name").ifBlank { id },
                            type = type,
                            styleId = normalizeHighlightRuleStyleId(
                                id = item.optString("styleId"),
                                defaultReferenceId = ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID,
                            ),
                            darkStyleId = normalizeHighlightRuleStyleId(
                                id = item.optString("darkStyleId"),
                                defaultReferenceId = ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID,
                            ),
                            enabled = item.optBoolean("enabled", true),
                            pattern = item.optString("pattern"),
                            bookKey = item.optString("bookKey"),
                            bookTitle = item.optString("bookTitle"),

                            allowCrossParagraph = item.optBoolean("allowCrossParagraph", false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
        return defaults.map { default -> decoded.firstOrNull { it.id == default.id } ?: default } +
            decoded.filterNot { item -> defaults.any { it.id == item.id } }
    }

    private fun readBookGlobalRules(prefs: SharedPreferences): Map<String, Set<String>> {
        val raw = prefs.getString(ModuleSettings.KEY_READER_HIGHLIGHT_BOOK_GLOBAL_RULES, "").orEmpty()
        return runCatching {
            val root = JSONObject(raw)
            buildMap {
                root.keys().forEach { bookKey ->
                    val array = root.optJSONArray(bookKey) ?: return@forEach
                    put(bookKey, buildSet {
                        for (index in 0 until array.length()) {
                            array.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    })
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodeBookGlobalRules(values: Map<String, Set<String>>): String =
        JSONObject().apply {
            values.forEach { (bookKey, ruleIds) ->
                if (bookKey.isBlank()) return@forEach
                put(bookKey, JSONArray().apply { ruleIds.forEach(::put) })
            }
        }.toString()

    private fun encodeHighlightStyles(styles: List<ReaderHighlightStyle>): String =
        JSONArray().apply { styles.forEach { put(savedReaderHighlightStyleJson(it)) } }.toString()

    private fun encodeHighlightRules(rules: List<ReaderHighlightRule>): String =
        JSONArray().apply {
            rules.forEach { rule ->
                put(
                    JSONObject()
                        .put("id", rule.id)
                        .put("name", rule.name)
                        .put("type", rule.type.name)
                        .put("styleId", rule.styleId)
                        .put("darkStyleId", rule.darkStyleId)
                        .put("enabled", rule.enabled)
                        .put("pattern", rule.pattern)
                        .put("bookKey", rule.bookKey)
                        .put("bookTitle", rule.bookTitle)
                        .put("allowCrossParagraph", rule.allowCrossParagraph),
                )
            }
        }.toString()

    private fun logSnapshot(snapshot: ModuleSettingsSnapshot) {
        val key = listOf(
            snapshot.moduleEnabled,
            snapshot.associationEnabled,
            snapshot.associationManualEditEnabled,
            snapshot.associationManualEditUnlocked,
            snapshot.associationUnlinkEnabled,
            snapshot.associationCoverFixEnabled,
            snapshot.readerEnabled,
            snapshot.readerLongPressEnabled,
            snapshot.readerAutoPageEnabled,
            snapshot.readerOverwriteCheckEnabled,
            snapshot.readerEditOverwriteEnabled,
            snapshot.readerDictionaryEnabled,
            snapshot.readerCompactSelectionMenuEnabled,
            snapshot.readerDialogueHighlightEnabled,
            snapshot.readerSelectionHighlightEnabled,
            snapshot.readerHighlightPerformanceLogEnabled,
            snapshot.fontEnabled,
            snapshot.fontSettingsEnabled,
            snapshot.accountEnabled,
            snapshot.accountExportEnabled,
            snapshot.accountCacheCleanupEnabled,
            snapshot.editEnabled,
            snapshot.editFileEnabled,
            snapshot.cloudEnabled,
            snapshot.cloudWebDavEnabled,
            snapshot.cloudSyncExtensionEnabled,
            snapshot.cloudGitHubSyncEnabled,
            snapshot.syncBookLimitEnabled,
            snapshot.syncBookLimit,
            snapshot.cloudLocalLibraryEnabled,
            snapshot.cloudExtendedDisplayEnabled,
            snapshot.cloudDownloadCancelEnabled,
            snapshot.rotationEnabled,
            snapshot.rotation,
            snapshot.rotationReverseEnabled,
            snapshot.profileBackgroundEnabled,
            snapshot.profileBackgroundColor,
            snapshot.profileBackgroundUseImage,
            snapshot.profileBackgroundImage,
            snapshot.profileBackgroundImageUrl,
            snapshot.profileBackgroundCropPosition,
            snapshot.profileBackgroundDisplayMode,
            snapshot.profileBackgroundBlur,
            snapshot.profileBackgroundTransparency,
            snapshot.profileBackgroundCardBlur,
            snapshot.profileBackgroundCardTransparency,
            snapshot.associationSearchSources,
        ).joinToString("|")
        if (key == lastLogKey) return
        lastLogKey = key
        runCatching {
            HookRuntime.log(
                "ReaMicro LSP settings from reamicro-settings: " +
                    "module=${snapshot.moduleEnabled}, " +
                    "hostCrashUploadEnabled=${snapshot.hostCrashUploadEnabled}, " +
                    "association=${snapshot.associationEnabled}, " +
                    "manualEdit=${snapshot.associationManualEditEnabled}, " +
                    "unlink=${snapshot.associationUnlinkEnabled}, " +
                    "coverFix=${snapshot.associationCoverFixEnabled}, " +
                    "reader=${snapshot.readerEnabled}, " +
                    "readerLongPress=${snapshot.readerLongPressEnabled}, " +
                    "readerAutoPage=${snapshot.readerAutoPageEnabled}, " +
                    "readerOverwriteCheck=${snapshot.readerOverwriteCheckEnabled}, " +
                    "readerEditOverwrite=${snapshot.readerEditOverwriteEnabled}, " +
                    "readerDictionary=${snapshot.readerDictionaryEnabled}, " +
                    "readerCompactMenu=${snapshot.readerCompactSelectionMenuEnabled}, " +
                    "readerDialogueHighlight=${snapshot.readerDialogueHighlightEnabled}, " +
                    "readerSelectionHighlight=${snapshot.readerSelectionHighlightEnabled}, " +
                    "readerHighlightPerfLog=${snapshot.readerHighlightPerformanceLogEnabled}, " +
                    "font=${snapshot.fontEnabled}, " +
                    "fontSettings=${snapshot.fontSettingsEnabled}, " +
                    "account=${snapshot.accountEnabled}, " +
                    "accountExport=${snapshot.accountExportEnabled}, " +
                    "accountCacheCleanup=${snapshot.accountCacheCleanupEnabled}, " +
                    "edit=${snapshot.editEnabled}, " +
                    "editFile=${snapshot.editFileEnabled}, " +
                    "cloud=${snapshot.cloudEnabled}, " +
                    "cloudWebDav=${snapshot.cloudWebDavEnabled}, " +
                    "webDavSync=${snapshot.cloudSyncExtensionEnabled}, githubSync=${snapshot.cloudGitHubSyncEnabled}, " +
                    "syncBookLimit=${snapshot.syncBookLimitEnabled}/${snapshot.syncBookLimit}, " +
                    "cloudLocalLibrary=${snapshot.cloudLocalLibraryEnabled}, " +
                    "cloudExtendedDisplay=${snapshot.cloudExtendedDisplayEnabled}, " +
                    "cloudDownloadCancel=${snapshot.cloudDownloadCancelEnabled}, " +
                    "rotationEnabled=${snapshot.rotationEnabled}, " +
                    "rotation=${snapshot.rotation}, " +
                    "rotationReverse=${snapshot.rotationReverseEnabled}, " +
                    "profileBackground=${snapshot.profileBackgroundEnabled}, " +
                    "profileBackgroundColor=${snapshot.profileBackgroundColor}, " +
                    "profileBackgroundUseImage=${snapshot.profileBackgroundUseImage}, " +
                    "profileBackgroundImage=${snapshot.profileBackgroundImage}, " +
                    "profileBackgroundImageUrl=${snapshot.profileBackgroundImageUrl}, " +
                    "profileBackgroundCropPosition=${snapshot.profileBackgroundCropPosition}, " +
                    "profileBackgroundDisplayMode=${snapshot.profileBackgroundDisplayMode}, " +
                    "profileBackgroundBlur=${snapshot.profileBackgroundBlur}, " +
                    "profileBackgroundTransparency=${snapshot.profileBackgroundTransparency}, " +
                    "profileBackgroundCardBlur=${snapshot.profileBackgroundCardBlur}, " +
                    "profileBackgroundCardTransparency=${snapshot.profileBackgroundCardTransparency}, " +
                    "sources=${snapshot.associationSearchSources}",
            )
        }
    }

    private companion object {
        const val CACHE_WINDOW_MS = 200L
        const val ASSOCIATION_SOURCE_KEY_PREFIX = "association_source_"
        val FONT_SETTING_KEYS = setOf(
            ModuleSettings.KEY_FONT_GLOBAL_FAMILY,
            ModuleSettings.KEY_FONT_MAPPING_SONG,
            ModuleSettings.KEY_FONT_MAPPING_KAI,
        )
        val LEGACY_PARENT_SWITCH_KEYS = listOf(
            ModuleSettings.KEY_ASSOCIATION_ENABLED,
            ModuleSettings.KEY_READER_ENABLED,
            ModuleSettings.KEY_FONT_ENABLED,
            ModuleSettings.KEY_ACCOUNT_ENABLED,
            ModuleSettings.KEY_EDIT_ENABLED,
            ModuleSettings.KEY_CLOUD_ENABLED,
            ModuleSettings.KEY_ROTATION_ENABLED,
        )
    }
}
