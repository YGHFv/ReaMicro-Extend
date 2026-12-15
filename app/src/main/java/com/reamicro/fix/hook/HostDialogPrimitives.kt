package com.reamicro.fix.hook

import android.app.Activity
import android.app.Dialog
import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.view.Window
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.reamicro.fix.R
import com.reamicro.fix.core.InjectedModuleContext
import com.reamicro.fix.reload.HostGeneration
import com.reamicro.fix.reload.ModuleResources
import com.reamicro.fix.ui.ModuleTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Switch
import java.lang.ref.WeakReference

/**
 * 复用宿主动态主题、缩放比例与自定义 UI 字体的全屏 Compose 弹窗/子页面壳。
 * 同时用于居中模态弹窗（DexKit 扫描）、独立全屏子页面（高亮样式/规则）与底部工作表（三级选择弹窗）。
 */
internal open class HostComposeDialog(
    protected val activity: Activity,
    private val adjustResize: Boolean = true,
    allowCancel: Boolean = true,
    private val onCancelled: (() -> Unit)? = null,
    private val useApplicationTheme: Boolean = false,
    private val content: @Composable (HostComposeDialog, HostDialogLook) -> Unit,
) : Dialog(InjectedModuleContext.create(activity), R.style.EpubFullScreenDialog) {
    private val owner = ModuleComposeOwner(activity) { dismiss() }
    private var dark by mutableStateOf(if (useApplicationTheme) false else HostEmbeddedStyle.isDark(activity))
    private var configEpoch by mutableIntStateOf(0)
    private var compose: ComposeView? = null
    @Volatile private var closed = false
    @Volatile var cancelableFlag: Boolean = allowCancel
    private var configurationRegistered = false
    private val configuration = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            if (!useApplicationTheme) dark = HostEmbeddedStyle.isDark(activity)
            configEpoch++
        }

        @Deprecated("Deprecated in Android ComponentCallbacks")
        override fun onLowMemory() = Unit
    }

    override fun setCancelable(flag: Boolean) {
        cancelableFlag = flag
        super.setCancelable(flag)
    }

    override fun setCanceledOnTouchOutside(cancel: Boolean) {
        cancelableFlag = cancel
        super.setCanceledOnTouchOutside(cancel)
    }

    override fun cancel() {
        if (!cancelableFlag) return
        onCancelled?.invoke()
        super.cancel()
    }

    override fun show() {
        if (isShowing || closed || activity.isFinishing || activity.isDestroyed) return
        try {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            super.setCancelable(cancelableFlag)
            super.setCanceledOnTouchOutside(cancelableFlag)
            setOnDismissListener { release() }
            owner.start()
            val view = ComposeView(context)
            compose = view
            view.apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                owner.attach(this)
                setContent { DialogBody() }
            }
            setContentView(view)
            window?.decorView?.apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
            }
            activity.registerComponentCallbacks(configuration)
            configurationRegistered = true
            window?.let { win ->
                WindowCompat.setDecorFitsSystemWindows(win, false)
                if (adjustResize) {
                    @Suppress("DEPRECATION")
                    win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                }
            }
            super.show()
            window?.let { com.reamicro.fix.ui.DialogWindowStyle.apply(it, activity.window) }
            val weak = WeakReference(this)
            ModuleResources.cleanup {
                HostGeneration.onMain {
                    runCatching { weak.get()?.dismiss() }.let { }
                }
            }
        } catch (error: Throwable) {
            if (isShowing) runCatching { dismiss() }.onFailure(error::addSuppressed)
            runCatching { release() }.onFailure(error::addSuppressed)
            throw error
        }
    }

    private fun release() {
        if (closed) return
        closed = true
        val view = compose
        compose = null
        try {
            view?.disposeComposition()
        } finally {
            try {
                owner.close()
            } finally {
                if (configurationRegistered) {
                    configurationRegistered = false
                    activity.unregisterComponentCallbacks(configuration)
                }
            }
        }
    }

    @Composable
    private fun DialogBody() {
        val epoch = configEpoch
        val palette = if (useApplicationTheme) {
            HostEmbeddedStyle.Palette(checkNotNull(HostThemeColors.applicationSnapshot()) {
                "Host application palette has not been captured"
            })
        } else {
            HostEmbeddedStyle.palette(activity, dark)
        }
        val scale = EmbeddedHostUi.scale(activity).takeIf { it.isFinite() && it > 0f } ?: 1f
        val typography = remember(scale, epoch, LocalConfiguration.current) {
            BookImageDialogStyle.typography(activity, scale)
        }
        val look = remember(palette, scale, typography) { HostDialogLook(palette, scale, typography) }
        val controlsScheme = remember(palette) { palette.controlsScheme() }
        ModuleTheme(colorScheme = controlsScheme, typography = typography) {
            content(this, look)
        }
    }
}

