package com.reamicro.fix.notification

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.SystemClock
import androidx.core.os.BundleCompat
import com.reamicro.fix.R
import com.reamicro.fix.ui.ModuleIconStyle
import com.reamicro.fix.ui.ModuleLauncherIcons
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/**
 * Zero-dependency encoder for Xiaomi HyperOS 3 / 4 Focus Notification V3 (Super Island),
 * strictly aligned with Xiaomi's official templates (`pId=2140` / `2142` / `2143` / `2131` /
 * `2146` / `小米超级岛模板库20260129.pdf` / `岛字符数量规范说明.pdf`) and real-device patterns:
 *
 * - Summary Big Island (`bigIslandArea`):
 *   - Left A-zone (`imageTextInfoLeft`, `type = 1`): semantic vivid icon (`KEY_ISLAND_ICON`) +
 *     concise <=4 CJK subject label.
 *   - Right B-zone: `progressTextInfo` (12-o'clock-start ring `isCCW = true` + compact `%`/stage)
 *     for active progress, or the standalone `textInfo` component for a text-only result.
 * - Summary Small Island (`smallIslandArea`):
 *   - `combinePicInfo` (semantic icon + 12-o'clock-start progress ring) for active progress,
 *     or `picInfo` (semantic icon) for terminal / result states.
 * - Expanded Focus Card — strictly mapped to official OS3 templates with zero zone conflicts:
 *   - [CardTemplate.PROGRESS_ACTIONS] (Template 15): `iconTextInfo` (48dp semantic hero) +
 *     `actions` (circular progress-ring button `type = 1` + circular button `type = 0`).
 *   - [CardTemplate.MULTI_PROGRESS]: `iconTextInfo` (48dp semantic hero) +
 *     `multiProgressInfo` (stage label + 0..4 nodes).
 *   - [CardTemplate.HINT_ACTION] (`hintInfo` `type = 1`): `iconTextInfo` (48dp hero) +
 *     highlighted metric, tag and text button. Result actions can put the app icon in the button.
 *   - [CardTemplate.TEXT_BUTTONS]: `iconTextInfo` (48dp hero) + 1–2 full-width `textButton` pills.
 */
internal object HyperFocusProtocolV3 {
    const val EXTRA_PARAM = "miui.focus.param"
    const val EXTRA_PICS = "miui.focus.pics"
    const val EXTRA_ACTIONS = "miui.focus.actions"

    const val KEY_HERO_LIGHT = "miui.focus.pic_hero_light"
    const val KEY_HERO_DARK = "miui.focus.pic_hero_dark"
    const val KEY_APP_ICON_LIGHT = "miui.focus.pic_app_icon_light"
    const val KEY_APP_ICON_DARK = "miui.focus.pic_app_icon_dark"
    const val KEY_ISLAND_ICON = "miui.focus.pic_island"
    const val KEY_SMALL_ISLAND_ICON = "miui.focus.pic_island_small"
    const val KEY_TICKER_LIGHT = "miui.focus.pic_ticker_light"
    const val KEY_TICKER_DARK = "miui.focus.pic_ticker_dark"

    const val DEFAULT_TARGET_PAGE = "${CloudTaskNotifications.MODULE_PACKAGE_NAME}.ui.ModuleMainActivity"

    private const val OUTER_GLOW_SRC = "outer_glow"
    private const val DEFAULT_ACCENT_HEX = "#006EFF"
    // NotificationProgressDrawable uses @color/multiprogressColor on this ROM for unfinished
    // segments and future nodes. Template 22 has no track field; use its native color for our rings.
    internal const val PROGRESS_TRACK_HEX = "#8484846B"
    private const val TITLE_LIGHT_HEX = "#111111"
    private const val TITLE_DARK_HEX = "#FFFFFF"
    private const val CONTENT_LIGHT_HEX = "#666666"
    private const val CONTENT_DARK_HEX = "#A8B0BC"
    private const val MAX_ACTIONS = 2
    private const val MAX_PARAM_UTF8_BYTES = 3072
    private const val SAFE_PARAM_TARGET_BYTES = 2920
    private const val ICON_SIZE_PX = 96
    private val BOOK_BRACKETS_REGEX = Regex("^[《「『【\\[(]+|[》」』】\\])]+$")
    private val ADDED_CHAPTERS_REGEX = Regex("新增\\s*(\\d+)\\s*章")
    private val SEQUENCE_COUNTER = AtomicLong()

    internal enum class CardTemplate {
        /** Official OS3 Template 15: `iconTextInfo` + circular progress/normal `actions`. */
        PROGRESS_ACTIONS,
        /** An image and text summary above the segmented progress row. */
        MULTI_PROGRESS,
        /** An image and text summary above a metric and button (`hintInfo.type=1`). */
        HINT_ACTION,
        /** An image and text summary above the text buttons. */
        TEXT_BUTTONS,
    }

    internal enum class ActionIconKind {
        DEFAULT,
        PAUSE,
        CANCEL,
        OPEN,
    }

