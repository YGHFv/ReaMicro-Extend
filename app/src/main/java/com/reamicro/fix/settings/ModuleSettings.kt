package com.reamicro.fix.settings

import com.reamicro.fix.association.model.BookSource

object ModuleSettings {
    const val PREFS_NAME = "reamicro_fix_module_settings"

    const val KEY_MODULE_ENABLED = "module_enabled"
    const val KEY_ASSOCIATION_ENABLED = "association_enabled"
    const val KEY_ASSOCIATION_MANUAL_EDIT_ENABLED = "association_manual_edit_enabled"
    const val KEY_ASSOCIATION_MANUAL_EDIT_UNLOCKED = "association_manual_edit_unlocked"
    const val KEY_ASSOCIATION_UNLINK_ENABLED = "association_unlink_enabled"
    const val KEY_ASSOCIATION_COVER_FIX_ENABLED = "association_cover_fix_enabled"
    const val KEY_READER_ENABLED = "reader_enabled"
    const val KEY_READER_LONG_PRESS_ENABLED = "reader_long_press_enabled"
    const val KEY_READER_AUTO_PAGE_ENABLED = "reader_auto_page_enabled"
    const val KEY_READER_PAGE_ANIMATION_ENABLED = "reader_page_animation_enabled"
    const val KEY_READER_OVERWRITE_CHECK_ENABLED = "reader_overwrite_check_enabled"
    const val KEY_READER_EDIT_OVERWRITE_ENABLED = "reader_edit_overwrite_enabled"
    const val KEY_READER_DICTIONARY_ENABLED = "reader_dictionary_enabled"
    const val KEY_READER_COMPACT_SELECTION_MENU_ENABLED = "reader_compact_selection_menu_enabled"
    const val KEY_READER_DIALOGUE_HIGHLIGHT_ENABLED = "reader_dialogue_highlight_enabled"
    const val KEY_READER_SELECTION_HIGHLIGHT_ENABLED = "reader_selection_highlight_enabled"
    const val KEY_READER_HIGHLIGHT_PERFORMANCE_LOG_ENABLED = "reader_highlight_performance_log_enabled"
    const val KEY_CONCISE_LOG_ENABLED = "concise_log_enabled"
    const val KEY_INLINE_SEARCH_ICON_ENABLED = "inline_search_icon_enabled"
    const val KEY_SHELF_HIDE_SYNC = "shelf_hide_sync"
    const val KEY_SHELF_STYLE_BUTTON = "shelf_style_button"
    const val KEY_SHELF_DISABLE_COVER_FADE = "shelf_disable_cover_fade"
    const val KEY_SHELF_BATCH_UPDATE = "shelf_batch_update"
    const val KEY_SHELF_AUTO_UPDATE = "shelf_auto_update"
    const val KEY_SHELF_CURRENT_ONLY = "shelf_current_only"
    const val KEY_SHELF_SKIP_COMPLETED = "shelf_skip_completed"
    const val KEY_HOME_DEFAULT_PAGE_ENABLED = "home_default_page_enabled"
    const val KEY_ONLINE_DISCOVER_ENABLED = "online_discover_enabled"
    const val KEY_BOOK_LOCAL_EXPORT_ENABLED = "book_local_export_enabled"
    const val KEY_ACCOUNT_PREFERENCE_RESTORE_ENABLED = "account_preference_restore_enabled"
    const val KEY_ACCOUNT_SWITCH_ENTRY_ENABLED = "account_switch_entry_enabled"
    const val KEY_FONT_ENABLED = "font_enabled"
    const val KEY_FONT_SETTINGS_ENABLED = "font_settings_enabled"
    const val KEY_ACCOUNT_ENABLED = "account_enabled"
    const val KEY_ACCOUNT_EXPORT_ENABLED = "account_export_enabled"
    const val KEY_ACCOUNT_CACHE_CLEANUP_ENABLED = "account_cache_cleanup_enabled"
    const val KEY_EDIT_ENABLED = "edit_enabled"
    const val KEY_EDIT_FILE_ENABLED = "edit_file_enabled"
    const val KEY_API_DEBUG_UNLOCKED = "api_debug_unlocked"
    const val KEY_CLOUD_ENABLED = "cloud_enabled"
    const val KEY_CLOUD_WEBDAV_ENABLED = "cloud_webdav_enabled"
    // 旧共享开关继续作为 WebDAV 的存储键，GitHub 首次读取时继承旧值。
    const val KEY_CLOUD_SYNC_EXTENSION_ENABLED = "cloud_sync_extension_enabled"
    const val KEY_CLOUD_GITHUB_SYNC_ENABLED = "cloud_github_sync_enabled"
    const val KEY_SYNC_BOOK_LIMIT_ENABLED = "sync_book_limit_enabled"
    const val KEY_SYNC_BOOK_LIMIT = "sync_book_limit"
    const val KEY_CLOUD_LOCAL_LIBRARY_ENABLED = "cloud_local_library_enabled"
    const val KEY_CLOUD_EXTENDED_DISPLAY_ENABLED = "cloud_extended_display_enabled"
    const val KEY_CLOUD_DOWNLOAD_CANCEL_ENABLED = "cloud_download_cancel_enabled"
    const val KEY_ROTATION_ENABLED = "rotation_enabled"
    const val KEY_ROTATION_AUTO_ENABLED = "rotation_auto_enabled"
    const val KEY_ROTATION_PORTRAIT_LOCK_ENABLED = "rotation_portrait_lock_enabled"
    const val KEY_ROTATION_LANDSCAPE_LOCK_ENABLED = "rotation_landscape_lock_enabled"
    const val KEY_ROTATION_REVERSE_ENABLED = "rotation_reverse_enabled"
    const val KEY_PROFILE_BACKGROUND_ENABLED = "profile_background_enabled"
    const val KEY_PROFILE_BACKGROUND_COLOR = "profile_background_color"
    const val KEY_PROFILE_BACKGROUND_USE_IMAGE = "profile_background_use_image"
    const val KEY_PROFILE_BACKGROUND_IMAGE = "profile_background_image"
    const val KEY_PROFILE_BACKGROUND_IMAGE_URL = "profile_background_image_url"
    const val KEY_PROFILE_BACKGROUND_CROP_POSITION = "profile_background_crop_position"
    const val KEY_PROFILE_BACKGROUND_DISPLAY_MODE = "profile_background_display_mode"
    const val KEY_PROFILE_BACKGROUND_BLUR = "profile_background_blur"
    const val KEY_PROFILE_BACKGROUND_TRANSPARENCY = "profile_background_transparency"
    const val KEY_PROFILE_BACKGROUND_CARD_BLUR = "profile_background_card_blur"
    const val KEY_PROFILE_BACKGROUND_CARD_TRANSPARENCY = "profile_background_card_transparency"
    const val KEY_READER_BG_LIGHT_IMAGES = "reader_bg_light_images"
    const val KEY_READER_BG_DARK_IMAGES = "reader_bg_dark_images"
    const val KEY_READER_BG_LIGHT_CURRENT = "reader_bg_light_current"
    const val KEY_READER_BG_DARK_CURRENT = "reader_bg_dark_current"