internal enum class HostDialogButtonStyle { Primary, Secondary, Destructive }

/**
 * 对齐宿主阅读页「更多设置」(`Ly4;->B` + `Lc7f;->a` + `Lu19;`) 的独立全屏子页面壳：
 * - 页面底色使用宿主 `backgroundDim` (`palette.content`)
 * - 顶部 56dp 宿主风格 TopBar（返回图标 + TitleMedium 标题 + 右侧操作区）
 * - 内容区左右 `20.dp` 边距，支持 IME 自适应与安全区留白
 */
@Composable
internal fun HostSubPageScaffold(
    dialog: HostComposeDialog,
    look: HostDialogLook,
    title: String,
    scroll: ScrollState = rememberScrollState(),
    topBarAction: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = look.palette
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(0f) }
    var closing by remember { mutableStateOf(false) }

    LaunchedEffect(palette.content, palette.dark) {
        configureEpubEdgeToEdgeWindow(dialog.window, palette.content.toArgb(), palette.dark)
    }
    LaunchedEffect(Unit) {
        shown.animateTo(1f, tween(210, easing = FastOutSlowInEasing))
    }

    fun navigateBack() {
        if (closing) return
        closing = true
        scope.launch {
            shown.animateTo(0f, tween(160, easing = FastOutSlowInEasing))
            dialog.dismiss()
        }
    }

    val elevated by remember { derivedStateOf { scroll.value > 2 } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                alpha = shown.value
                translationX = (1f - shown.value) * (size.width * 0.06f)
            }
            .background(palette.content)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding(),
    ) {
        // 宿主风格 TopBar（对齐 Lc7f;->a）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = look.dp(56f))
                .padding(start = look.dp(6f), end = look.dp(14f), top = look.dp(4f), bottom = look.dp(4f)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = look.press,
                        role = Role.Button,
                        onClick = { navigateBack() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                HostDialogIcon(
                    HostEmbeddedIcons.Back,
                    palette.text,
                    Modifier.size(look.dp(22f)),
                )
            }
            HostDialogLabel(
                text = title,
                style = look.type.titleMedium,
                color = palette.text,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = look.dp(4f), end = look.dp(8f)),
                maxLines = 1,
            )
            if (topBarAction != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(look.dp(6f)),
                    content = topBarAction,
                )
            }
        }

        if (elevated) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(look.border)
                    .background(palette.borderVariant),
            )
        }

        // 居中约束 + 左右 20dp 宿主设置页标准边距（对齐 Lu19;）
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(horizontal = look.dp(20f))
                    .padding(top = look.dp(8f), bottom = look.dp(24f))
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
                content = content,
            )
        }
    }
}

/**
 * 宿主全屏子页面分组大卡片（对齐 Ljle;->h：16dp 圆角、0.8dp borderVariant 描边、page 卡片底色）。
 */
@Composable
internal fun HostPageCard(
    look: HostDialogLook,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(look.dp(16f))
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .border(look.border, look.palette.borderVariant, shape)
            .background(look.palette.page),
        content = content,
    )
}

/**
 * 宿主设置页分组标题（对齐 Ljle;->g & HostForm.heading：TitleSmall + Medium/Bold + 主文字色）。
 */
@Composable
internal fun HostPageSectionTitle(
    look: HostDialogLook,
    title: String,
    topPadding: Dp = look.dp(22f),
    bottomPadding: Dp = look.dp(10f),
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topPadding, bottom = bottomPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HostDialogLabel(
            text = title,
            style = look.type.titleSmall.copy(fontWeight = FontWeight.Medium),
            color = look.palette.text,
            maxLines = 1,
        )
        if (trailing != null) {
            Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
        }
    }
}

/**
 * 对齐宿主高亮页 (`Ltke;->b`) 的胶囊分段切换器：
 * 36dp 高度，全圆角胶囊槽 + 2dp 内边距，选中块高亮填充，清晰字号与大热区。
 */