    private data class StateColors(
        val dark: String,
        val progress: String,
        val textOnLight: String,
        val tagOnDark: String,
        val tagBackground: String,
    )

    // Template 22 accepts just one progress color for the light shade AND the dark floating island.
    // Use that same ink for every active mark, including the glyph and both capsule sizes.
    private val stateColors = mapOf(
        "#006EFF" to StateColors("#459AFF", "#3083F4", "#004EA8", "#62ACFF", "#26006EFF"),
        "#1A9862" to StateColors("#34D399", "#1A9862", "#106740", "#34D399", "#261A9862"),
        "#D97706" to StateColors("#FFB300", "#BA7408", "#854500", "#FFB300", "#26D97706"),
        "#C69516" to StateColors("#F6D365", "#AC7A09", "#755407", "#F6D365", "#26C69516"),
        "#D47614" to StateColors("#FFB74D", "#C57211", "#85490A", "#FFB74D", "#26D47614"),
        "#D93025" to StateColors("#FF6B6B", "#EA5A4F", "#A2241C", "#FF7370", "#26D93025"),
        "#6C5CD6" to StateColors("#A394FF", "#8A73EA", "#523FA9", "#B0A4FF", "#266C5CD6"),
        "#0E9AA7" to StateColors("#38D9E8", "#0E9AA7", "#08636D", "#38D9E8", "#260E9AA7"),
        "#64748B" to StateColors("#94A3B8", "#778AA4", "#40516A", "#B1C2D7", "#2664748B"),
        IslandStatusCopy.HEX_MERCHANT_LOSS to StateColors("#8999AF", "#6E819B", "#384962", "#AABBD1", "#265B6B82"),
        // Host wish quality colors (GREEN #4CAF50, BLUE #2196F3, RED #F44336, GOLD #AD813E)
        // plus GREY/LIMIT slip accents, with contrast-verified light/dark/tag variants.
        "#666153" to StateColors("#C2BAA5", "#8C8474", "#666153", "#C2BAA5", "#26666153"),
        "#4CAF50" to StateColors("#4CAF50", "#388E3C", "#256D29", "#69D06D", "#264CAF50"),
        "#2196F3" to StateColors("#42A5F5", "#1E88E5", "#0B5EA8", "#64B5F6", "#262196F3"),
        "#F44336" to StateColors("#FF6B60", "#E53935", "#B32219", "#FF867C", "#26F44336"),
        "#AD813E" to StateColors("#C99A52", "#A67A37", "#74521D", "#D9AE68", "#26AD813E"),
        "#553C50" to StateColors("#CEADC6", "#A17B98", "#553C50", "#CEADC6", "#26553C50"),
    )

    private fun colorsFor(accent: String): StateColors = stateColors[accent.uppercase()]
        ?: StateColors(accent, accent, "#40516A", "#B1C2D7", "#2664748B")

    internal fun resolveDarkAccentHex(lightHex: String): String = colorsFor(lightHex).dark

    internal fun glyphTintHex(payload: Payload, dark: Boolean): String = when {
        payload.progress != null -> colorsFor(payload.accentHex).progress
        dark -> resolveDarkAccentHex(payload.accentHex)
        else -> payload.accentHex
    }

    /**
     * Expanded Focus V3 ViewHolders (`ModuleNewImageTextViewHolder`, `ModuleTextButtonViewHolder`,
     * `ModuleMultiProgressViewHolder`, `ModuleViewHolder.setAction`) parse strings through `Html.fromHtml`,
     * whereas capsule `bigIslandArea` / `ticker` / `aodTitle` render plain text directly.
     */
    internal fun escapeFocusHtml(text: String): String {
        if ('&' !in text && '<' !in text) return text
        return text.replace("&", "&amp;").replace("<", "&lt;")
    }

    internal fun compactIslandLabel(raw: String, maxCjk: Int = 4, maxAscii: Int = 8): String {
        val cleaned = raw
            .replace(Regex("\\s+"), " ")
            .trim()
            .replace(BOOK_BRACKETS_REGEX, "")
            .trim()
        if (cleaned.isEmpty()) return ""
        val primarySegment = cleaned.substringBefore('：').substringBefore(':').trim().ifEmpty { cleaned }
        val maxColumns = maxOf(maxAscii, maxCjk * 2)
        return takeByColumns(primarySegment, maxColumns)
    }

    /** Approximates the B-zone width (~4 CJK / 8 half-width columns). SystemUI measures the actual space. */
    internal fun compactIslandRightLabel(raw: String): String {
        val cleaned = raw.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return ""
        // The capsule lays this out in two native fields. Keep the whole unit in plain-text fallbacks too.
        if (SIGNED_MINUTES.matches(cleaned)) return cleaned
        ADDED_CHAPTERS_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.let { count ->
            return if (count.length <= 4) "+${count}章" else "有更新"
        }
        return when (cleaned) {
            "更新未完成" -> "未完成"
            "更新已暂停" -> "已暂停"
            "更新已停止" -> "已停止"
            "书架更新完成" -> "已更新"
            else -> takeByColumns(cleaned, maxColumns = 8)
        }
    }

