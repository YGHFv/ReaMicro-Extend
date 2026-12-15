package com.reamicro.fix.notification

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.LinearGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import com.reamicro.fix.R
import com.reamicro.fix.ui.ModuleIconStyle
import com.reamicro.fix.ui.iconStagePalette
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Book
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Error1
import top.yukonga.miuix.kmp.icon.symbol.Gift
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.OutdoorSports
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-style, per-section notification icon slots so Standard, Android 16 Live Activity, and
 * Xiaomi Super Island each normalize glyph optical mass, vertical baseline, and stroke weight
 * independently for their container shape and size.
 */
internal enum class NotificationIconSlot {
    STANDARD_LARGE_BADGE,
    LIVE_CARD_BADGE,
    LIVE_PROGRESS_TRACKER,
    LIVE_PROGRESS_END,
    ISLAND_CAPSULE,
    ISLAND_HERO,
    ISLAND_ACTION,
}

internal data class NotificationSymbolOptics(
    val boxRatio: Float,
    val scale: Float,
    val offsetXFraction: Float = 0f,
    val offsetYFraction: Float = 0f,
    val weight: Float,
)

internal enum class NotificationBadgeKind {
    DOWNLOAD,
    TOC,
    IMPORT,
    SUCCESS,
    PAUSED,
    ERROR,
    TASK_RUN,
    REWARD,
    BOOKSHELF,
    HOT_RELOAD;

    val symbol: VariableSymbol
        get() = when (this) {
            DOWNLOAD -> MiuixIcons.Symbol.Download
            TOC -> MiuixIcons.Symbol.ListView
            IMPORT -> MiuixIcons.Symbol.Import
            SUCCESS -> MiuixIcons.Symbol.Ok
            PAUSED -> MiuixIcons.Symbol.Pause
            ERROR -> MiuixIcons.Symbol.Error1
            TASK_RUN -> MiuixIcons.Symbol.OutdoorSports
            REWARD -> MiuixIcons.Symbol.Gift
            BOOKSHELF -> MiuixIcons.Symbol.Book
            HOT_RELOAD -> MiuixIcons.Symbol.Refresh
        }
}

/**
 * High-DPI semantic vector badge, HyperOS 3 Super Island hero & identity icon renderer.
 *
 * The expanded and summary islands use different bitmap sizes for transparent task symbols.
 * The launcher artwork keeps its adaptive icon treatment in the identification slot and result buttons.
 */
internal object NotificationBadgeIcons {
    private const val LARGE_BADGE_PX = 160
    private const val APP_IDENTITY_PX = 128
    private const val ISLAND_LOGO_PX = 112
    private const val TRACKER_ICON_PX = 88
    private const val END_ICON_PX = 64

    // Optical variable weights (`wght` 150..700) tuned per notification style and slot size.
    private const val WEIGHT_HERO_LARGE = 430f
    private const val WEIGHT_BADGE_MEDIUM = 490f
    private const val WEIGHT_CAPSULE_COMPACT = 520f
    private const val WEIGHT_TRACKER_TINY = 560f
    private const val WEIGHT_ACTION_CIRCLE = 500f

    private data class SymbolShapeCalibration(
        val scale: Float,
        val offsetXFraction: Float = 0f,
        val offsetYFraction: Float = 0f,
        val weightDelta: Float = 0f,
        val circularTrim: Float = 1f,
    )