    private const val KEY_ASSOCIATION_SOURCE_PREFIX = "association_source_"
    private const val KEY_ONLINE_SOURCE_PREFIX = "online_source_"
    const val DEFAULT_MODULE_ENABLED = true
    const val DEFAULT_ASSOCIATION_ENABLED = true
    const val DEFAULT_ASSOCIATION_MANUAL_EDIT_ENABLED = false
    const val DEFAULT_ASSOCIATION_MANUAL_EDIT_UNLOCKED = false
    const val DEFAULT_ASSOCIATION_UNLINK_ENABLED = false
    const val DEFAULT_ASSOCIATION_COVER_FIX_ENABLED = false
    const val DEFAULT_READER_ENABLED = true
    const val DEFAULT_READER_LONG_PRESS_ENABLED = false
    const val DEFAULT_READER_AUTO_PAGE_ENABLED = false
    const val DEFAULT_READER_OVERWRITE_CHECK_ENABLED = false
    const val DEFAULT_READER_EDIT_OVERWRITE_ENABLED = false
    const val DEFAULT_READER_DICTIONARY_ENABLED = true
    const val DEFAULT_READER_COMPACT_SELECTION_MENU_ENABLED = false
    const val DEFAULT_READER_DIALOGUE_HIGHLIGHT_ENABLED = false
    const val DEFAULT_READER_SELECTION_HIGHLIGHT_ENABLED = false
    const val DEFAULT_READER_HIGHLIGHT_PERFORMANCE_LOG_ENABLED = false
    const val DEFAULT_HOST_CRASH_UPLOAD_ENABLED = false
    const val DEFAULT_CONCISE_LOG_ENABLED = true
    const val DEFAULT_INLINE_SEARCH_ICON_ENABLED = true
    const val DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR = "#FF9800"
    const val DEFAULT_READER_DIALOGUE_HIGHLIGHT_FONT = ""
    const val DEFAULT_FONT_ENABLED = true
    const val DEFAULT_FONT_SETTINGS_ENABLED = false
    const val DEFAULT_ACCOUNT_ENABLED = true
    const val DEFAULT_ACCOUNT_EXPORT_ENABLED = false
    const val DEFAULT_ACCOUNT_CACHE_CLEANUP_ENABLED = false
    const val DEFAULT_EDIT_ENABLED = true
    const val DEFAULT_EDIT_FILE_ENABLED = false
    const val DEFAULT_CLOUD_ENABLED = true
    const val DEFAULT_CLOUD_WEBDAV_ENABLED = true
    const val DEFAULT_CLOUD_SYNC_EXTENSION_ENABLED = false
    const val DEFAULT_SYNC_BOOK_LIMIT = 100
    const val MAX_SYNC_BOOK_LIMIT = 100000
    const val DEFAULT_API_DEBUG_UNLOCKED = false
    const val DEFAULT_CLOUD_LOCAL_LIBRARY_ENABLED = true
    const val DEFAULT_CLOUD_EXTENDED_DISPLAY_ENABLED = false
    const val DEFAULT_CLOUD_DOWNLOAD_CANCEL_ENABLED = false
    const val DEFAULT_ROTATION_ENABLED = true
    const val DEFAULT_ROTATION_AUTO_ENABLED = false
    const val DEFAULT_ROTATION_PORTRAIT_LOCK_ENABLED = false
    const val DEFAULT_ROTATION_LANDSCAPE_LOCK_ENABLED = false
    const val DEFAULT_ROTATION_REVERSE_ENABLED = false
    const val DEFAULT_PROFILE_BACKGROUND_ENABLED = false
    const val DEFAULT_PROFILE_BACKGROUND_COLOR = "#80000000"
    const val DEFAULT_PROFILE_BACKGROUND_USE_IMAGE = false
    const val DEFAULT_PROFILE_BACKGROUND_IMAGE = ""
    const val DEFAULT_PROFILE_BACKGROUND_IMAGE_URL = ""
    const val PROFILE_BACKGROUND_CROP_TOP = "top"
    const val PROFILE_BACKGROUND_CROP_CENTER = "center"
    const val PROFILE_BACKGROUND_CROP_BOTTOM = "bottom"
    const val DEFAULT_PROFILE_BACKGROUND_CROP_POSITION = PROFILE_BACKGROUND_CROP_TOP
    const val PROFILE_BACKGROUND_DISPLAY_COVER = "cover"
    const val PROFILE_BACKGROUND_DISPLAY_FIT_WIDTH = "fit_width"
    const val PROFILE_BACKGROUND_DISPLAY_FIT_HEIGHT = "fit_height"
    const val DEFAULT_PROFILE_BACKGROUND_DISPLAY_MODE = PROFILE_BACKGROUND_DISPLAY_COVER
    const val DEFAULT_PROFILE_BACKGROUND_BLUR = 50
    const val DEFAULT_PROFILE_BACKGROUND_TRANSPARENCY = 0
    const val DEFAULT_PROFILE_BACKGROUND_CARD_BLUR = 50
    const val DEFAULT_PROFILE_BACKGROUND_CARD_TRANSPARENCY = 4
    const val DEFAULT_READER_BG_CURRENT = ""
    val ROTATION_BASE_KEYS = setOf(
        KEY_ROTATION_AUTO_ENABLED,
        KEY_ROTATION_PORTRAIT_LOCK_ENABLED,
        KEY_ROTATION_LANDSCAPE_LOCK_ENABLED,
    )