    private val SIGNED_MINUTES = Regex("""(\+[0-9]{1,4})分钟""")

    /** Bounds optional captions using an approximate column count. */
    internal fun compactIslandSubLabel(raw: String, maxColumns: Int = 7): String {
        val cleaned = raw.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return ""
        return takeByColumns(cleaned, maxColumns)
    }

    // Mixed CJK / ASCII capsule labels are measured per glyph (CJK = 2 columns, ASCII = 1) so
    // compact metrics like `+420铜`, `养护5/7`, or `128/320` do not lose their unit.
    private fun takeByColumns(text: String, maxColumns: Int): String {
        val out = StringBuilder(text.length)
        var units = 0
        for (ch in text) {
            val step = if (ch.code in 0x20..0x7E) 1 else 2
            if (units + step > maxColumns) break
            out.append(ch)
            units += step
        }
        return out.toString()
    }

    data class ActionSpec(
        val key: String,
        val title: String,
        val highlighted: Boolean = false,
        val accentHex: String = DEFAULT_ACCENT_HEX,
        val iconKind: ActionIconKind = ActionIconKind.DEFAULT,
        val isProgressButton: Boolean = false,
        val useLauncherIcon: Boolean = false,
    )

    data class ActionBinding(
        val spec: ActionSpec,
        val pendingIntent: PendingIntent,
    )

    data class Payload(
        val title: String,
        val content: String,
        val shortText: String,
        val subContent: String = "",
        val islandLeftText: String = "",
        val islandLeftFrontText: String = "",
        val islandLeftSubText: String = "",
        val islandRightFrontText: String = "",
        val islandRightSubText: String = "",
        val islandTextTurnAnim: Boolean = true,
        val template: CardTemplate? = null,
        val hintTitle: String = "",
        val hintTag: String = "",
        val hintTagAccentHex: String = "",
        val progressTitle: String = "",
        val progressPoints: Int = 0,
        val ticker: String = title,
        val progress: Int? = null,
        val isOngoing: Boolean = false,
        val outerGlow: Boolean = true,
        val enableFloat: Boolean = !isOngoing,
        val islandFirstFloat: Boolean = true,
        val highlightShortText: Boolean = false,
        val accentHex: String = DEFAULT_ACCENT_HEX,
        val badgeKind: NotificationBadgeKind = NotificationBadgeKind.DOWNLOAD,
        val actions: List<ActionSpec> = emptyList(),
        val heroLightKey: String = KEY_HERO_LIGHT,
        val heroDarkKey: String = KEY_HERO_DARK,
        val appIconLightKey: String = KEY_APP_ICON_LIGHT,
        val appIconDarkKey: String = KEY_APP_ICON_DARK,
        val islandIconKey: String = KEY_ISLAND_ICON,
        val tickerLightKey: String = KEY_TICKER_LIGHT,
        val tickerDarkKey: String = KEY_TICKER_DARK,
        val targetPage: String = DEFAULT_TARGET_PAGE,
        val islandTimeoutSeconds: Int? = null,
        val sequence: Long? = null,
        val business: String = "reamicro_download",
        val glyphMotion: IslandGlyphMotion? = IslandGlyphMotion.forBadge(badgeKind),
    )

    internal fun resolveTemplate(payload: Payload): CardTemplate {
        payload.template?.let { return it }
        val hasProgress = payload.progress != null
        return when {
            hasProgress && payload.actions.isNotEmpty() -> CardTemplate.PROGRESS_ACTIONS
            hasProgress -> CardTemplate.MULTI_PROGRESS
            payload.hintTitle.isNotBlank() && payload.actions.isNotEmpty() -> CardTemplate.HINT_ACTION
            payload.actions.size >= 2 -> CardTemplate.TEXT_BUTTONS
            payload.actions.isNotEmpty() -> CardTemplate.HINT_ACTION
            else -> CardTemplate.HINT_ACTION
        }
    }