    private fun shapeCalibration(kind: NotificationBadgeKind): SymbolShapeCalibration = when (kind) {
        NotificationBadgeKind.DOWNLOAD -> SymbolShapeCalibration(scale = 0.91f, circularTrim = 0.97f)
        NotificationBadgeKind.TOC -> SymbolShapeCalibration(scale = 1.00f, offsetXFraction = 0.005f, weightDelta = 20f)
        NotificationBadgeKind.IMPORT -> SymbolShapeCalibration(scale = 0.93f, offsetYFraction = -0.016f, circularTrim = 0.96f)
        NotificationBadgeKind.SUCCESS -> SymbolShapeCalibration(scale = 0.99f, offsetYFraction = 0.008f, weightDelta = 45f)
        NotificationBadgeKind.PAUSED -> SymbolShapeCalibration(scale = 0.96f, weightDelta = 20f)
        NotificationBadgeKind.ERROR -> SymbolShapeCalibration(scale = 0.92f, weightDelta = -10f, circularTrim = 0.95f)
        NotificationBadgeKind.TASK_RUN -> SymbolShapeCalibration(scale = 0.89f, offsetXFraction = 0.008f, weightDelta = 20f)
        NotificationBadgeKind.REWARD -> SymbolShapeCalibration(scale = 0.88f, offsetXFraction = 0.004f, offsetYFraction = 0.012f, weightDelta = -20f, circularTrim = 0.93f)
        NotificationBadgeKind.BOOKSHELF -> SymbolShapeCalibration(scale = 0.87f, offsetYFraction = -0.016f, weightDelta = -20f, circularTrim = 0.93f)
        NotificationBadgeKind.HOT_RELOAD -> SymbolShapeCalibration(scale = 0.94f, offsetYFraction = -0.012f, weightDelta = 10f, circularTrim = 0.97f)
    }

    /**
     * Resolves exact optical box ratio, scale, centroid nudge, and variable stroke weight for
     * [kind] inside [slot], shared by both real Android notification bitmaps and Compose previews.
     */
    fun resolveOptics(kind: NotificationBadgeKind, slot: NotificationIconSlot): NotificationSymbolOptics {
        val shape = shapeCalibration(kind)
        return when (slot) {
            NotificationIconSlot.STANDARD_LARGE_BADGE -> NotificationSymbolOptics(
                boxRatio = 0.58f,
                scale = shape.scale,
                offsetXFraction = shape.offsetXFraction,
                offsetYFraction = shape.offsetYFraction,
                weight = (WEIGHT_BADGE_MEDIUM + shape.weightDelta).coerceIn(SymbolWeights.Min, SymbolWeights.Max),
            )
            NotificationIconSlot.LIVE_CARD_BADGE -> NotificationSymbolOptics(
                boxRatio = 0.54f,
                scale = shape.scale,
                offsetXFraction = shape.offsetXFraction,
                offsetYFraction = shape.offsetYFraction,
                weight = (WEIGHT_BADGE_MEDIUM + 15f + shape.weightDelta).coerceIn(SymbolWeights.Min, SymbolWeights.Max),
            )
            NotificationIconSlot.LIVE_PROGRESS_TRACKER -> NotificationSymbolOptics(
                boxRatio = 0.48f,
                scale = shape.scale * shape.circularTrim,
                offsetXFraction = shape.offsetXFraction,
                offsetYFraction = shape.offsetYFraction,
                weight = (WEIGHT_TRACKER_TINY + shape.weightDelta * 0.6f).coerceIn(SymbolWeights.Min, SymbolWeights.Max),
            )
            NotificationIconSlot.LIVE_PROGRESS_END -> NotificationSymbolOptics(
                boxRatio = 0.48f,
                scale = shape.scale * shape.circularTrim,
                offsetXFraction = shape.offsetXFraction,
                offsetYFraction = shape.offsetYFraction,
                weight = (WEIGHT_TRACKER_TINY + shape.weightDelta * 0.6f).coerceIn(SymbolWeights.Min, SymbolWeights.Max),
            )
            NotificationIconSlot.ISLAND_CAPSULE -> NotificationSymbolOptics(
                boxRatio = 0.66f,
                scale = shape.scale * shape.circularTrim,
                offsetXFraction = shape.offsetXFraction,
                offsetYFraction = shape.offsetYFraction,
                weight = (WEIGHT_CAPSULE_COMPACT + shape.weightDelta * 0.8f).coerceIn(SymbolWeights.Min, SymbolWeights.Max),
            )
            NotificationIconSlot.ISLAND_HERO -> NotificationSymbolOptics(
                boxRatio = 0.57f,
                scale = shape.scale,
                offsetXFraction = shape.offsetXFraction,
                offsetYFraction = shape.offsetYFraction,
                weight = (WEIGHT_HERO_LARGE + shape.weightDelta).coerceIn(SymbolWeights.Min, SymbolWeights.Max),
            )
            NotificationIconSlot.ISLAND_ACTION -> NotificationSymbolOptics(
                boxRatio = 0.56f,
                scale = shape.scale * shape.circularTrim,
                offsetXFraction = shape.offsetXFraction,
                offsetYFraction = shape.offsetYFraction,
                weight = (WEIGHT_ACTION_CIRCLE + shape.weightDelta * 0.7f).coerceIn(SymbolWeights.Min, SymbolWeights.Max),
            )
        }
    }