    const val KEY_FONT_GLOBAL_FAMILY = "font_global_family"
    const val KEY_FONT_MAPPING_SONG = "font_mapping_song"
    const val KEY_FONT_MAPPING_KAI = "font_mapping_kai"
    const val KEY_READER_DIALOGUE_HIGHLIGHT_COLOR = "reader_dialogue_highlight_color"
    const val KEY_READER_DIALOGUE_HIGHLIGHT_FONT = "reader_dialogue_highlight_font"
    const val KEY_READER_HIGHLIGHT_STYLES = "reader_highlight_styles"
    const val KEY_READER_HIGHLIGHT_RULES = "reader_highlight_rules"
    const val KEY_READER_HIGHLIGHT_DEFAULT_LIGHT_STYLE_ID = "reader_highlight_default_light_style_id"
    const val KEY_READER_HIGHLIGHT_DEFAULT_DARK_STYLE_ID = "reader_highlight_default_dark_style_id"
    const val KEY_READER_HIGHLIGHT_BOOK_GLOBAL_RULES = "reader_highlight_book_global_rules"
    const val KEY_ONLINE_EPUB_STYLES = "online_epub_styles"
    const val KEY_ONLINE_EPUB_STYLES_REMOVED = "online_epub_styles_removed"
    const val KEY_ONLINE_EPUB_STYLE_SELECTION = "online_epub_style_selection"
    const val KEY_ONLINE_EPUB_HEADER_SCOPE = "online_epub_header_scope"
    const val DEFAULT_READER_HIGHLIGHT_STYLE_ID = "default"
    const val DEFAULT_READER_HIGHLIGHT_LIGHT_STYLE_ID = "builtin_rainbow_glass"
    const val DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID = DEFAULT_READER_HIGHLIGHT_STYLE_ID
    const val READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID = "__default_light__"
    const val READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID = "__default_dark__"
    const val LEGACY_READER_HIGHLIGHT_LIGHT_STYLE_ID = "default_light"
    const val LEGACY_READER_HIGHLIGHT_DARK_STYLE_ID = "default_dark"
    const val BUILTIN_READER_HIGHLIGHT_RAINBOW_GLASS_STYLE_ID = "builtin_rainbow_glass"
    const val DEFAULT_READER_DOUBLE_QUOTE_RULE_ID = "double_quote_dialogue"
    const val DEFAULT_READER_SINGLE_QUOTE_RULE_ID = "single_quote_phrase"

    const val READER_HIGHLIGHT_CROSS_PARAGRAPH_LIMIT = 7

    const val WANFENGLI_SOURCE_GROUP_ID = "wanfengli"
    const val KEY_WANFENGLI_HIDDEN_MIGRATED = "wanfengli_hidden_source_migrated"
    val DEFAULT_SEARCH_SOURCE_GROUP_IDS = setOf("fanqie")

    fun searchSourceKey(groupId: String): String = "$KEY_ASSOCIATION_SOURCE_PREFIX$groupId"

    fun onlineSourceKey(sourceId: String): String = "$KEY_ONLINE_SOURCE_PREFIX$sourceId"

    fun defaultAssociationSearchSources(): Map<String, Boolean> =
        DEFAULT_SEARCH_SOURCE_GROUP_IDS.associateWith { true }

    fun isSearchSourceGroupDefaultEnabled(groupId: String): Boolean =
        groupId in DEFAULT_SEARCH_SOURCE_GROUP_IDS