    fun buildParamJson(payload: Payload): JSONObject {
        var bounded = payload.copy(
            title = payload.title.take(64),
            subContent = payload.subContent.take(32),
            hintTitle = payload.hintTitle.take(36),
            hintTag = payload.hintTag.take(12),
            ticker = payload.ticker.take(48),
            progressTitle = payload.progressTitle.take(48),
            actions = payload.actions.take(MAX_ACTIONS).map { it.copy(title = it.title.take(16)) },
        )
        var json = encodeParamJsonInternal(bounded)
        if (json.toString().toByteArray(Charsets.UTF_8).size <= MAX_PARAM_UTF8_BYTES) {
            return json
        }
        // Long result bodies must never eat into title, hint, ticker, or action budgets.
        while (bounded.content.length > 1) {
            bounded = bounded.copy(content = bounded.content.take((bounded.content.length / 2).coerceAtLeast(1)))
            json = encodeParamJsonInternal(bounded)
            if (json.toString().toByteArray(Charsets.UTF_8).size <= SAFE_PARAM_TARGET_BYTES) return json
        }
        // Preserve independent captions, such as the merchant's next trip time.
        // Escaped titles can still exhaust the budget after the body is shortened.
        while (listOf(bounded.title, bounded.ticker, bounded.progressTitle, bounded.hintTitle).any { it.length > 1 }) {
            bounded = bounded.copy(
                title = bounded.title.take((bounded.title.length / 2).coerceAtLeast(1)),
                ticker = bounded.ticker.take((bounded.ticker.length / 2).coerceAtLeast(1)),
                progressTitle = bounded.progressTitle.take((bounded.progressTitle.length / 2).coerceAtLeast(1)),
                hintTitle = bounded.hintTitle.take((bounded.hintTitle.length / 2).coerceAtLeast(1)),
            )
            json = encodeParamJsonInternal(bounded)
            if (json.toString().toByteArray(Charsets.UTF_8).size <= SAFE_PARAM_TARGET_BYTES) {
                return json
            }
        }
        check(json.toString().toByteArray(Charsets.UTF_8).size <= MAX_PARAM_UTF8_BYTES) { "Focus parameters exceed 3072 bytes" }
        return json
    }

    private fun encodeParamJsonInternal(payload: Payload): JSONObject {
        val safeTitle = payload.title.ifBlank { "阅微补全计划" }.take(64)
        val safeContent = payload.content.ifBlank { " " }
        val safeSubContent = payload.subContent.trim().take(32)
        val safeRightIslandText = compactIslandRightLabel(payload.shortText.ifBlank { safeTitle })
            .ifEmpty { "阅微补全" }
        val safeLeftText = compactIslandLabel(payload.islandLeftText)
        val clampedProgress = payload.progress?.coerceIn(0, 100)
        val boundedActions = payload.actions.take(MAX_ACTIONS)
        val template = resolveTemplate(payload)
        val aodSubject = safeLeftText.ifEmpty { safeTitle.take(10) }

        val paramV2 = JSONObject().apply {
            put("business", payload.business)
            put("updatable", payload.isOngoing)
            put("isShowNotification", true)
            put("enableFloat", payload.enableFloat)
            put("islandFirstFloat", payload.islandFirstFloat)
            put("filterWhenNoPermission", false)
            put("reopen", "reopen")
            payload.sequence?.takeIf { it > 0L }?.let { put("sequence", it) }
            put("ticker", payload.ticker.ifBlank { "$aodSubject · $safeRightIslandText" }.take(48))
            put("tickerPic", payload.tickerLightKey)
            put("tickerPicDark", payload.tickerDarkKey)
            put("aodTitle", "$aodSubject · $safeRightIslandText")
            put("aodPic", payload.islandIconKey)
            if (payload.outerGlow) {
                put("outEffectSrc", OUTER_GLOW_SRC)
            }
            if (payload.targetPage.isNotBlank()) {
                put("smallWindowInfo", JSONObject().put("targetPage", payload.targetPage))
            }
            put(
                "param_island",
                buildIslandJson(
                    payload = payload,
                    safeLeftText = safeLeftText,
                    safeRightText = safeRightIslandText,
                    clampedProgress = clampedProgress,
                    interactive = boundedActions.isNotEmpty() && template != CardTemplate.MULTI_PROGRESS,
                ),
            )
            // A-zone: Official HyperOS 3 iconTextInfo (48dp semantic hero + headline + detail | metadata)
            put("iconTextInfo", JSONObject().apply {
                put("animIconInfo", JSONObject().apply {
                    put("type", 0)
                    put("src", payload.heroLightKey)
                    put("srcDark", payload.heroDarkKey)
                })
                put("title", escapeFocusHtml(safeTitle))
                put("content", escapeFocusHtml(safeContent))
                if (safeSubContent.isNotEmpty()) {
                    put("subContent", escapeFocusHtml(safeSubContent))
                }
                put("colorTitle", TITLE_LIGHT_HEX)
                put("colorTitleDark", TITLE_DARK_HEX)
                put("colorContent", CONTENT_LIGHT_HEX)
                put("colorContentDark", CONTENT_DARK_HEX)
                put("colorSubContent", CONTENT_LIGHT_HEX)
                put("colorSubContentDark", CONTENT_DARK_HEX)
            })
            applyExpandedTemplateZones(
                paramV2 = this,
                template = template,
                payload = payload,
                safeRightIslandText = safeRightIslandText,
                clampedProgress = clampedProgress,
                boundedActions = boundedActions,
            )
        }
        return JSONObject().put(ROOT_PARAM_KEY, paramV2)
    }

