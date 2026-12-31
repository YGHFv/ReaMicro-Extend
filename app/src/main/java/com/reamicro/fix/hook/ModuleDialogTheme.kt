package com.reamicro.fix.hook

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.ProgressBar
import com.reamicro.fix.cloud.api.ApiThemeStore

internal object ModuleDialogTheme {
    fun settingsPalette(context: Context): Palette =
        EmbeddedHostUi.snapshot(context, preferApplication = true)?.let(::fromHost) ?: fallback(context)

    fun palette(context: Context): Palette = EmbeddedHostUi.snapshot(context)?.let(::fromHost) ?: fallback(context)

    fun fallback(context: Context): Palette {
        val host = EmbeddedHostUi.hostContext(context)
        val themedContext = host ?: context
        val darkHint = inferDarkMode(themedContext, host != null)
        val theme = runCatching { ApiThemeStore.palette(context, darkHint) }.getOrNull()
        if (theme != null &&
            theme.pageBackground.isUsableBackground(darkHint) &&
            theme.rowBackground.isUsableBackground(darkHint) &&
            theme.title.isUsableForeground(darkHint) &&
            theme.body.isUsableForeground(darkHint)
        ) {
            return Palette(
                pageBackground = theme.pageBackground,
                rowBackground = theme.rowBackground,
                border = theme.border,
                title = theme.title,
                body = theme.body,
                primary = theme.primary,
                primarySoft = theme.primarySoft,
                primaryText = theme.primaryText,
                neutralText = theme.neutralText,
                destructiveText = theme.destructiveText,
                dynamic = true,
                dark = darkHint,
            )
        }
        return fallbackPalette(themedContext, darkHint)
    }

    internal fun fromHost(native: HostThemeColors.Snapshot): Palette = Palette(
        pageBackground = native.pageArgb, rowBackground = native.brightArgb,
        border = native.borderVariantArgb, title = native.roles.getValue("OnBackground"), body = native.captionArgb,
        primary = native.roles.getValue("Primary"), primarySoft = native.roles.getValue("PrimaryContainer"),
        primaryText = native.roles.getValue("Primary"), neutralText = native.roles.getValue("OnBackground"),
        destructiveText = native.roles.getValue("Error"), dynamic = true,
        onPrimary = native.roles.getValue("OnPrimary"), dark = native.dark,
    )

    fun tintProgress(progressBar: ProgressBar, color: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            progressBar.indeterminateTintList = ColorStateList.valueOf(color)
            progressBar.progressTintList = ColorStateList.valueOf(color)
        }
    }

    private fun fallbackPalette(context: Context, dark: Boolean): Palette {
        val fallback = defaultPalette(dark)
        val page = themeColor(context, backgroundAttrs) { it.isUsableBackground(dark) }
            ?: fallback.pageBackground
        val title = themeColor(context, intArrayOf(android.R.attr.textColorPrimary)) { it.isUsableForeground(dark) }
            ?: fallback.title
        val body = themeColor(context, intArrayOf(android.R.attr.textColorSecondary)) { it.isUsableForeground(dark) }
            ?: fallback.body
        return fallback.copy(
            pageBackground = page,
            title = title,
            body = body,
            neutralText = title,
        )
    }

    private fun defaultPalette(dark: Boolean): Palette {
        val page = if (dark) Color.rgb(17, 19, 24) else Color.rgb(244, 245, 247)
        val row = if (dark) Color.rgb(25, 28, 32) else Color.WHITE
        val title = if (dark) Color.rgb(226, 226, 233) else Color.rgb(30, 27, 19)
        return Palette(
            pageBackground = page,
            rowBackground = row,
            border = if (dark) Color.rgb(40, 42, 47) else Color.rgb(234, 235, 237),
            title = title,
            body = colorWithAlpha(title, if (dark) 166 else 150),
            primary = if (dark) title else Color.rgb(255, 90, 31),
            primarySoft = if (dark) row else Color.rgb(255, 241, 234),
            primaryText = if (dark) title else Color.rgb(194, 74, 20),
            neutralText = title,
            destructiveText = if (dark) Color.rgb(255, 172, 172) else Color.rgb(214, 69, 69),
            dynamic = false,
            dark = dark,
        )
    }

    private val backgroundAttrs = intArrayOf(android.R.attr.windowBackground, android.R.attr.colorBackground)

    private inline fun themeColor(context: Context, attrs: IntArray, accept: (Int) -> Boolean): Int? {
        val value = TypedValue()
        for (attr in attrs) {
            if (!context.theme.resolveAttribute(attr, value, true)) continue
            val color = when {
                value.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT -> value.data
                value.resourceId != 0 -> runCatching { context.getColor(value.resourceId) }.getOrNull()
                else -> null
            }
            if (color != null && accept(color)) return color
        }
        return null
    }

    private fun inferDarkMode(context: Context, isHost: Boolean): Boolean {
        if (isHost) {
            (context as? Activity)?.findViewById<View>(android.R.id.content)
                ?.findColorInViewTree()?.let { return it.isDarkColor() }
            themeColor(context, backgroundAttrs) { Color.alpha(it) > 32 }?.let { return it.isDarkColor() }
        }
        return HostEmbeddedStyle.isDark(context)
    }

    private fun View.findColorInViewTree(): Int? {
        var current: View? = this
        while (current != null) {
            val color = (current.background as? ColorDrawable)
                ?.color
                ?.takeIf { Color.alpha(it) > 32 }
            if (color != null) return color
            current = current.parent as? View
        }
        return null
    }

    data class Palette(
        val pageBackground: Int,
        val rowBackground: Int,
        val border: Int,
        val title: Int,
        val body: Int,
        val primary: Int,
        val primarySoft: Int,
        val primaryText: Int,
        val neutralText: Int,
        val destructiveText: Int,
        val dynamic: Boolean = true,
        val onPrimary: Int = Color.WHITE,
        val dark: Boolean? = null,
    )
}

private fun Int.isUsableBackground(dark: Boolean): Boolean =
    Color.alpha(this) > 32 && isDarkColor() == dark

private fun Int.isUsableForeground(dark: Boolean): Boolean =
    Color.alpha(this) > 32 && isDarkColor() != dark

private fun Int.isDarkColor(): Boolean {
    val red = Color.red(this) / 255.0
    val green = Color.green(this) / 255.0
    val blue = Color.blue(this) / 255.0
    val luminance = 0.2126 * red + 0.7152 * green + 0.0722 * blue
    return luminance < 0.45
}

internal fun colorWithAlpha(color: Int, alpha: Int): Int =
    Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
