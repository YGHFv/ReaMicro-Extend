package com.reamicro.fix.hook

import android.app.Activity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.reamicro.fix.core.HostAutoScanner
import com.reamicro.fix.core.HostSymbols

internal data class HostDexKitScanState(
    val scanning: Boolean,
    val reason: String? = null,
    val report: HostAutoScanner.Report? = null,
    val error: String? = null,
    val resultText: String? = null,
    val hostVersion: String = "",
    val moduleVersion: String = "",
    val onRescan: (() -> Unit)? = null,
    val onReload: (() -> Unit)? = null,
    val onClose: (() -> Unit)? = null,
)

/**
 * 模块侧 Compose 弹窗，复用宿主已生效的应用主题与 Lh4f/Lst2/Ltf2 居中卡片规范。
 * 支持从「扫描中」平滑就地过渡到「扫描结果」，避免关窗重开闪烁。
 */
internal class HostDexKitScanDialog(
    activity: Activity,
    initial: HostDexKitScanState,
) : HostComposeDialog(
    activity = activity,
    adjustResize = false,
    allowCancel = !initial.scanning,
    onCancelled = { if (!initial.scanning) initial.onClose?.invoke() },
    useApplicationTheme = true,
    content = { dialog, look ->
        val hostDialog = dialog as HostDexKitScanDialog
        HostDexKitScanContent(hostDialog, look, hostDialog.state)
    },
) {
    internal val hostActivity: Activity get() = activity

    var state by mutableStateOf(initial)
        private set

    fun update(next: HostDexKitScanState) {
        state = next
        setCancelable(!next.scanning)
        setCanceledOnTouchOutside(!next.scanning)
    }

    override fun cancel() {
        if (state.scanning) return
        state.onClose?.invoke()
        super.dismiss()
    }
}

internal fun readHostVersionName(activity: Activity): String = runCatching {
    activity.packageManager.getPackageInfo(activity.packageName, 0).versionName.orEmpty()
}.getOrDefault("").ifBlank { "未知" }

@Composable
private fun HostDexKitScanContent(
    dialog: HostDexKitScanDialog,
    look: HostDialogLook,
    state: HostDexKitScanState,
) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        shown.animateTo(1f, tween(200, easing = FastOutSlowInEasing))
    }
    val palette = look.palette
    val modalShape = RoundedCornerShape(look.dp(20f))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(Color.Black, alpha = 0.42f * shown.value) }
            .pointerInput(state.scanning) {
                detectTapGestures {
                    if (!state.scanning) dialog.cancel()
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val maxModalHeight = maxHeight * 0.84f
            val scroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(0.88f)
                    .heightIn(max = maxModalHeight)
                    .graphicsLayer {
                        val s = 0.96f + 0.04f * shown.value
                        scaleX = s
                        scaleY = s
                        alpha = shown.value
                    }
                    .clip(modalShape)
                    .background(palette.content)
                    .border(look.border, palette.borderVariant, modalShape)
                    .pointerInput(Unit) { detectTapGestures { /* 拦截弹窗内部点击，不触发遮罩关闭 */ } }
                    .padding(horizontal = look.dp(18f), vertical = look.dp(20f)),
                verticalArrangement = Arrangement.spacedBy(look.dp(14f)),
            ) {
                if (state.scanning) {
                    DexKitScanningBody(look, state)
                } else {
                    DexKitResultBody(dialog, look, state, scroll)
                }
            }
        }
    }
}

@Composable
private fun DexKitScanningBody(look: HostDialogLook, state: HostDexKitScanState) {
    val palette = look.palette
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = look.dp(8f), bottom = look.dp(4f)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(look.dp(12f)),
    ) {
        HostLargeSpinner(look, Modifier.size(look.dp(46f)))
        HostDialogLabel(
            text = "DexKit 自动扫描",
            style = look.type.titleLarge,
            color = palette.text,
            align = TextAlign.Center,
        )
        HostDialogLabel(
            text = if (state.reason != null) "正在适配当前安装的阅微，请稍候…" else "正在重新扫描宿主，请稍候…",
            style = look.type.bodyMedium,
            color = palette.caption,
            align = TextAlign.Center,
        )
        state.reason?.takeIf { it.isNotBlank() }?.let { reason ->
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(palette.page)
                    .border(look.border, palette.borderVariant, CircleShape)
                    .padding(horizontal = look.dp(12f), vertical = look.dp(5f)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(look.dp(7f)),
            ) {
                Box(
                    modifier = Modifier
                        .size(look.dp(6f))
                        .clip(CircleShape)
                        .background(palette.native.role("Tertiary")),
                )
                HostDialogLabel(
                    text = reason,
                    style = look.type.labelMedium,
                    color = palette.text.copy(alpha = 0.82f),
                    maxLines = 1,
                )
            }
        }
    }

    if (state.hostVersion.isNotBlank() || state.moduleVersion.isNotBlank()) {
        HostDialogCard(look) {
            if (state.hostVersion.isNotBlank()) {
                HostDialogKeyValueRow(look, "宿主版本", state.hostVersion)
            }
            if (state.hostVersion.isNotBlank() && state.moduleVersion.isNotBlank()) {
                HostDialogDivider(look, inset = look.dp(16f))
            }
            if (state.moduleVersion.isNotBlank()) {
                HostDialogKeyValueRow(look, "模块版本", state.moduleVersion)
            }
        }
    }
}