    private fun applyExpandedTemplateZones(
        paramV2: JSONObject,
        template: CardTemplate,
        payload: Payload,
        safeRightIslandText: String,
        clampedProgress: Int?,
        boundedActions: List<ActionSpec>,
    ) {
        when (template) {
            CardTemplate.PROGRESS_ACTIONS -> {
                // Official Template 15: iconTextInfo + actions (circular progress button + normal circular button)
                if (boundedActions.isNotEmpty()) {
                    paramV2.put("actions", buildCompactActionsJson(boundedActions, clampedProgress, payload.accentHex))
                }
            }
            CardTemplate.MULTI_PROGRESS -> {
                if (clampedProgress != null) {
                    val progressLabel = payload.progressTitle.ifBlank { "$safeRightIslandText · ${clampedProgress}%" }
                    paramV2.put("multiProgressInfo", JSONObject().apply {
                        // FocusNotifySpecialStyleV3 defaults multiProgressInfo.title to 12dp while
                        // iconTextInfo.content uses 14dp; Html.fromHtml <big> (1.25x) scales it to match.
                        put("title", "<big>${escapeFocusHtml(progressLabel)}</big>")
                        put("progress", clampedProgress)
                        put("color", colorsFor(payload.accentHex).progress)
                        val pts = payload.progressPoints.coerceIn(0, 4)
                        if (pts > 0) {
                            put("points", pts)
                        }
                    })
                }
            }
            CardTemplate.HINT_ACTION -> {
                val primaryAction = boundedActions.firstOrNull()
                if (primaryAction != null) {
                    paramV2.put(
                        "hintInfo",
                        buildHintInfoJson(
                            payload = payload,
                            safeFallbackTitle = safeRightIslandText,
                            action = primaryAction,
                        ),
                    )
                }
            }
            CardTemplate.TEXT_BUTTONS -> {
                if (boundedActions.isNotEmpty()) {
                    paramV2.put("textButton", buildTextButtonsJson(boundedActions))
                }
            }
        }
    }

    fun buildExtrasBundle(context: Context, payload: Payload, actionBindings: List<ActionBinding> = emptyList()): Bundle {
        val boundActions = actionBindings.take(MAX_ACTIONS)
        val effectivePayload = payload.copy(
            actions = boundActions.map { it.spec },
            // SystemUI can retain the last sequence after this process restarts.
            sequence = payload.sequence ?: SEQUENCE_COUNTER.updateAndGet {
                maxOf(it + 1L, SystemClock.elapsedRealtimeNanos())
            },
        )
        val params = buildParamJson(effectivePayload)
        val pictures = buildPictures(context, effectivePayload)
        return Bundle().apply {
            putString(EXTRA_PARAM, params.toString())
            putBundle(EXTRA_PICS, pictures)
            if (boundActions.isNotEmpty()) {
                putBundle(EXTRA_ACTIONS, buildActionsBundle(boundActions, params.getJSONObject(ROOT_PARAM_KEY), pictures))
            }
        }
    }

    fun buildPictures(context: Context, payload: Payload, launcherIconStyle: ModuleIconStyle? = null): Bundle {
        val lightAccentArgb = parseHexOrDefault(glyphTintHex(payload, dark = false), Color.rgb(0, 110, 255))
        val darkAccentArgb = parseHexOrDefault(glyphTintHex(payload, dark = true), Color.rgb(59, 147, 255))
        val glyph = payload.glyphMotion ?: IslandGlyphMotion.forBadge(payload.badgeKind)
        val animateGlyph = payload.glyphMotion != null
        return Bundle().apply {
            putParcelable(payload.heroLightKey, glyph.createIcon(lightAccentArgb, animateGlyph))
            putParcelable(payload.heroDarkKey, glyph.createIcon(darkAccentArgb, animateGlyph))
            putParcelable(payload.islandIconKey, glyph.createIcon(darkAccentArgb, animateGlyph))
            putParcelable(KEY_SMALL_ISLAND_ICON, glyph.createIcon(darkAccentArgb, animate = false))
            // OS2 ticker & monochrome fallback brand glyph
            putParcelable(
                payload.tickerLightKey,
                NotificationBadgeIcons.renderIslandBrandGlyph(context, Color.rgb(22, 27, 38)),
            )
            putParcelable(
                payload.tickerDarkKey,
                NotificationBadgeIcons.renderIslandBrandGlyph(context, Color.WHITE),
            )
            val template = resolveTemplate(payload)
            if (template == CardTemplate.PROGRESS_ACTIONS) {
                val progressColorHex = colorsFor(payload.accentHex).progress
                val progressColorArgb = parseHexOrDefault(progressColorHex, Color.rgb(48, 131, 244))
                val hasProgress = payload.progress != null
                payload.actions.take(MAX_ACTIONS).filter { nativeActionName(it.iconKind) == null }.forEach { spec ->
                    val useProgressRing = spec.isProgressButton && hasProgress
                    val colorTag = if (useProgressRing) progressColorHex else null
                    putParcelable(
                        actionIconKey(spec.key, dark = false, colorHex = colorTag),
                        createCompactActionIcon(spec.iconKind, if (spec.isProgressButton) progressColorArgb else Color.rgb(28, 36, 51)),
                    )
                    putParcelable(
                        actionIconKey(spec.key, dark = true, colorHex = colorTag),
                        createCompactActionIcon(spec.iconKind, if (spec.isProgressButton) progressColorArgb else Color.WHITE),
                    )
                }
            } else if (template == CardTemplate.HINT_ACTION) {
                val primaryAction = payload.actions.firstOrNull()
                if (primaryAction?.useLauncherIcon == true) {
                    val iconStyle = launcherIconStyle ?: ModuleIconStyle.fromKey(
                        runCatching { ModuleLauncherIcons.readChoice(context.applicationContext ?: context).key }.getOrNull(),
                    )
                    putParcelable(
                        payload.appIconLightKey,
                        NotificationBadgeIcons.renderAppIdentityIcon(context, iconStyle, isDark = false),
                    )
                    putParcelable(
                        payload.appIconDarkKey,
                        NotificationBadgeIcons.renderAppIdentityIcon(context, iconStyle, isDark = true),
                    )
                } else if (primaryAction?.iconKind == ActionIconKind.OPEN) {
                    val nextIcon = NotificationBadgeIcons.renderHintActionIcon(
                        iconKind = primaryAction.iconKind,
                        tintColor = Color.WHITE,
                        sizePx = ICON_SIZE_PX,
                    )
                    putParcelable(actionIconKey(primaryAction.key, dark = false), nextIcon)
                    putParcelable(actionIconKey(primaryAction.key, dark = true), nextIcon)
                }
            }
        }
    }