    fun resolveActionSymbol(kind: HyperFocusProtocolV3.ActionIconKind): VariableSymbol = when (kind) {
        HyperFocusProtocolV3.ActionIconKind.PAUSE -> MiuixIcons.Symbol.Pause
        HyperFocusProtocolV3.ActionIconKind.CANCEL -> MiuixIcons.Symbol.Close1
        HyperFocusProtocolV3.ActionIconKind.OPEN,
        HyperFocusProtocolV3.ActionIconKind.DEFAULT,
        -> MiuixIcons.Symbol.Next
    }

    fun resolveActionOptics(kind: HyperFocusProtocolV3.ActionIconKind): NotificationSymbolOptics = when (kind) {
        HyperFocusProtocolV3.ActionIconKind.PAUSE -> NotificationSymbolOptics(
            boxRatio = 0.56f,
            scale = 0.92f,
            weight = WEIGHT_ACTION_CIRCLE,
        )
        HyperFocusProtocolV3.ActionIconKind.CANCEL -> NotificationSymbolOptics(
            boxRatio = 0.56f,
            scale = 1.08f,
            weight = WEIGHT_ACTION_CIRCLE,
        )
        HyperFocusProtocolV3.ActionIconKind.OPEN,
        HyperFocusProtocolV3.ActionIconKind.DEFAULT,
        -> NotificationSymbolOptics(
            boxRatio = 0.56f,
            scale = 1.34f,
            offsetXFraction = 0.025f,
            weight = 520f,
        )
    }

    private data class CachedSymbolPath(
        val path: Path,
        val viewportWidth: Float,
        val viewportHeight: Float,
    )

    private val symbolPathCache = ConcurrentHashMap<String, CachedSymbolPath>()