    fun searchSourceGroupId(source: BookSource): String? =
        source.id

    fun normalizeRotationSelection(
        autoEnabled: Boolean,
        portraitLockEnabled: Boolean,
        landscapeLockEnabled: Boolean,
    ): RotationSelection =
        when {
            autoEnabled -> RotationSelection(autoEnabled = true)
            portraitLockEnabled -> RotationSelection(portraitLockEnabled = true)
            landscapeLockEnabled -> RotationSelection(landscapeLockEnabled = true)
            else -> RotationSelection()
        }
}

data class SearchSourceGroup(
    val id: String,
    val title: String,
    val sources: Set<BookSource>,
)

data class ModuleSettingsSnapshot(
    val moduleEnabled: Boolean = ModuleSettings.DEFAULT_MODULE_ENABLED,
    val apiDebugUnlocked: Boolean = ModuleSettings.DEFAULT_API_DEBUG_UNLOCKED,
    val associationEnabled: Boolean = ModuleSettings.DEFAULT_ASSOCIATION_ENABLED,
    val associationManualEditEnabled: Boolean = ModuleSettings.DEFAULT_ASSOCIATION_MANUAL_EDIT_ENABLED,
    val associationManualEditUnlocked: Boolean = ModuleSettings.DEFAULT_ASSOCIATION_MANUAL_EDIT_UNLOCKED,
    val associationUnlinkEnabled: Boolean = ModuleSettings.DEFAULT_ASSOCIATION_UNLINK_ENABLED,
    val associationCoverFixEnabled: Boolean = ModuleSettings.DEFAULT_ASSOCIATION_COVER_FIX_ENABLED,
    val readerEnabled: Boolean = ModuleSettings.DEFAULT_READER_ENABLED,
    val readerLongPressEnabled: Boolean = ModuleSettings.DEFAULT_READER_LONG_PRESS_ENABLED,
    val readerAutoPageEnabled: Boolean = ModuleSettings.DEFAULT_READER_AUTO_PAGE_ENABLED,
    val readerPageAnimationEnabled: Boolean = true,
    val readerOverwriteCheckEnabled: Boolean = ModuleSettings.DEFAULT_READER_OVERWRITE_CHECK_ENABLED,
    val readerEditOverwriteEnabled: Boolean = ModuleSettings.DEFAULT_READER_EDIT_OVERWRITE_ENABLED,
    val readerDictionaryEnabled: Boolean = ModuleSettings.DEFAULT_READER_DICTIONARY_ENABLED,
    val readerCompactSelectionMenuEnabled: Boolean = ModuleSettings.DEFAULT_READER_COMPACT_SELECTION_MENU_ENABLED,
    val readerDialogueHighlightEnabled: Boolean = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_ENABLED,
    val readerSelectionHighlightEnabled: Boolean = ModuleSettings.DEFAULT_READER_SELECTION_HIGHLIGHT_ENABLED,
    val readerHighlightPerformanceLogEnabled: Boolean = ModuleSettings.DEFAULT_READER_HIGHLIGHT_PERFORMANCE_LOG_ENABLED,
    val hostCrashUploadEnabled: Boolean = ModuleSettings.DEFAULT_HOST_CRASH_UPLOAD_ENABLED,
    val conciseLogEnabled: Boolean = ModuleSettings.DEFAULT_CONCISE_LOG_ENABLED,
    val inlineSearchIconEnabled: Boolean = ModuleSettings.DEFAULT_INLINE_SEARCH_ICON_ENABLED,
    val shelfHideSync: Boolean = false,
    val shelfStyleButton: Boolean = false,
    val shelfDisableCoverFade: Boolean = false,
    val shelfBatchUpdate: Boolean = false,
    val shelfAutoUpdate: Boolean = false,
    val shelfCurrentOnly: Boolean = false,
    val shelfSkipCompleted: Boolean = false,
    val homeDefaultPageEnabled: Boolean = true,
    val onlineDiscoverEnabled: Boolean = true,
    val bookImageSelectionEnabled: Boolean = true,
    val bookLocalExportEnabled: Boolean = true,
    val bookBackupScrollEnabled: Boolean = true,
    val accountPreferenceRestoreEnabled: Boolean = true,
    val accountSwitchEntryEnabled: Boolean = true,
    val fontEnabled: Boolean = ModuleSettings.DEFAULT_FONT_ENABLED,
    val fontSettingsEnabled: Boolean = ModuleSettings.DEFAULT_FONT_SETTINGS_ENABLED,
    val accountEnabled: Boolean = ModuleSettings.DEFAULT_ACCOUNT_ENABLED,
    val accountExportEnabled: Boolean = ModuleSettings.DEFAULT_ACCOUNT_EXPORT_ENABLED,
    val accountCacheCleanupEnabled: Boolean = ModuleSettings.DEFAULT_ACCOUNT_CACHE_CLEANUP_ENABLED,
    val editEnabled: Boolean = ModuleSettings.DEFAULT_EDIT_ENABLED,
    val editFileEnabled: Boolean = ModuleSettings.DEFAULT_EDIT_FILE_ENABLED,
    val cloudEnabled: Boolean = ModuleSettings.DEFAULT_CLOUD_ENABLED,
    val cloudWebDavEnabled: Boolean = ModuleSettings.DEFAULT_CLOUD_WEBDAV_ENABLED,
    val cloudSyncExtensionEnabled: Boolean = ModuleSettings.DEFAULT_CLOUD_SYNC_EXTENSION_ENABLED,
    val cloudGitHubSyncEnabled: Boolean = cloudSyncExtensionEnabled,
    val syncBookLimitEnabled: Boolean = false,
    val syncBookLimit: Int = ModuleSettings.DEFAULT_SYNC_BOOK_LIMIT,
    val cloudLocalLibraryEnabled: Boolean = ModuleSettings.DEFAULT_CLOUD_LOCAL_LIBRARY_ENABLED,
    val cloudExtendedDisplayEnabled: Boolean = ModuleSettings.DEFAULT_CLOUD_EXTENDED_DISPLAY_ENABLED,
    val cloudDownloadCancelEnabled: Boolean = ModuleSettings.DEFAULT_CLOUD_DOWNLOAD_CANCEL_ENABLED,
    val rotationEnabled: Boolean = ModuleSettings.DEFAULT_ROTATION_ENABLED,
    val rotation: RotationSelection = RotationSelection(),
    val rotationReverseEnabled: Boolean = ModuleSettings.DEFAULT_ROTATION_REVERSE_ENABLED,
    val profileBackgroundEnabled: Boolean = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_ENABLED,
    val profileBackgroundColor: String = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_COLOR,
    val profileBackgroundUseImage: Boolean = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_USE_IMAGE,
    val profileBackgroundImage: String = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_IMAGE,
    val profileBackgroundImageUrl: String = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_IMAGE_URL,
    val profileBackgroundCropPosition: String = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_CROP_POSITION,
    val profileBackgroundDisplayMode: String = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_DISPLAY_MODE,
    val profileBackgroundBlur: Int = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_BLUR,
    val profileBackgroundTransparency: Int = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_TRANSPARENCY,
    val profileBackgroundCardBlur: Int = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_CARD_BLUR,
    val profileBackgroundCardTransparency: Int = ModuleSettings.DEFAULT_PROFILE_BACKGROUND_CARD_TRANSPARENCY,
    val readerBgLightImages: List<String> = emptyList(),
    val readerBgDarkImages: List<String> = emptyList(),
    val readerBgLightCurrent: String = ModuleSettings.DEFAULT_READER_BG_CURRENT,
    val readerBgDarkCurrent: String = ModuleSettings.DEFAULT_READER_BG_CURRENT,
    val associationSearchSources: Map<String, Boolean> = ModuleSettings.defaultAssociationSearchSources(),
) {
    val canRunAssociation: Boolean
        get() = moduleEnabled

    val canRunAssociationSearch: Boolean
        get() = canRunAssociation && associationSearchSources.any { it.value }

    val canUseManualEdit: Boolean
        get() = canRunAssociation && associationManualEditUnlocked && associationManualEditEnabled

    val canUseAssociationUnlink: Boolean
        get() = canRunAssociation && associationUnlinkEnabled

    val canUseAssociationCoverFix: Boolean
        get() = canRunAssociation && associationCoverFixEnabled

    val canRunReaderLongPress: Boolean
        get() = moduleEnabled && readerLongPressEnabled

    val canRunReaderAutoPage: Boolean
        get() = moduleEnabled && readerAutoPageEnabled

    val canRunReaderOverwriteCheck: Boolean
        get() = moduleEnabled && readerOverwriteCheckEnabled

    val canEditReaderSelection: Boolean
        get() = moduleEnabled && readerEditOverwriteEnabled

    val canShowReaderDictionary: Boolean
        get() = moduleEnabled && readerDictionaryEnabled

    val canUseCompactReaderSelectionMenu: Boolean
        get() = moduleEnabled && readerCompactSelectionMenuEnabled

    val canHighlightReaderDialogue: Boolean
        get() = moduleEnabled && readerDialogueHighlightEnabled

    val canHighlightReaderSelection: Boolean
        get() = moduleEnabled && readerSelectionHighlightEnabled

    val canLogReaderHighlightPerformance: Boolean
        get() = moduleEnabled && readerHighlightPerformanceLogEnabled && !conciseLogEnabled

    val canLogCompletionVerbose: Boolean
        get() = moduleEnabled && !conciseLogEnabled

    val canRunFontCompletion: Boolean
        get() = moduleEnabled

    val canUseFontSettings: Boolean
        get() = moduleEnabled

    val canRunAccountCompletion: Boolean
        get() = moduleEnabled

    val canRunAccountDataExport: Boolean
        get() = canRunAccountCompletion && accountExportEnabled

    val canShowAccountSwitchEntry: Boolean
        get() = canRunAccountCompletion && accountSwitchEntryEnabled

    val canRunStartupCacheCleanup: Boolean
        get() = canRunAccountCompletion && accountCacheCleanupEnabled

    val canRunEditCompletion: Boolean
        get() = moduleEnabled

    val canUseFileEdit: Boolean
        get() = moduleEnabled && editFileEnabled

    val canRunWebDavCloud: Boolean
        get() = moduleEnabled && cloudWebDavEnabled

    val canRunWebDavSync: Boolean
        get() = moduleEnabled && cloudSyncExtensionEnabled

    val canRunGitHubSync: Boolean
        get() = moduleEnabled && cloudGitHubSyncEnabled

    val hasShelfSync: Boolean
        get() = cloudSyncExtensionEnabled || cloudGitHubSyncEnabled

    val canRunLocalLibraryCloud: Boolean
        get() = moduleEnabled && cloudLocalLibraryEnabled

    val canUseCloudExtendedDisplay: Boolean
        get() = moduleEnabled && cloudExtendedDisplayEnabled

    val canCancelCloudDownload: Boolean
        get() = moduleEnabled && cloudDownloadCancelEnabled

    val canApplyRotation: Boolean
        get() = moduleEnabled &&
            (rotation.autoEnabled || rotation.portraitLockEnabled || rotation.landscapeLockEnabled)

    val canShowProfileBackground: Boolean
        get() = moduleEnabled && profileBackgroundEnabled && profileBackgroundUseImage && profileBackgroundImage.isNotBlank()

    fun readerBgImages(dark: Boolean): List<String> =
        if (dark) readerBgDarkImages else readerBgLightImages

    fun readerBgCurrent(dark: Boolean): String =
        if (dark) readerBgDarkCurrent else readerBgLightCurrent

    val enabledAssociationSearchSources: Set<BookSource>
        get() = emptySet()

    fun enabledAssociationSearchSources(searchSourceGroups: List<SearchSourceGroup>): Set<BookSource> =
        searchSourceGroups
            .filter { isSearchSourceGroupEnabled(it.id) }
            .flatMapTo(linkedSetOf<BookSource>()) { it.sources }

    fun isSearchSourceGroupEnabled(groupId: String): Boolean =
        associationSearchSources[groupId] ?: ModuleSettings.isSearchSourceGroupDefaultEnabled(groupId)

    fun isSearchSourceEnabled(source: BookSource): Boolean {
        return isSearchSourceGroupEnabled(source.id)
    }
}