    private fun buildIslandJson(
        payload: Payload,
        safeLeftText: String,
        safeRightText: String,
        clampedProgress: Int?,
        interactive: Boolean,
    ): JSONObject = JSONObject().apply {
        val colors = colorsFor(payload.accentHex)
        put("islandProperty", if (interactive) 2 else 1)
        put("islandOrder", payload.enableFloat)
        put("dismissIsland", false)
        put("needCloseAnimation", true)
        if (payload.highlightShortText) {
            put("highlightColor", colors.dark)
        }
        put(
            "islandTimeout",
            payload.islandTimeoutSeconds?.coerceIn(1, 12 * 60 * 60)
                ?: if (payload.isOngoing) 60 * 60 else 60,
        )
        put("bigIslandArea", JSONObject().apply {
            put("imageTextInfoLeft", JSONObject().apply {
                put("type", 1)
                put("picInfo", JSONObject().apply {
                    put("type", 1)
                    put("pic", payload.islandIconKey)
                })
                if (safeLeftText.isNotEmpty()) {
                    put("textInfo", JSONObject().apply {
                        put("title", safeLeftText)
                        compactIslandSubLabel(payload.islandLeftFrontText).takeIf { it.isNotEmpty() }
                            ?.let { put("frontTitle", it) }
                        compactIslandSubLabel(payload.islandLeftSubText).takeIf { it.isNotEmpty() }
                            ?.let { put("content", it) }
                        put("narrowFont", isNumericOrAscii(safeLeftText))
                        put("showHighlightColor", false)
                        put("turnAnim", payload.islandTextTurnAnim)
                    })
                }
            })
            if (clampedProgress != null) {
                // Official Summary Template 5 (pId=2143): imageTextInfoLeft + progressTextInfo
                put("progressTextInfo", JSONObject().apply {
                    put("progressInfo", buildRingProgressJson(clampedProgress, colors.progress))
                    put("textInfo", JSONObject().apply {
                        put("title", safeRightText)
                        compactIslandSubLabel(payload.islandRightFrontText).takeIf { it.isNotEmpty() }
                            ?.let { put("frontTitle", it) }
                        compactIslandSubLabel(payload.islandRightSubText).takeIf { it.isNotEmpty() }
                            ?.let { put("content", it) }
                        put("narrowFont", isNumericOrAscii(safeRightText))
                        put("showHighlightColor", payload.highlightShortText)
                        put("turnAnim", payload.islandTextTurnAnim)
                    })
                })
            } else {
                put("textInfo", JSONObject().apply {
                    // Summary template 2143 renders title as the main number and content as its smaller trailing unit.
                    val minutes = if (payload.islandRightFrontText.isEmpty() && payload.islandRightSubText.isEmpty())
                        SIGNED_MINUTES.matchEntire(safeRightText) else null
                    val title = minutes?.groupValues?.get(1) ?: safeRightText
                    put("title", title)
                    compactIslandSubLabel(payload.islandRightFrontText).takeIf { it.isNotEmpty() }
                        ?.let { put("frontTitle", it) }
                    (if (minutes == null) compactIslandSubLabel(payload.islandRightSubText) else "分钟").takeIf { it.isNotEmpty() }
                        ?.let { put("content", it) }
                    put("narrowFont", isNumericOrAscii(title))
                    put("showHighlightColor", payload.highlightShortText)
                    put("turnAnim", payload.islandTextTurnAnim)
                })
            }
        })
        put("smallIslandArea", JSONObject().apply {
            val smallPicture = JSONObject().put("type", 1).put("pic", KEY_SMALL_ISLAND_ICON)
            if (clampedProgress != null) {
                // Official Small Island Template 2 (pId=2143): combinePicInfo (semantic icon + progress ring)
                put("combinePicInfo", JSONObject().apply {
                    put("picInfo", smallPicture)
                    put("progressInfo", buildRingProgressJson(clampedProgress, colors.progress))
                })
            } else {
                // Official Small Island Template 1 (pId=2143): semantic icon
                put("picInfo", smallPicture)
            }
        })
    }