@Composable
private fun ColumnScope.DexKitResultBody(
    dialog: HostDexKitScanDialog,
    look: HostDialogLook,
    state: HostDexKitScanState,
    scroll: androidx.compose.foundation.ScrollState,
) {
    val palette = look.palette
    val report = state.report
    val scanError = state.error ?: report?.takeIf { !it.functionalityComplete }?.runtimeFailures?.firstOrNull()
    val notice = dexKitScanNotice(
        scanning = false,
        error = scanError,
        profileId = HostSymbols.profileId,
        hasReport = report != null,
        hasProfile = report?.profile != null,
        failures = report?.runtimeFailures?.isNotEmpty() == true,
        unchanged = report?.unchanged == true,
        cached = report?.cached == true,
    )

    val hasIssue = scanError != null || (report != null && !report.functionalityComplete)
    val isReady = !hasIssue && report != null && report.functionalityComplete
    val statusIcon = if (hasIssue) HostEmbeddedIcons.ErrorOutline else HostEmbeddedIcons.CheckCircle
    val accent = when {
        hasIssue -> palette.error
        isReady -> palette.native.role("Tertiary")
        else -> palette.primary
    }
    val statusFg = when {
        hasIssue && palette.dark -> palette.native.role("OnErrorContainer")
        isReady && palette.dark -> palette.native.role("OnTertiaryContainer")
        !hasIssue && !isReady && palette.dark -> palette.native.role("OnPrimaryContainer")
        else -> accent
    }
    val statusBg = accent.copy(alpha = if (palette.dark) 0.16f else 0.11f)
    val statusBorder = accent.copy(alpha = if (palette.dark) 0.34f else 0.24f)
    val badgeText = when {
        hasIssue -> "存在异常"
        report?.cached == true -> "缓存命中"
        isReady -> "适配就绪"
        else -> "未完成"
    }

    // 顶部状态头
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(look.dp(12f)),
    ) {
        val iconShape = RoundedCornerShape(look.dp(10f))
        Box(
            modifier = Modifier
                .size(look.dp(40f))
                .clip(iconShape)
                .background(statusBg)
                .border(look.border, statusBorder, iconShape),
            contentAlignment = Alignment.Center,
        ) {
            HostDialogIcon(statusIcon, statusFg, Modifier.size(look.dp(22f)))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(look.dp(3f)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(look.dp(8f)),
            ) {
                HostDialogLabel("DexKit 扫描结果", look.type.titleLarge, palette.text, maxLines = 1)
                HostDialogBadge(look, badgeText, statusFg, statusBg, borderColor = statusBorder)
            }
            val subText = state.reason?.takeIf { it.isNotBlank() }
                ?: if (report?.cached == true) "已加载本地适配配置" else "本次宿主 DexKit 扫描已完成"
            HostDialogLabel(subText, look.type.bodyMedium, palette.caption, maxLines = 2)
        }
    }

    // 中间可滚动详情区
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(scroll),
        verticalArrangement = Arrangement.spacedBy(look.dp(12f)),
    ) {
        // 1) 结构化指标卡
        if (report != null) {
            HostDialogCard(look) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MetricTile(
                        look = look,
                        label = "功能查询",
                        value = "${report.featureSucceeded}/${report.featureTotal}",
                        valueColor = if (report.functionalityComplete) palette.native.role("Tertiary") else palette.error,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier
                            .width(look.border)
                            .fillMaxHeight()
                            .padding(vertical = look.dp(10f))
                            .background(palette.borderVariant),
                    )
                    MetricTile(
                        look = look,
                        label = "符号目录",
                        value = "${report.succeeded}/${report.total}",
                        valueColor = if (report.catalogUnresolved.isEmpty()) palette.text else palette.primary,
                        modifier = Modifier.weight(1f),
                    )
                }

                val detailIssues = buildList {
                    if (!state.error.isNullOrBlank()) add(state.error)
                    report.runtimeFailures.take(3).forEach { if (it !in this) add(it) }
                    if (isEmpty() && report.catalogUnresolved.isNotEmpty()) {
                        add("目录未命中 ${report.catalogUnresolved.size} 项：${report.catalogUnresolved.take(3).joinToString("、")}")
                    }
                }
                if (detailIssues.isNotEmpty()) {
                    HostDialogDivider(look, inset = look.dp(16f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = look.dp(16f), vertical = look.dp(11f)),
                        verticalArrangement = Arrangement.spacedBy(look.dp(4f)),
                    ) {
                        HostDialogLabel(
                            text = if (hasIssue) "未通过项" else "目录提示",
                            style = look.type.labelMedium,
                            color = if (hasIssue) palette.error else palette.caption,
                        )
                        detailIssues.forEach { line ->
                            HostDialogLabel("• $line", look.type.bodyMedium, palette.caption)
                        }
                    }
                }
            }
        } else if (!state.resultText.isNullOrBlank() || !state.error.isNullOrBlank()) {
            HostDialogCard(look) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = look.dp(16f), vertical = look.dp(13f)),
                    verticalArrangement = Arrangement.spacedBy(look.dp(4f)),
                ) {
                    HostDialogLabel(
                        text = state.resultText ?: state.error.orEmpty(),
                        style = look.type.bodyMedium,
                        color = if (hasIssue) palette.error else palette.text,
                    )
                }
            }
        }

        // 2) 环境与模式卡
        val modeText = when {
            report == null -> "未生成报告"
            report.cached -> "本地缓存"
            report.unchanged -> "扫描完成（配置无变化，${report.durationMs} ms）"
            else -> "扫描完成（耗时 ${report.durationMs} ms）"
        }
        HostDialogCard(look) {
            HostDialogKeyValueRow(look, "扫描模式", modeText)
            if (state.hostVersion.isNotBlank()) {
                HostDialogDivider(look, inset = look.dp(16f))
                HostDialogKeyValueRow(look, "宿主版本", state.hostVersion)
            }
            if (state.moduleVersion.isNotBlank()) {
                HostDialogDivider(look, inset = look.dp(16f))
                HostDialogKeyValueRow(look, "模块版本", state.moduleVersion)
            }
        }

        // 3) 结果提示卡
        val noticeBg = when {
            hasIssue -> palette.error.copy(alpha = if (palette.dark) 0.14f else 0.08f)
            else -> palette.page
        }
        val noticeBorder = when {
            hasIssue -> palette.error.copy(alpha = if (palette.dark) 0.34f else 0.24f)
            notice.restartRequired -> palette.native.role("Tertiary").copy(alpha = 0.35f)
            else -> palette.borderVariant
        }
        val noticeFg = when {
            hasIssue -> if (palette.dark) palette.native.role("OnErrorContainer") else palette.error
            else -> palette.text
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(look.card)
                .background(noticeBg)
                .border(look.border, noticeBorder, look.card)
                .padding(horizontal = look.dp(14f), vertical = look.dp(11f)),
            verticalArrangement = Arrangement.spacedBy(look.dp(4f)),
        ) {
            HostDialogLabel(notice.message, look.type.bodyMedium, noticeFg)
            HostDialogLabel(
                text = "定位成功不等于全部功能验收；签名变更仍需适配。",
                style = look.type.bodyMedium,
                color = palette.caption,
            )
        }
    }

    // 底部操作按钮区
    val onReload = state.onReload
    val onClose = state.onClose
    val showReload = onReload != null && (report != null || onClose != null || notice.restartRequired)
    val showCloseOnly = !showReload
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(look.dp(10f)),
    ) {
        if (state.onRescan != null) {
            HostDialogButton(
                look = look,
                label = "重新扫描",
                style = HostDialogButtonStyle.Secondary,
                icon = HostEmbeddedIcons.Refresh,
                modifier = Modifier.weight(1f),
                onClick = {
                    dialog.dismiss()
                    state.onRescan.invoke()
                },
            )
        }
        if (showReload) {
            HostDialogButton(
                look = look,
                label = "重载",
                style = HostDialogButtonStyle.Primary,
                modifier = Modifier.weight(1f),
                onClick = {
                    dialog.dismiss()
                    onReload.invoke()
                },
            )
        } else if (showCloseOnly) {
            HostDialogButton(
                look = look,
                label = "关闭",
                style = HostDialogButtonStyle.Primary,
                modifier = Modifier.weight(1f),
                onClick = {
                    dialog.dismiss()
                    onClose?.invoke()
                },
            )
        }
    }
}

@Composable
private fun MetricTile(
    look: HostDialogLook,
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = look.dp(12f), vertical = look.dp(13f)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(look.dp(4f)),
    ) {
        HostDialogLabel(value, look.type.titleMedium, valueColor, maxLines = 1, align = TextAlign.Center)
        HostDialogLabel(label, look.type.bodyMedium, look.palette.caption, maxLines = 1, align = TextAlign.Center)
    }
}

/** 对齐宿主 Lst2;->B 加载窗的 46dp 3dp 线宽 Tertiary 环形进度条。 */
@Composable
private fun HostLargeSpinner(look: HostDialogLook, modifier: Modifier) {
    val turn by rememberInfiniteTransition().animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
    )
    val active = look.palette.native.role("Tertiary")
    val track = look.palette.borderVariant
    Box(
        modifier = modifier
            .progressSemantics()
            .drawBehind {
                val stroke = look.dp(3f).toPx()
                val area = Size(size.width - stroke, size.height - stroke)
                val origin = Offset(stroke / 2f, stroke / 2f)
                drawArc(track, 0f, 360f, false, origin, area, style = Stroke(stroke))
                drawArc(
                    color = active,
                    startAngle = turn - 90f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = origin,
                    size = area,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            },
    )
}