data class RotationSelection(
    val autoEnabled: Boolean = ModuleSettings.DEFAULT_ROTATION_AUTO_ENABLED,
    val portraitLockEnabled: Boolean = ModuleSettings.DEFAULT_ROTATION_PORTRAIT_LOCK_ENABLED,
    val landscapeLockEnabled: Boolean = ModuleSettings.DEFAULT_ROTATION_LANDSCAPE_LOCK_ENABLED,
)

data class FontSettingsSnapshot(
    val globalFamily: String = "",
    val songMapping: String = "",
    val kaiMapping: String = "",
)

data class ReaderDialogueHighlightSettingsSnapshot(
    val color: String = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR,
    val fontFamily: String = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_FONT,
)

data class ReaderHighlightSettingsSnapshot(
    val styles: List<ReaderHighlightStyle> = ReaderHighlightStyle.builtIns(),
    val rules: List<ReaderHighlightRule> = ReaderHighlightRule.defaults(),
    val defaultLightStyleId: String = ModuleSettings.DEFAULT_READER_HIGHLIGHT_LIGHT_STYLE_ID,
    val defaultDarkStyleId: String = ModuleSettings.DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID,
    val bookGlobalRules: Map<String, Set<String>> = emptyMap(),
) {
    fun resolvedStyleId(id: String): String =
        when (id) {
            ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID -> defaultLightStyleId
            ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID -> defaultDarkStyleId
            else -> id
        }

    fun styleById(id: String): ReaderHighlightStyle =
        styles.firstOrNull { it.id == resolvedStyleId(id) } ?: styles.firstOrNull() ?: ReaderHighlightStyle.defaultLight()

    fun defaultLightStyle(): ReaderHighlightStyle = styleById(defaultLightStyleId)

    fun defaultDarkStyle(): ReaderHighlightStyle = styleById(defaultDarkStyleId)

    fun globalRulesEnabledForBook(bookKey: String, bookTitle: String = ReaderHighlightBookContext.bookTitle): Set<String>? {
        bookGlobalRules[bookKey]?.let { return it }
        if (bookGlobalRules.isEmpty()) return null
        val book = HighlightBookKey(bookKey, bookTitle)
        var best = HighlightBookKey.Match.None
        var enabled: Set<String>? = null
        for ((key, ids) in bookGlobalRules) {
            val match = book.match(key)
            if (match > best) {
                best = match
                enabled = ids
            }
        }
        return enabled
    }

    internal fun updatedBookGlobalRules(bookKey: String, bookTitle: String, enabled: Set<String>?): Map<String, Set<String>> {
        val book = HighlightBookKey(bookKey, bookTitle)
        return buildMap {
            for ((key, ids) in bookGlobalRules) {
                if (!book.matches(key)) put(key, ids)
            }
            if (enabled != null) put(bookKey, enabled)
        }
    }

    fun globalRules(): List<ReaderHighlightRule> =
        rules.filter { it.bookKey.isBlank() }

    val enabledRuleCount: Int
        get() = rules.count { it.enabled && !it.missingPattern }

    fun enabledGlobalRuleIds(): Set<String> =
        globalRules().filter { it.enabled && !it.missingPattern }.map { it.id }.toSet()

    fun effectiveGlobalRuleIdsForBook(bookKey: String, bookTitle: String = ReaderHighlightBookContext.bookTitle): Set<String> =
        globalRulesEnabledForBook(bookKey, bookTitle) ?: enabledGlobalRuleIds()

    fun bookRules(bookKey: String): List<ReaderHighlightRule> =
        rules.filter { it.bookKey == bookKey }

    fun bookRules(bookKey: String, bookTitle: String): List<ReaderHighlightRule> {
        val book = HighlightBookKey(bookKey, bookTitle)
        return rules.filter { book.matches(it.bookKey, it.bookTitle) }
    }

    fun bookRuleGroups(): List<ReaderHighlightBookRuleGroup> =
        rules
            .filter { it.bookKey.isNotBlank() }
            .groupBy { it.bookKey }
            .map { (bookKey, items) ->
                ReaderHighlightBookRuleGroup(
                    bookKey = bookKey,
                    bookTitle = items.firstNotNullOfOrNull { it.bookTitle.takeIf(String::isNotBlank) } ?: "本书",
                    enabledCount = items.count { it.enabled && !it.missingPattern },
                    totalCount = items.size,
                )
            }
            .sortedBy { it.bookTitle }
}