@Composable
internal fun <T> HostCapsuleSegmentedControl(
    look: HostDialogLook,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = look.palette.native.role("SurfaceContainerHigh"),
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = look.dp(38f))
            .clip(CircleShape)
            .background(containerColor)
            .padding(look.dp(3f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val bg = if (active) look.palette.page else Color.Transparent
            val fg = if (active) look.palette.text else look.palette.text.copy(alpha = 0.62f)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = look.dp(32f))
                    .clip(CircleShape)
                    .background(bg)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = look.press,
                        role = Role.Tab,
                        onClick = { if (!active) onSelect(value) },
                    )
                    .padding(horizontal = look.dp(10f), vertical = look.dp(6f)),
                contentAlignment = Alignment.Center,
            ) {
                HostDialogLabel(
                    text = label,
                    style = if (active) look.type.labelMedium else look.type.bodyMedium,
                    color = fg,
                    maxLines = 1,
                    align = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * 对齐宿主阅读「更多设置」页 (`Ljle;->b`) 的圆角选项块行：
 * 8dp 圆角，选中态 primary 底 + onPrimary 文字，未选中态 page 底 + 1dp borderVariant 描边。
 */
@Composable
internal fun <T> HostOptionBlockRow(
    look: HostDialogLook,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = look.palette
    val shape = RoundedCornerShape(look.dp(8f))
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(look.dp(10f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { (value, label) ->
            val active = value == selected
            val bg = if (active) palette.primary else palette.page
            val fg = if (active) palette.native.role("OnPrimary") else palette.text
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = look.dp(40f))
                    .clip(shape)
                    .background(bg)
                    .then(
                        if (!active) Modifier.border(look.border, palette.borderVariant, shape)
                        else Modifier,
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = look.press,
                        role = Role.RadioButton,
                        onClick = { if (!active) onSelect(value) },
                    )
                    .padding(horizontal = look.dp(12f), vertical = look.dp(9f)),
                contentAlignment = Alignment.Center,
            ) {
                HostDialogLabel(
                    text = label,
                    style = look.type.labelMedium,
                    color = fg,
                    maxLines = 1,
                    align = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun HostDialogBadge(
    look: HostDialogLook,
    text: String,
    contentColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
) {
    val shape = RoundedCornerShape(look.dp(6f))
    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .then(
                if (borderColor != null) Modifier.border(look.border, borderColor, shape)
                else Modifier,
            )
            .padding(horizontal = look.dp(9f), vertical = look.dp(4f)),
        contentAlignment = Alignment.Center,
    ) {
        HostDialogLabel(text, look.type.labelMedium, contentColor, maxLines = 1)
    }
}

@Composable
internal fun HostDialogColorDot(
    look: HostDialogLook,
    color: Color?,
    sizeDp: Float = 20f,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val fill = color ?: look.palette.surfaceHighest
    val ringColor = if (selected) look.palette.primary else look.palette.borderVariant
    val ringWidth = if (selected) look.dp(2f) else look.border
    Box(
        modifier = modifier
            .size(look.dp(sizeDp))
            .clip(CircleShape)
            .background(fill)
            .border(ringWidth, ringColor, CircleShape),
    )
}

@Composable
internal fun HostDialogChoiceRow(
    look: HostDialogLook,
    title: String,
    subtitle: String? = null,
    selected: Boolean = false,
    titleFontFamily: FontFamily? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val rowBg = if (selected) look.palette.primarySoft.copy(alpha = if (look.palette.dark) 0.28f else 0.45f) else Color.Transparent
    val titleColor = if (selected) look.palette.primary else look.palette.text
    val baseStyle = look.type.bodyLarge.let { style ->
        if (titleFontFamily != null) style.copy(fontFamily = titleFontFamily) else style
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(rowBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = look.press,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(
                start = look.dp(18f),
                top = look.dp(14f),
                end = look.dp(16f),
                bottom = look.dp(14f),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(Modifier.padding(end = look.dp(14f)), contentAlignment = Alignment.Center) { leading() }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(look.dp(3f)),
        ) {
            HostDialogLabel(title, baseStyle, titleColor, maxLines = 2)
            if (!subtitle.isNullOrBlank()) {
                HostDialogLabel(subtitle, look.type.bodyMedium, look.palette.caption, maxLines = 2)
            }
        }
        if (selected) {
            Row(
                modifier = Modifier.padding(start = look.dp(10f)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(look.dp(4f)),
            ) {
                HostDialogLabel("当前", look.type.labelMedium, look.palette.primary, maxLines = 1)
                HostDialogIcon(HostEmbeddedIcons.Check, look.palette.primary, Modifier.size(look.dp(17f)))
            }
        }
    }
}

@Composable
internal fun HostDialogSwitchRow(
    look: HostDialogLook,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = look.press,
                role = Role.Switch,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(
                start = look.dp(18f),
                top = look.dp(14f),
                end = look.dp(16f),
                bottom = look.dp(14f),
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = look.dp(14f)),
            verticalArrangement = Arrangement.spacedBy(look.dp(3f)),
        ) {
            HostDialogLabel(title, look.type.bodyLarge, look.palette.text)
            if (!subtitle.isNullOrBlank()) {
                HostDialogLabel(subtitle, look.type.bodyMedium, look.palette.caption)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
internal fun HostDialogKeyValueRow(
    look: HostDialogLook,
    label: String,
    value: String,
    valueColor: Color = look.palette.text,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = look.dp(16f), vertical = look.dp(12f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(look.dp(12f)),
    ) {
        HostDialogLabel(label, look.type.bodyMedium, look.palette.caption, maxLines = 1)
        HostDialogLabel(
            text = value,
            style = look.type.bodyMedium,
            color = valueColor,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            align = TextAlign.End,
        )
    }
}

@Composable
internal fun HostDialogButton(
    look: HostDialogLook,
    label: String,
    style: HostDialogButtonStyle = HostDialogButtonStyle.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = look.palette
    val shape = RoundedCornerShape(look.dp(10f))
    val container = when (style) {
        HostDialogButtonStyle.Primary -> palette.primary
        HostDialogButtonStyle.Secondary -> palette.page
        HostDialogButtonStyle.Destructive -> palette.native.role("ErrorContainer")
    }
    val contentColor = when (style) {
        HostDialogButtonStyle.Primary -> palette.native.role("OnPrimary")
        HostDialogButtonStyle.Secondary -> palette.text
        HostDialogButtonStyle.Destructive -> palette.native.role("OnErrorContainer")
    }
    val alpha = if (enabled) 1f else 0.38f
    Row(
        modifier = modifier
            .heightIn(min = look.dp(44f))
            .clip(shape)
            .background(container.copy(alpha = container.alpha * alpha))
            .then(
                if (style == HostDialogButtonStyle.Secondary) {
                    Modifier.border(look.border, palette.borderVariant, shape)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = look.press,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = look.dp(14f), vertical = look.dp(10f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            HostDialogIcon(
                icon,
                contentColor.copy(alpha = contentColor.alpha * alpha),
                Modifier.padding(end = look.dp(6f)).size(look.dp(17f)),
            )
        }
        HostDialogLabel(
            text = label,
            style = look.type.labelLarge,
            color = contentColor.copy(alpha = contentColor.alpha * alpha),
            maxLines = 1,
            align = TextAlign.Center,
        )
    }
}

/**
 * 仿宿主书架删除书籍时的原地二次确认动效卡片：
 * - 初次点击：轻震反馈，底色平滑过渡为警示红，文案弹性切换为「确认删除」，并伴随 3 秒平滑倒计时收拢光带；
 * - 倒计时内再次点击：执行删除；超时未点则平滑恢复初始态，避免误删且无需多余弹窗。
 */
@Composable
internal fun HostConfirmDeleteCard(
    look: HostDialogLook,
    label: String,
    confirmLabel: String = "确认删除",
    timeoutMillis: Int = 3000,
    onConfirm: () -> Unit,
) {
    val palette = look.palette
    val haptic = LocalHapticFeedback.current
    var armed by remember { mutableStateOf(false) }
    val countdown = remember { Animatable(0f) }
    val pulse = remember { Animatable(1f) }

    LaunchedEffect(armed) {
        if (armed) {
            pulse.snapTo(0.97f)
            launch {
                pulse.animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                )
            }
            countdown.snapTo(1f)
            countdown.animateTo(0f, tween(timeoutMillis, easing = LinearEasing))
            armed = false
        } else {
            countdown.snapTo(0f)
        }
    }

    val shape = RoundedCornerShape(look.dp(16f))
    val onError = palette.native.role("OnError")
    val bgColor by animateColorAsState(
        targetValue = if (armed) palette.error else palette.page,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
    )
    val borderColor by animateColorAsState(
        targetValue = if (armed) palette.error else palette.borderVariant,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
    )
    val fgColor by animateColorAsState(
        targetValue = if (armed) onError else palette.error,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pulse.value
                scaleY = pulse.value
            }
            .clip(shape)
            .background(bgColor)
            .drawBehind {
                if (armed && countdown.value > 0f) {
                    drawRect(
                        color = onError.copy(alpha = 0.16f),
                        size = Size(size.width * countdown.value, size.height),
                    )
                }
            }
            .border(look.border, borderColor, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = look.press,
                role = Role.Button,
                onClick = {
                    if (!armed) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        armed = true
                    } else {
                        armed = false
                        onConfirm()
                    }
                },
            )
            .heightIn(min = 52.dp)
            .padding(horizontal = look.dp(18f), vertical = look.dp(14f)),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = armed,
            transitionSpec = {
                (fadeIn(tween(180)) + slideInVertically(tween(200)) { if (targetState) it / 3 else -it / 3 })
                    .togetherWith(
                        fadeOut(tween(140)) + slideOutVertically(tween(160)) { if (targetState) -it / 3 else it / 3 },
                    )
            },
        ) { isArmed ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                HostDialogIcon(
                    HostEmbeddedIcons.DeleteOutline,
                    fgColor,
                    Modifier.padding(end = look.dp(8f)).size(look.dp(19f)),
                )
                HostDialogLabel(
                    text = if (isArmed) confirmLabel else label,
                    style = if (isArmed) look.type.labelLarge else look.type.bodyLarge,
                    color = fgColor,
                    maxLines = 1,
                )
            }
        }
    }
}