    private fun buildHintInfoJson(
        payload: Payload,
        safeFallbackTitle: String,
        action: ActionSpec,
    ): JSONObject = JSONObject().apply {
        val hintTitle = payload.hintTitle.trim().ifEmpty { safeFallbackTitle }.take(36)
        val hintTag = payload.hintTag.trim().take(12)
        val metric = colorsFor(payload.accentHex)
        put("type", 1)
        put("title", escapeFocusHtml(hintTitle))
        put("colorTitle", metric.textOnLight)
        put("colorTitleDark", metric.dark)
        if (hintTag.isNotEmpty()) {
            val colors = colorsFor(payload.hintTagAccentHex.ifBlank { payload.accentHex })
            put("content", escapeFocusHtml(hintTag))
            put("colorContent", colors.textOnLight)
            put("colorContentDark", colors.tagOnDark)
            put("colorContentBg", colors.tagBackground)
        }
        val ctaAccentLight = action.accentHex.ifBlank { payload.accentHex }
        val ctaAccentDark = resolveDarkAccentHex(ctaAccentLight)
        put("actionInfo", JSONObject().apply {
            put("action", action.key)
            put("actionTitle", escapeFocusHtml(action.title))
            if (action.useLauncherIcon) {
                put("actionIcon", payload.appIconLightKey)
                put("actionIconDark", payload.appIconDarkKey)
            } else if (action.iconKind == ActionIconKind.OPEN) {
                put("actionIcon", actionIconKey(action.key, dark = false))
                put("actionIconDark", actionIconKey(action.key, dark = true))
            }
            put("actionTitleColor", TITLE_DARK_HEX)
            put("actionTitleColorDark", TITLE_DARK_HEX)
            put("actionBgColor", ctaAccentLight)
            put("actionBgColorDark", ctaAccentDark)
            put("clickWithCollapse", true)
        })
    }

    /** Xiaomi `progressInfo`: `isCCW = true` sets 270° (12 o'clock top) as the arc start position. */
    private fun buildRingProgressJson(progress: Int, reachHex: String): JSONObject = JSONObject().apply {
        put("progress", progress)
        put("colorReach", reachHex)
        put("colorUnReach", PROGRESS_TRACK_HEX)
        put("isCCW", true)
    }

    private fun buildCompactActionsJson(
        actions: List<ActionSpec>,
        clampedProgress: Int?,
        accentHex: String,
    ): JSONArray = JSONArray().apply {
        val progressColor = colorsFor(accentHex).progress
        actions.forEach { item ->
            val useProgressRing = item.isProgressButton && clampedProgress != null
            put(JSONObject().apply {
                put("type", if (useProgressRing) 1 else 0)
                put("action", item.key)
                put("actionTitle", escapeFocusHtml(item.title))
                // Custom icon fields make SystemUI rebuild the Action and discard icon_name.
                if (nativeActionName(item.iconKind) == null) {
                    val colorTag = if (useProgressRing) progressColor else null
                    put("actionIcon", actionIconKey(item.key, dark = false, colorHex = colorTag))
                    put("actionIconDark", actionIconKey(item.key, dark = true, colorHex = colorTag))
                }
                if (useProgressRing) {
                    put("progressInfo", JSONObject().apply {
                        put("progress", clampedProgress)
                        put("colorProgress", progressColor)
                        put("colorProgressDark", progressColor)
                        put("colorProgressEnd", PROGRESS_TRACK_HEX)
                        put("colorProgressEndDark", PROGRESS_TRACK_HEX)
                        put("isCCW", true)
                        put("isAutoProgress", false)
                    })
                }
            })
        }
    }

    private fun buildTextButtonsJson(actions: List<ActionSpec>): JSONArray = JSONArray().apply {
        actions.forEach { item ->
            put(JSONObject().apply {
                put("action", item.key)
                put("actionTitle", escapeFocusHtml(item.title))
                if (item.highlighted) {
                    val darkAccent = resolveDarkAccentHex(item.accentHex)
                    put("actionBgColor", item.accentHex)
                    put("actionBgColorDark", darkAccent)
                    put("actionTitleColor", TITLE_DARK_HEX)
                    put("actionTitleColorDark", TITLE_DARK_HEX)
                }
            })
        }
    }