data class ReaderHighlightBookRuleGroup(
    val bookKey: String,
    val bookTitle: String,
    val enabledCount: Int,
    val totalCount: Int,
)

data class ReaderHighlightStyle(
    val id: String,
    val name: String,
    val color: String,
    val fontFamily: String = "",
    val css: String = "",
    val ninePatchPath: String = "",
    val ninePatchSlice: String = "",
    val darkUsesLight: Boolean = true,
    val darkColor: String = "",
    val darkFontFamily: String = "",
    val darkCss: String = "",
    val darkNinePatchPath: String = "",
    val darkNinePatchSlice: String = "",
) {
    fun colorForTheme(dark: Boolean): String =
        if (dark && !darkUsesLight) darkColor.ifBlank { color } else color

    fun fontFamilyForTheme(dark: Boolean): String =
        if (dark && !darkUsesLight) darkFontFamily.ifBlank { fontFamily } else fontFamily

    fun cssForTheme(dark: Boolean): String =
        if (dark && !darkUsesLight) darkCss.ifBlank { css } else css

    fun ninePatchPathForTheme(dark: Boolean): String =
        if (dark && !darkUsesLight) darkNinePatchPath.ifBlank { ninePatchPath } else ninePatchPath

    fun ninePatchSliceForTheme(dark: Boolean): String =
        if (dark && !darkUsesLight) darkNinePatchSlice.ifBlank { ninePatchSlice } else ninePatchSlice

    companion object {
        fun default(
            color: String = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR,
            fontFamily: String = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_FONT,
        ): ReaderHighlightStyle = orangeDefault(color, fontFamily)

        fun defaultLight(): ReaderHighlightStyle =
            ReaderHighlightStyle(
                id = ModuleSettings.BUILTIN_READER_HIGHLIGHT_RAINBOW_GLASS_STYLE_ID,
                name = "彩色玻璃·紫",
                color = "#5A2E7F",
                css = "background-size: 100% 100%; color: rgba(90,46,127,1); padding-left: 16.0px; padding-right: 16.0px; padding-top: 9.0px; padding-bottom: 9.0px; font-size: 0.9em",
                ninePatchPath = "asset://reader_highlight/rainbow_glass.png",
            )

        fun defaultDark(
            color: String = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR,
            fontFamily: String = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_FONT,
        ): ReaderHighlightStyle =
            ReaderHighlightStyle(
                id = ModuleSettings.DEFAULT_READER_HIGHLIGHT_DARK_STYLE_ID,
                name = "橙色默认",
                color = color,
                fontFamily = fontFamily,
                css = "font-size: 0.9em",
            )

        fun orangeDefault(
            color: String = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_COLOR,
            fontFamily: String = ModuleSettings.DEFAULT_READER_DIALOGUE_HIGHLIGHT_FONT,
        ): ReaderHighlightStyle =
            ReaderHighlightStyle(
                id = ModuleSettings.DEFAULT_READER_HIGHLIGHT_STYLE_ID,
                name = "橙色默认",
                color = color,
                fontFamily = fontFamily,
                css = "font-size: 0.9em",
            )

        fun builtIns(): List<ReaderHighlightStyle> =
            listOf(defaultLight(), orangeDefault())
    }
}