    private val bitmapCache = object : LruCache<String, Bitmap>(48) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }

    fun renderLargeBadgeIcon(
        kind: NotificationBadgeKind,
        accentColor: Int,
        isDark: Boolean,
        sizePx: Int = LARGE_BADGE_PX,
        slot: NotificationIconSlot = NotificationIconSlot.STANDARD_LARGE_BADGE,
        context: Context? = null,
        glyphMotion: IslandGlyphMotion? = null,
    ): Icon {
        val glyphKey = if (context != null && glyphMotion != null) glyphMotion.ordinal else -1
        val key = "badge:${slot.ordinal}:${kind.ordinal}:$glyphKey:$accentColor:$isDark:$sizePx"
        val cached = synchronized(bitmapCache) { bitmapCache.get(key) }
        if (cached != null && !cached.isRecycled) return Icon.createWithBitmap(cached)

        val bitmap = renderLargeBadgeBitmap(
            kind = kind,
            accentColor = accentColor,
            isDark = isDark,
            sizePx = sizePx,
            slot = slot,
            context = context,
            glyphMotion = glyphMotion,
        )
        synchronized(bitmapCache) { bitmapCache.put(key, bitmap) }
        return Icon.createWithBitmap(bitmap)
    }

    /**
     * 128x128px full adaptive launcher icon (background + bled foreground + subtle personalized stage
     * ambient light halo + delicate tinted rim) for the Super Island app mark or result button.
     */
    fun renderAppIdentityIcon(context: Context, iconStyle: ModuleIconStyle, isDark: Boolean): Icon {
        val cacheKey = "app_identity_lit:${iconStyle.key}:$isDark"
        val cached = synchronized(bitmapCache) { bitmapCache.get(cacheKey) }
        if (cached != null && !cached.isRecycled) return Icon.createWithBitmap(cached)

        val size = APP_IDENTITY_PX
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val cx = size / 2f
        val cy = size / 2f

        // Delicate ambient stage halo echoing Personalization icon showcase (fades to 0 at bitmap edge)
        val palette = iconStagePalette(iconStyle, isDark = true)
        val haloPrimary = withAlpha(palette.primary.toArgb(), if (isDark) 0x48 else 0x30)
        val haloSecondary = withAlpha(palette.secondary.toArgb(), if (isDark) 0x20 else 0x16)
        val haloHighlight = withAlpha(palette.highlight.toArgb(), if (isDark) 0x0A else 0x06)
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                cx,
                cy,
                size * 0.50f,
                intArrayOf(haloPrimary, haloSecondary, haloHighlight, Color.TRANSPARENT),
                floatArrayOf(0f, 0.56f, 0.82f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, size * 0.50f, haloPaint)

        // Fill more of SystemUI's fixed app-icon slot without reducing the text width.
        val pad = size * 0.05f
        val rect = RectF(pad, pad, size - pad, size - pad)
        val radius = rect.width() * 0.27f
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }

        val bgColor = runCatching { context.getColor(iconStyle.background) }.getOrDefault(Color.rgb(34, 41, 56))
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = bgColor
        }

        val saveCount = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(rect, bgPaint)
        val fg = runCatching { context.getDrawable(iconStyle.foreground)?.mutate() }.getOrNull()
        if (fg != null) {
            // Standard Android adaptive icon 108dp -> 72dp viewport ratio (1.5x bleed = 0.25x overflow per side)
            val overflow = (rect.width() * 0.25f).toInt()
            fg.setBounds(
                rect.left.toInt() - overflow,
                rect.top.toInt() - overflow,
                rect.right.toInt() + overflow,
                rect.bottom.toInt() + overflow,
            )
            fg.draw(canvas)
        } else {
            val fallback = context.getDrawable(R.drawable.ic_notification_reamicrofix)?.mutate()
            if (fallback != null) {
                val inset = (size * 0.22f).toInt()
                fallback.colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
                fallback.setBounds(inset, inset, size - inset, size - inset)
                fallback.draw(canvas)
            }
        }
        canvas.restoreToCount(saveCount)

        // Subtle tinted rim highlight ensures dark icon styles (NIGHT/DARK) stay cleanly separated on #1A1A1A cards.
        val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (size * 0.015f).coerceAtLeast(1.5f)
            color = withAlpha(palette.highlight.toArgb(), if (isDark) 0x48 else 0x2A)
        }
        canvas.drawRoundRect(rect, radius, radius, edgePaint)

        synchronized(bitmapCache) { bitmapCache.put(cacheKey, bitmap) }
        return Icon.createWithBitmap(bitmap)
    }

    internal fun resolveAppForegroundContrastTint(iconStyle: ModuleIconStyle, isDark: Boolean): Int? = when (iconStyle) {
        ModuleIconStyle.MONO -> if (isDark) 0xFFF5F7FA.toInt() else null
        ModuleIconStyle.NIGHT, ModuleIconStyle.DARK -> if (!isDark) 0xFF1B2230.toInt() else null
        else -> null
    }

    /** Renders an optically calibrated Super Island circular action glyph (`Pause` / `Cancel` / `Open`). */
    fun renderActionIcon(
        iconKind: HyperFocusProtocolV3.ActionIconKind,
        tintColor: Int,
        sizePx: Int = 96,
    ): Icon {
        val key = "action:${iconKind.ordinal}:$tintColor:$sizePx"
        val cached = synchronized(bitmapCache) { bitmapCache.get(key) }
        if (cached != null && !cached.isRecycled) return Icon.createWithBitmap(cached)

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (iconKind) {
            HyperFocusProtocolV3.ActionIconKind.PAUSE, HyperFocusProtocolV3.ActionIconKind.CANCEL ->
                drawTimerActionGlyph(canvas, iconKind, tintColor, sizePx)
            else -> drawMiuixSymbol(
                canvas = canvas,
                symbol = resolveActionSymbol(iconKind),
                cx = sizePx / 2f,
                cy = sizePx / 2f,
                containerSize = sizePx.toFloat(),
                optics = resolveActionOptics(iconKind),
                color = tintColor,
            )
        }
        synchronized(bitmapCache) { bitmapCache.put(key, bitmap) }
        return Icon.createWithBitmap(bitmap)
    }

    /** Renders a Miuix symbol glyph calibrated for the 19dp Super Island pill action button. */
    fun renderHintActionIcon(
        iconKind: HyperFocusProtocolV3.ActionIconKind,
        tintColor: Int,
        sizePx: Int = 96,
    ): Icon {
        val key = "hint-action:${iconKind.ordinal}:$tintColor:$sizePx"
        val cached = synchronized(bitmapCache) { bitmapCache.get(key) }
        if (cached != null && !cached.isRecycled) return Icon.createWithBitmap(cached)

        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawMiuixSymbol(
            canvas = canvas,
            symbol = resolveActionSymbol(iconKind),
            cx = sizePx / 2f,
            cy = sizePx / 2f,
            containerSize = sizePx.toFloat(),
            optics = NotificationSymbolOptics(
                boxRatio = 0.64f,
                scale = 2.02f,
                offsetXFraction = 0.04f,
                weight = 520f,
            ),
            color = tintColor,
        )
        synchronized(bitmapCache) { bitmapCache.put(key, bitmap) }
        return Icon.createWithBitmap(bitmap)
    }

    private fun drawTimerActionGlyph(
        canvas: Canvas,
        kind: HyperFocusProtocolV3.ActionIconKind,
        tintColor: Int,
        sizePx: Int,
    ) {
        val scale = sizePx / 52f
        val center = 26f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = tintColor
            strokeCap = Paint.Cap.ROUND
            strokeWidth = 3f
        }
        canvas.save()
        canvas.scale(scale, scale)
        if (kind == HyperFocusProtocolV3.ActionIconKind.PAUSE) {
            canvas.drawLine(22f, 18f, 22f, 34f, paint)
            canvas.drawLine(30f, 18f, 30f, 34f, paint)
        } else {
            paint.color = if (Color.luminance(tintColor) > 0.5f) 0x29FFFFFF else 0x1A000000
            canvas.drawCircle(center, center, 24f, paint)
            paint.color = tintColor
            canvas.drawLine(19f, 19f, 33f, 33f, paint)
            canvas.drawLine(33f, 19f, 19f, 33f, paint)
        }
        canvas.restore()
    }

    fun renderProgressTrackerIcon(
        kind: NotificationBadgeKind,
        accentColor: Int,
        isDark: Boolean,
        context: Context? = null,
        glyphMotion: IslandGlyphMotion? = null,
    ): Icon {
        val glyphKey = if (context != null && glyphMotion != null) glyphMotion.ordinal else -1
        val key = "tracker-v3:${kind.ordinal}:$glyphKey:$accentColor:$isDark"
        val cached = synchronized(bitmapCache) { bitmapCache.get(key) }
        if (cached != null && !cached.isRecycled) return Icon.createWithBitmap(cached)

        val size = TRACKER_ICON_PX
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val center = size / 2f

        // Crisp flat cutout ring + solid accent disc so the 20-24dp tracker stays sharp on real Android 16 bars.
        val cutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = if (isDark) Color.rgb(30, 32, 37) else Color.WHITE
        }
        val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = accentColor
        }
        canvas.drawCircle(center, center, size * 0.47f, cutoutPaint)
        canvas.drawCircle(center, center, size * 0.39f, discPaint)

        val drewVector = context != null && glyphMotion != null && drawVectorGlyph(
            context = context,
            canvas = canvas,
            vectorRes = glyphMotion.vectorRes,
            containerSize = size,
            boxRatio = 0.48f,
            color = contentOn(accentColor),
        )
        if (!drewVector) {
            drawMiuixSymbol(
                canvas = canvas,
                symbol = kind.symbol,
                cx = center,
                cy = center,
                containerSize = size.toFloat(),
                optics = resolveOptics(kind, NotificationIconSlot.LIVE_PROGRESS_TRACKER),
                color = contentOn(accentColor),
            )
        }

        synchronized(bitmapCache) { bitmapCache.put(key, bitmap) }
        return Icon.createWithBitmap(bitmap)
    }

    fun renderProgressEndIcon(
        accentColor: Int,
        isDark: Boolean,
        reached: Boolean,
    ): Icon {
        val key = "end-v3:$accentColor:$isDark:$reached"
        val cached = synchronized(bitmapCache) { bitmapCache.get(key) }
        if (cached != null && !cached.isRecycled) return Icon.createWithBitmap(cached)

        val size = END_ICON_PX
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val center = size / 2f

        if (reached) {
            val cutoutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = if (isDark) Color.rgb(30, 32, 37) else Color.WHITE
            }
            val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = accentColor
            }
            canvas.drawCircle(center, center, size * 0.45f, cutoutPaint)
            canvas.drawCircle(center, center, size * 0.38f, discPaint)

            drawMiuixSymbol(
                canvas = canvas,
                symbol = NotificationBadgeKind.SUCCESS.symbol,
                cx = center,
                cy = center,
                containerSize = size.toFloat(),
                optics = resolveOptics(NotificationBadgeKind.SUCCESS, NotificationIconSlot.LIVE_PROGRESS_END),
                color = contentOn(accentColor),
            )
        } else {
            val neutralRing = if (isDark) Color.rgb(104, 110, 122) else Color.rgb(154, 161, 174)
            val surface = if (isDark) Color.rgb(30, 32, 37) else Color.WHITE
            val nodeRadius = size * 0.34f
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = surface
            }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (size * 0.06f).coerceAtLeast(2.5f)
                color = neutralRing
            }
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = neutralRing
            }
            canvas.drawCircle(center, center, nodeRadius, fillPaint)
            canvas.drawCircle(center, center, nodeRadius - strokePaint.strokeWidth * 0.5f, strokePaint)
            canvas.drawCircle(center, center, size * 0.09f, dotPaint)
        }

        synchronized(bitmapCache) { bitmapCache.put(key, bitmap) }
        return Icon.createWithBitmap(bitmap)
    }

    fun renderIslandBrandGlyph(context: Context, tintColor: Int): Icon {
        val key = "brand_glyph:$tintColor"
        val cached = synchronized(bitmapCache) { bitmapCache.get(key) }
        if (cached != null && !cached.isRecycled) return Icon.createWithBitmap(cached)

        val drawable = context.getDrawable(R.drawable.ic_notification_reamicrofix)?.mutate()
            ?: return Icon.createWithResource(context, R.drawable.ic_notification_reamicrofix).setTint(tintColor)

        val size = ISLAND_LOGO_PX
        val inset = (size * 0.11f).toInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.colorFilter = PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_IN)
        drawable.setBounds(inset, inset, size - inset, size - inset)
        drawable.draw(canvas)

        synchronized(bitmapCache) { bitmapCache.put(key, bitmap) }
        return Icon.createWithBitmap(bitmap)
    }

    private fun renderLargeBadgeBitmap(
        kind: NotificationBadgeKind,
        accentColor: Int,
        isDark: Boolean,
        sizePx: Int,
        slot: NotificationIconSlot,
        context: Context? = null,
        glyphMotion: IslandGlyphMotion? = null,
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val liveSurface = if (slot == NotificationIconSlot.LIVE_CARD_BADGE) liveBadgeSurface(isDark) else null
        val pad = sizePx * 0.03f
        val rect = RectF(pad, pad, sizePx - pad, sizePx - pad)
        val radius = rect.width() * 0.25f

        val glyphSurface = if (liveSurface != null) {
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = liveSurface.toArgb()
            }
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
            liveSurface
        } else {
            val baseSurface = if (isDark) Color.rgb(30, 36, 48) else Color.rgb(243, 246, 252)
            val topTint = blendArgb(baseSurface, accentColor, if (isDark) 0.16f else 0.10f)
            val bottomTint = blendArgb(baseSurface, accentColor, if (isDark) 0.05f else 0.04f)
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    rect.left,
                    rect.top,
                    rect.left,
                    rect.bottom,
                    topTint,
                    bottomTint,
                    Shader.TileMode.CLAMP,
                )
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (sizePx * 0.012f).coerceAtLeast(1.5f)
                color = withAlpha(accentColor, if (isDark) 0x40 else 0x2E)
            }
            val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (sizePx * 0.010f).coerceAtLeast(1f)
                color = if (isDark) 0x1FFFFFFF else 0x99FFFFFF.toInt()
            }
            canvas.drawRoundRect(rect, radius, radius, fillPaint)
            canvas.drawRoundRect(rect, radius, radius, borderPaint)
            canvas.drawRoundRect(
                RectF(rect.left + 1f, rect.top + 1f, rect.right - 1f, rect.bottom - 1f),
                radius,
                radius,
                highlightPaint,
            )
            ComposeColor(blendArgb(topTint, bottomTint, 0.5f))
        }

        val glyphColor = badgeGlyphOn(ComposeColor(accentColor), glyphSurface).toArgb()
        val drewVector = context != null && glyphMotion != null && drawVectorGlyph(
            context = context,
            canvas = canvas,
            vectorRes = glyphMotion.vectorRes,
            containerSize = sizePx,
            boxRatio = if (liveSurface != null) 0.56f else 0.66f,
            color = glyphColor,
        )
        if (!drewVector) {
            drawMiuixSymbol(
                canvas = canvas,
                symbol = kind.symbol,
                cx = sizePx / 2f,
                cy = sizePx / 2f,
                containerSize = sizePx.toFloat(),
                optics = resolveOptics(kind, slot),
                color = glyphColor,
            )
        }
        return bitmap
    }

    private fun drawVectorGlyph(
        context: Context,
        canvas: Canvas,
        @DrawableRes vectorRes: Int,
        containerSize: Int,
        boxRatio: Float,
        color: Int,
    ): Boolean {
        val drawable = context.getDrawable(vectorRes)?.mutate() ?: return false
        val inset = ((containerSize * (1f - boxRatio)) / 2f).toInt().coerceAtLeast(0)
        drawable.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
        drawable.setBounds(inset, inset, containerSize - inset, containerSize - inset)
        drawable.draw(canvas)
        return true
    }

    private fun drawMiuixSymbol(
        canvas: Canvas,
        symbol: VariableSymbol,
        cx: Float,
        cy: Float,
        containerSize: Float,
        optics: NotificationSymbolOptics,
        color: Int,
    ) {
        val baseBox = containerSize * optics.boxRatio
        val effectiveBox = baseBox * optics.scale
        val cached = resolveSymbolPath(symbol, optics.weight)
        val width = cached.viewportWidth
        val height = cached.viewportHeight
        val scale = effectiveBox / maxOf(width, height, 1f)
        val tx = cx + baseBox * optics.offsetXFraction - width / 2f * scale
        val ty = cy + baseBox * optics.offsetYFraction - height / 2f * scale
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        canvas.save()
        canvas.translate(tx, ty)
        canvas.scale(scale, scale)
        canvas.drawPath(cached.path, paint)
        canvas.restore()
    }

    private fun resolveSymbolPath(symbol: VariableSymbol, weight: Float): CachedSymbolPath {
        val clamped = weight.coerceIn(symbol.minWeight, symbol.maxWeight)
        val cacheKey = "${symbol.name}:${clamped.toInt()}"
        symbolPathCache[cacheKey]?.let { return it }

        val vector = symbol.toImageVector(weight = clamped)
        val path = Path().apply { fillType = Path.FillType.WINDING }
        appendVectorGroupPaths(vector.root, path)
        return CachedSymbolPath(
            path = path,
            viewportWidth = vector.viewportWidth.coerceAtLeast(1f),
            viewportHeight = vector.viewportHeight.coerceAtLeast(1f),
        ).also { symbolPathCache[cacheKey] = it }
    }

    private fun appendVectorGroupPaths(group: VectorGroup, outPath: Path) {
        for (i in 0 until group.size) {
            when (val node = group[i]) {
                is VectorPath -> appendPathNodes(node.pathData, outPath)
                is VectorGroup -> appendVectorGroupPaths(node, outPath)
            }
        }
    }

    private fun appendPathNodes(nodes: List<PathNode>, outPath: Path) {
        for (node in nodes) {
            when (node) {
                is PathNode.MoveTo -> outPath.moveTo(node.x, node.y)
                is PathNode.LineTo -> outPath.lineTo(node.x, node.y)
                is PathNode.QuadTo -> outPath.quadTo(node.x1, node.y1, node.x2, node.y2)
                is PathNode.CurveTo -> outPath.cubicTo(node.x1, node.y1, node.x2, node.y2, node.x3, node.y3)
                PathNode.Close -> outPath.close()
                else -> Unit
            }
        }
    }

    private fun blendArgb(base: Int, overlay: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val inv = 1f - t
        val r = (Color.red(base) * inv + Color.red(overlay) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(base) * inv + Color.green(overlay) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(base) * inv + Color.blue(overlay) * t).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    private fun withAlpha(rgb: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(rgb), Color.green(rgb), Color.blue(rgb))

    internal fun liveBadgeSurface(isDark: Boolean): ComposeColor =
        if (isDark) ComposeColor(0xFF2A2E36) else ComposeColor(0xFFEEF1F6)

    internal fun cardSurface(isDark: Boolean): ComposeColor =
        if (isDark) ComposeColor(0xFF1E2025) else ComposeColor.White

    internal fun adaptiveAccent(accent: Int, isDark: Boolean): Int =
        liveAccentOn(ComposeColor(accent), cardSurface(isDark), minimumContrast = if (isDark) 4.5f else 1f, maximumContrast = 6f).toArgb()

    internal fun badgeGlyphOn(accent: ComposeColor, surface: ComposeColor): ComposeColor =
        liveAccentOn(accent, surface, minimumContrast = 3f, maximumContrast = 4.5f)

    /** Blend just enough surface into harsh colors, or ink into faint ones. */
    internal fun liveAccentOn(
        accent: ComposeColor,
        surface: ComposeColor,
        minimumContrast: Float,
        maximumContrast: Float = Float.POSITIVE_INFINITY,
    ): ComposeColor {
        val background = surface.luminance() + 0.05f
        fun contrast(color: ComposeColor): Float {
            val foreground = color.luminance() + 0.05f
            return maxOf(foreground, background) / minOf(foreground, background)
        }
        val initial = contrast(accent)
        if (initial in minimumContrast..maximumContrast) return accent

        val soften = initial > maximumContrast
        val ink = when {
            soften -> surface
            background / 0.05f > 1.05f / background -> ComposeColor.Black
            else -> ComposeColor.White
        }
        var low = 0
        var high = 255
        var result = ink
        while (high - low > 1) {
            val alpha = (low + high) / 2
            val candidate = ink.copy(alpha = alpha / 255f).compositeOver(accent)
            val ratio = contrast(candidate)
            val reached = if (soften) ratio <= maximumContrast else ratio >= minimumContrast
            if (reached) {
                high = alpha
                result = candidate
            } else {
                low = alpha
            }
        }
        return result
    }

    /** Tint small glyphs and status text with their fill to soften bright accent backgrounds. */
    internal fun contentOn(container: Int): Int {
        val fill = ComposeColor(container)
        return liveAccentOn(fill, fill, minimumContrast = 5.5f).toArgb()
    }
}