    private fun buildActionsBundle(
        bindings: List<ActionBinding>,
        params: JSONObject,
        pictures: Bundle,
    ): Bundle = Bundle().apply {
        val hintButton = params.optJSONObject("hintInfo")?.optJSONObject("actionInfo")
        val textButtons = params.optJSONArray("textButton")
        val compactButtons = params.optJSONArray("actions")
        bindings.forEachIndexed { index, binding ->
            val spec = binding.spec
            val button = (hintButton ?: textButtons?.optJSONObject(index))?.takeIf { it.optString("action") == spec.key }
            val compactButton = compactButtons?.optJSONObject(index)?.takeIf { it.optString("action") == spec.key }
            val nativeName = if (compactButton != null) nativeActionName(spec.iconKind) else null
            // Custom circular icons use the dark variant; native fallbacks follow system night mode.
            // Text/hint buttons intentionally pass null when actionIcon is absent, because MIUISystemUIPlugin's
            // ModuleViewHolder.updateButtonView falls back to action.getIcon() and would render a stray icon.
            val imageKey = compactButton?.optString("actionIconDark") ?: button?.optString("actionIcon")
            val icon = imageKey?.takeIf { it.isNotEmpty() }
                ?.let { BundleCompat.getParcelable(pictures, it, Icon::class.java) }
                ?: nativeActionIcon(spec.iconKind).takeIf { nativeName != null }
                ?: renderActionGlyphIcon(spec.iconKind, Color.WHITE).takeIf { compactButton != null }
            val title = button?.optString("actionTitle") ?: escapeFocusHtml(spec.title.take(16))
            val action = Notification.Action.Builder(icon, title, binding.pendingIntent)
            if (nativeName != null) {
                action.addExtras(Bundle().apply { putString("icon_name", nativeName) })
            }
            // For a bound PendingIntent the phone template reads these colors from Notification.Action.
            if (button != null && button.has("actionBgColor")) {
                action.addExtras(Bundle().apply {
                    putString("colorBg", button.getString("actionBgColor"))
                    putString("colorBgDark", button.getString("actionBgColorDark"))
                    putString("colorTitle", button.getString("actionTitleColor"))
                    putString("colorTitleDark", button.getString("actionTitleColorDark"))
                })
            }
            putParcelable(spec.key, action.build())
        }
    }

    private fun actionIconKey(actionKey: String, dark: Boolean, colorHex: String? = null): String {
        val suffix = actionKey.removePrefix("miui.focus.").replace('.', '_')
        val tintSuffix = colorHex?.removePrefix("#")?.lowercase()?.let { "_$it" }.orEmpty()
        return if (dark) "miui.focus.pic_${suffix}${tintSuffix}_dark" else "miui.focus.pic_${suffix}${tintSuffix}_light"
    }

    // SystemUI's native `action_pause_timer` hardcodes Xiaomi Clock blue (#4788FF/#3482FF), which
    // clashes with teal bookshelf-update and orange pausing rings. Only neutral `action_close` uses
    // the system resource; PAUSE renders a vector glyph tinted to the active progress ring color.
    internal fun nativeActionName(kind: ActionIconKind): String? = when (kind) {
        ActionIconKind.CANCEL -> "action_close"
        else -> null
    }

    /** Null follows system night mode for fallback icons; the preview selects its card tone. */
    internal fun nativeActionIcon(kind: ActionIconKind, isDark: Boolean? = null): Icon? {
        val resource = when (kind) {
            ActionIconKind.CANCEL -> when (isDark) {
                true -> R.drawable.island_control_cancel_dark
                false -> R.drawable.island_control_cancel_light
                null -> R.drawable.island_control_cancel
            }
            else -> return null
        }
        return Icon.createWithResource(CloudTaskNotifications.MODULE_PACKAGE_NAME, resource)
    }

    private fun createCompactActionIcon(kind: ActionIconKind, tintColor: Int): Icon = when (kind) {
        ActionIconKind.PAUSE -> Icon.createWithResource(
            CloudTaskNotifications.MODULE_PACKAGE_NAME,
            R.drawable.island_control_pause_glyph,
        ).setTint(tintColor)
        else -> renderActionGlyphIcon(kind, tintColor)
    }

    private fun isNumericOrAscii(text: String): Boolean =
        text.isNotEmpty() && text.all { it.code in 0x20..0x7E }

    private fun parseHexOrDefault(hex: String, fallback: Int): Int =
        runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

    private fun renderActionGlyphIcon(kind: ActionIconKind, tintColor: Int): Icon =
        NotificationBadgeIcons.renderActionIcon(
            iconKind = kind,
            tintColor = tintColor,
            sizePx = ICON_SIZE_PX,
        )

    // Constructed dynamically so protocol wire key remains exact without static rewrites.
    private val ROOT_PARAM_KEY: String = buildString {
        append("param")
        append("_v2")
    }
}