data class ReaderHighlightRule(
    val id: String,
    val name: String,
    val type: ReaderHighlightRuleType,
    val styleId: String = ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID,
    val darkStyleId: String = ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID,
    val enabled: Boolean = true,
    val pattern: String = "",
    val bookKey: String = "",
    val bookTitle: String = "",

    val allowCrossParagraph: Boolean = false,
) {
    val needsPattern: Boolean
        get() = type in READER_HIGHLIGHT_PATTERN_TYPES

    val missingPattern: Boolean
        get() = needsPattern && pattern.isBlank()

    val supportsCrossParagraph: Boolean
        get() = type in READER_HIGHLIGHT_CROSS_PARAGRAPH_TYPES

    fun styleIdForTheme(dark: Boolean): String =
        if (dark) {
            darkStyleId.ifBlank { ModuleSettings.READER_HIGHLIGHT_DARK_DEFAULT_REFERENCE_ID }
        } else {
            styleId.ifBlank { ModuleSettings.READER_HIGHLIGHT_LIGHT_DEFAULT_REFERENCE_ID }
        }

    fun appliesToBook(currentBookKey: String, currentBookTitle: String = ""): Boolean =
        readerHighlightBookIdentityMatches(
            storedBookKey = bookKey,
            storedBookTitle = bookTitle,
            currentBookKey = currentBookKey,
            currentBookTitle = currentBookTitle,
        )

    companion object {
        fun defaults(): List<ReaderHighlightRule> =
            listOf(
                ReaderHighlightRule(
                    id = ModuleSettings.DEFAULT_READER_DOUBLE_QUOTE_RULE_ID,
                    name = "双引号对话",
                    type = ReaderHighlightRuleType.DoubleQuoteDialogue,
                ),
                ReaderHighlightRule(
                    id = ModuleSettings.DEFAULT_READER_SINGLE_QUOTE_RULE_ID,
                    name = "单引号词组",
                    type = ReaderHighlightRuleType.SingleQuotePhrase,
                ),
            )
    }
}

enum class ReaderHighlightRuleType {
    DoubleQuoteDialogue,
    SingleQuotePhrase,
    FixedText,
    Regex,

    Range,
}

val READER_HIGHLIGHT_SELECTABLE_TYPES: List<ReaderHighlightRuleType> = listOf(
    ReaderHighlightRuleType.FixedText,
    ReaderHighlightRuleType.Regex,
    ReaderHighlightRuleType.Range,
)

val READER_HIGHLIGHT_PATTERN_TYPES: Set<ReaderHighlightRuleType> = setOf(
    ReaderHighlightRuleType.FixedText,
    ReaderHighlightRuleType.Regex,
    ReaderHighlightRuleType.Range,
)

val READER_HIGHLIGHT_CROSS_PARAGRAPH_TYPES: Set<ReaderHighlightRuleType> = setOf(
    ReaderHighlightRuleType.Regex,
    ReaderHighlightRuleType.Range,
)

object ReaderHighlightBookContext {
    @Volatile var bookKey: String = ""
    @Volatile var bookTitle: String = ""
    private val runtimeVersion = java.util.concurrent.atomic.AtomicLong()
    @Volatile var refreshRequester: ((String) -> Unit)? = null

    fun update(bookKey: String, bookTitle: String) {
        this.bookKey = bookKey
        this.bookTitle = bookTitle
    }

    fun version(): Long = runtimeVersion.get()

    fun bumpVersion(source: String, requestRefresh: Boolean = true) {
        runtimeVersion.incrementAndGet()
        if (requestRefresh) refreshRequester?.invoke(source)
    }
}

/** bookKeyFromBook joins the optional EPUB directory, book ID, UUID and title in that order. */
internal class HighlightBookKey(key: String, private val title: String) {
    enum class Match { None, Title, Path, Id, Uuid, Exact }

    private val raw = key.trim()
    private val parts = raw.split('|')
    private val path: String? = parts.first().takeIf { '/' in it || '\\' in it }?.replace('\\', '/')
    private val identityStart = if (path != null) 1 else 0
    private val number = parts.getOrNull(identityStart)?.trim()?.toLongOrNull()
    private val id = number?.takeIf { it > 0L }
    private val uuidIndex = if (number == null) identityStart else identityStart + 1
    private val uuid = parts.getOrNull(uuidIndex)?.trim()?.takeIf {
        it.isNotEmpty() && (uuidIndex < parts.lastIndex || it.isUuid())
    }

    fun matches(storedKey: String, storedTitle: String = ""): Boolean = match(storedKey, storedTitle) != Match.None

    fun match(storedKey: String, storedTitle: String = ""): Match {
        if (raw.isEmpty() || storedKey.isBlank()) return Match.None
        if (raw == storedKey.trim()) return Match.Exact
        val stored = HighlightBookKey(storedKey, storedTitle)
        if (uuid != null && stored.uuid != null) {
            if (uuid == stored.uuid) return Match.Uuid
            if (uuid.length == stored.uuid.length && !uuid.equals(stored.uuid, ignoreCase = true)) return Match.None
            if (!uuid.isUuid() || !stored.uuid.isUuid()) return Match.None
            return if (uuid.replace("-", "").equals(stored.uuid.replace("-", ""), ignoreCase = true)) Match.Uuid else Match.None
        }
        if (id != null && stored.id != null) return if (id == stored.id) Match.Id else Match.None
        if (stored.raw == uuid || raw == stored.uuid) return Match.Uuid
        if (path != null && stored.path != null) return if (path == stored.path) Match.Path else Match.None
        // A title-only fallback in the reader must never select or delete another book's ID or path.
        if (stored.id != null || stored.uuid != null ||
            (stored.path != null && id == null && uuid == null)) return Match.None
        val name = stored.displayName()
        return if (name.isNotEmpty() && (name == displayName() || name == parts.last())) Match.Title else Match.None
    }

    private fun displayName(): String = title.ifBlank { parts.last() }.trim()
        .substringAfterLast('/').substringAfterLast('\\').removeSuffix(".epub").removeSuffix(".EPUB").trim()

    private companion object {
        val UUID_PATTERN = Regex("[0-9a-fA-F]{32}|[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
        fun String.isUuid(): Boolean = (length == 32 || length == 36) && UUID_PATTERN.matches(this)
    }
}

internal fun readerHighlightBookIdentityMatches(
    storedBookKey: String,
    storedBookTitle: String,
    currentBookKey: String,
    currentBookTitle: String,
): Boolean = HighlightBookKey(currentBookKey, currentBookTitle).matches(storedBookKey, storedBookTitle)
