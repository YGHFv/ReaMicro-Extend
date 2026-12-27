package com.reamicro.fix.ui

import android.graphics.BlurMaskFilter
import android.graphics.Matrix
import android.graphics.Paint as AndroidPaint
import android.graphics.RuntimeShader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.graphics.drawable.Icon as AndroidIcon
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.widget.ImageView
import androidx.core.os.BundleCompat
import org.json.JSONObject
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reamicro.fix.R
import com.reamicro.fix.cloud.local.MerchantTransport
import com.reamicro.fix.core.HostPackages
import com.reamicro.fix.notification.BookshelfUpdateNotifications
import com.reamicro.fix.cloud.local.LocalTaskRunner
import com.reamicro.fix.notification.MerchantPreviewResult
import com.reamicro.fix.notification.courtyardCareSample
import com.reamicro.fix.notification.taskResultSample
import com.reamicro.fix.notification.taskResultTitle
import com.reamicro.fix.notification.CloudTaskNotifications
import com.reamicro.fix.notification.IslandGlyphMotion
import com.reamicro.fix.notification.IslandStatusCopy
import com.reamicro.fix.notification.LiveProgressSegment
import com.reamicro.fix.notification.cloudTaskNotificationBody
import com.reamicro.fix.notification.cloudTaskNotificationText
import com.reamicro.fix.notification.onlineCompletionDownloadBigText
import com.reamicro.fix.notification.onlineCompletionDownloadText
import com.reamicro.fix.notification.onlineCompletionDownloadTitle
import com.reamicro.fix.notification.onlineCompletionStageSubText
import com.reamicro.fix.reload.HotReloadNotifications
import com.reamicro.fix.notification.HyperFocusProtocolV3
import com.reamicro.fix.notification.LiveNotificationRenderer
import com.reamicro.fix.notification.NotificationBadgeIcons
import com.reamicro.fix.notification.NotificationBadgeKind
import com.reamicro.fix.notification.NotificationIconSlot
import com.reamicro.fix.notification.NotificationStyle
import com.reamicro.fix.notification.NotificationStyleConfig
import com.reamicro.fix.notification.NotificationSymbolOptics
import com.reamicro.fix.notification.WishResultPreview
import com.reamicro.fix.notification.observeWishResultPreview
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt

internal enum class NotificationPreviewScene(val taskType: String? = null) {
    ONLINE_DOWNLOAD,
    TASK_MERCHANT("traveling_merchant"),
    TASK_PAWN("pawn"),
    TASK_WISH(WishResultPreview.TASK_TYPE),
    TASK_DAILY_LORE("yeshe_checkin"),
    TASK_COURTYARD("courtyard_care"),
    TASK_AUTO_READ("cloud_auto_read"),
    BOOKSHELF_UPDATE,
    HOT_RELOAD,
}

internal data class PreviewCardSpec(
    val stageDurationMs: Long,
    val island: HyperFocusProtocolV3.Payload?,
    val title: String,
    val body: String,
    val liveBody: String,
    val pipelineLine: String?,
    val subText: String,
    val liveSubText: String,
    val liveChipText: String,
    val liveProgress: Float?,
    val badgeKind: NotificationBadgeKind,
    val isResultType: Boolean,
    val isSuccess: Boolean,
    val isCyanAccent: Boolean,
    val rewardItemsJson: String = "",
    val segments: List<LiveProgressSegment>,
    val milestoneFractions: List<Float>,
    val actions: List<Pair<String, Boolean>>,
    val standardProgress: Float? = null,
    val isProgressIndeterminate: Boolean = false,
    val taskResult: String = "",
    val taskType: String = "",
    val accentHex: String = "",
    val glyphMotion: IslandGlyphMotion? = null,
    val leadingOpenIcon: Boolean = false,
    val isLiveOngoing: Boolean = false,
)

internal data class PreviewSceneStrings(
    val pauseAction: String = "暂停",
    val cancelAction: String = "取消",
    val openModuleAction: String = "进入模块",
    val recordsAction: String = "查看记录",
    val taskSubText: String = "自动任务 · 主号",
    val bookshelfTitle: String = "书架自动更新完成",
    val reloadSubText: String = "模块热重载",
)

@Composable
internal fun previewSceneTitle(scene: NotificationPreviewScene): String = when (scene) {
    NotificationPreviewScene.ONLINE_DOWNLOAD -> stringResource(R.string.notification_preview_scene_progress)
    NotificationPreviewScene.TASK_MERCHANT -> stringResource(R.string.notification_preview_scene_merchant)
    NotificationPreviewScene.TASK_PAWN -> stringResource(R.string.notification_preview_scene_pawn)
    NotificationPreviewScene.TASK_WISH -> stringResource(R.string.notification_preview_scene_wish)
    NotificationPreviewScene.TASK_DAILY_LORE -> stringResource(R.string.task_daily_lore)
    NotificationPreviewScene.TASK_COURTYARD -> stringResource(R.string.notification_preview_scene_courtyard)
    NotificationPreviewScene.TASK_AUTO_READ -> stringResource(R.string.notification_preview_scene_auto_read)
    NotificationPreviewScene.BOOKSHELF_UPDATE -> stringResource(R.string.notification_preview_scene_bookshelf)
    NotificationPreviewScene.HOT_RELOAD -> stringResource(R.string.notification_preview_scene_hot_reload)
}

@Composable
internal fun UnifiedPreviewViewport(
    pagerState: PagerState,
    scenes: List<NotificationPreviewScene>,
    activeStyle: NotificationStyle,
    styleConfig: NotificationStyleConfig,
    launcherIconStyle: ModuleIconStyle,
    darkTheme: Boolean,
    merchantTransport: MerchantTransport,
    merchantResult: MerchantPreviewResult,
    modifier: Modifier = Modifier,
) {
    val stageBgBrush = remember(activeStyle, darkTheme) {
        showcaseStageBrush(activeStyle, darkTheme)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .squircleSurface(Color.Transparent, 20.dp)
            .background(stageBgBrush)
            .squircleBorder(
                width = 0.8.dp,
                color = if (darkTheme) Color.White.copy(alpha = 0.08f)
                else MiuixTheme.colorScheme.outline.copy(alpha = 0.28f),
                cornerRadius = 20.dp,
            ),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = tween(220)),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            pageSpacing = 14.dp,
            verticalAlignment = Alignment.CenterVertically,
        ) { page ->
            val scene = scenes[page]
            val sampleTransport = if (scene == NotificationPreviewScene.TASK_MERCHANT) merchantTransport else MerchantTransport.NONE
            val allSteps = buildLifecyclePreviewSteps(scene, sampleTransport, merchantResult)
            val islandSteps = remember(allSteps) { allSteps.filter { it.island != null } }
            val isCurrentPage = pagerState.currentPage == page
            val activeSteps = if (activeStyle == NotificationStyle.MI_ISLAND) islandSteps else allSteps
            var stepIndex by remember(scene) { mutableIntStateOf(0) }
            LaunchedEffect(scene, isCurrentPage, activeSteps.size, sampleTransport) {
                stepIndex = 0
                if (!isCurrentPage || activeSteps.size == 1) return@LaunchedEffect
                while (true) {
                    delay(activeSteps[stepIndex].stageDurationMs)
                    stepIndex = (stepIndex + 1) % activeSteps.size
                }
            }
            AnimatedContent(
                targetState = activeStyle,
                transitionSpec = {
                    (fadeIn(tween(200)) togetherWith fadeOut(tween(130))).using(SizeTransform(clip = false))
                },
                label = "previewStyleSwitch",
            ) { style ->
                val steps = if (style == NotificationStyle.MI_ISLAND) islandSteps else allSteps
                val spec = steps[stepIndex.coerceIn(steps.indices)]
                when (style) {
                    NotificationStyle.MI_ISLAND -> MiIslandScenePreview(
                        payload = checkNotNull(spec.island),
                        outerGlow = styleConfig.miIslandOuterGlow,
                        launcherIconStyle = launcherIconStyle,
                        darkTheme = darkTheme,
                    )
                    NotificationStyle.LIVE_ACTIVITY -> Android16ScenePreview(
                        spec = spec,
                        dynamicColor = styleConfig.liveActivityDynamicColor,
                        darkTheme = darkTheme,
                    )
                    NotificationStyle.STANDARD -> StandardScenePreview(
                        spec = spec,
                        darkTheme = darkTheme,
                    )
                }
            }
        }
    }
}

private fun showcaseStageBrush(
    activeStyle: NotificationStyle,
    darkTheme: Boolean,
): Brush = when (activeStyle) {
    NotificationStyle.MI_ISLAND -> Brush.verticalGradient(
        if (darkTheme) listOf(Color(0xFF0E131F), Color(0xFF151C2D), Color(0xFF101522))
        else listOf(Color(0xFFEAEEF8), Color(0xFFF3F6FC)),
    )
    NotificationStyle.LIVE_ACTIVITY -> SolidColor(
        if (darkTheme) Color(0xFF121316) else Color(0xFFECEEF3),
    )
    NotificationStyle.STANDARD -> Brush.linearGradient(
        if (darkTheme) listOf(Color(0xFF161921), Color(0xFF1D212B))
        else listOf(Color(0xFFF1F4F9), Color(0xFFF7F9FC)),
    )
}

@Composable
private fun buildLifecyclePreviewSteps(
    scene: NotificationPreviewScene,
    merchantTransport: MerchantTransport,
    merchantResult: MerchantPreviewResult,
): List<PreviewCardSpec> {
    val context = LocalContext.current
    val canReturnToHost = remember(context) {
        HostPackages.all.any { context.packageManager.getLaunchIntentForPackage(it) != null }
    }
    val strings = PreviewSceneStrings(
        pauseAction = stringResource(R.string.notification_preview_action_pause),
        cancelAction = stringResource(R.string.action_cancel),
        openModuleAction = stringResource(R.string.notification_preview_action_open_module),
        recordsAction = stringResource(R.string.notification_preview_action_records),
        taskSubText = stringResource(R.string.notification_preview_subtext_task),
        bookshelfTitle = stringResource(R.string.notification_preview_bookshelf_title),
        reloadSubText = stringResource(R.string.notification_preview_subtext_reload),
    )
    val wish = if (scene == NotificationPreviewScene.TASK_WISH) {
        remember(context) { observeWishResultPreview(context.applicationContext) }
            .collectAsState(initial = WishResultPreview.example).value
    } else WishResultPreview.example
    return remember(scene, strings, canReturnToHost, wish, merchantTransport, merchantResult) {
        buildNotificationPreviewSpecs(scene, strings, canReturnToHost, wish, merchantTransport, merchantResult)
    }
}

@JvmOverloads
internal fun buildNotificationPreviewSpecs(
    scene: NotificationPreviewScene,
    strings: PreviewSceneStrings = PreviewSceneStrings(),
    canReturnToHost: Boolean = true,
    wish: WishResultPreview = WishResultPreview.example,
    merchantTransport: MerchantTransport = MerchantTransport.NONE,
    merchantResult: MerchantPreviewResult = MerchantPreviewResult.TREASURE,
): List<PreviewCardSpec> = when (scene) {
    NotificationPreviewScene.ONLINE_DOWNLOAD -> buildOnlineDownloadLifecycleSteps(strings)
    NotificationPreviewScene.TASK_WISH -> buildSingleTaskLifecycleSteps(
        taskType = WishResultPreview.TASK_TYPE,
        resultRaw = wish.text,
        resultItemsJson = wish.displayItems,
        strings = strings.copy(taskSubText = wish.subText),
        fullTitle = wish.title,
        result = wish.result,
    )
    NotificationPreviewScene.BOOKSHELF_UPDATE -> buildBookshelfLifecycleSteps(strings)
    NotificationPreviewScene.HOT_RELOAD -> buildHotReloadLifecycleSteps(strings, canReturnToHost)
    else -> {
        val type = requireNotNull(scene.taskType)
        val sample = taskResultSample(type, merchantResult)
        val courtyard = scene == NotificationPreviewScene.TASK_COURTYARD
        val first = if (courtyard) courtyardCareSample else sample
        val steps = buildSingleTaskLifecycleSteps(
            taskType = type,
            resultRaw = first.text,
            resultItemsJson = first.items,
            strings = strings,
            merchantTransport = merchantTransport,
        )
        if (courtyard) steps + taskResultPreview(
            taskType = type,
            fullTitle = "主号 · ${taskResultTitle(type, sample.text, "success")}",
            resultRaw = sample.text,
            resultItemsJson = sample.items,
            strings = strings,
        ) else steps
    }
}

private fun buildOnlineDownloadLifecycleSteps(strings: PreviewSceneStrings): List<PreviewCardSpec> {
    val book = LiveNotificationRenderer.DOWNLOAD_PREVIEW_BOOK
    val pause = strings.pauseAction to false
    val cancel = strings.cancelAction to false
    val open = strings.openModuleAction to true
    return LiveNotificationRenderer.downloadPreviewSteps.map { step ->
        buildOnlineCompletionPreviewStep(
            bookName = book,
            status = step.status,
            progress = step.progress,
            done = step.done,
            stageDurationMs = step.previewDurationMs,
            forceFloat = step.forceFloat,
            notificationKey = "",
            actions = if (step.done) listOf(open) else listOf(pause, cancel),
        )
    }
}

private fun buildOnlineCompletionPreviewStep(
    bookName: String,
    status: String,
    progress: Int,
    done: Boolean,
    stageDurationMs: Long,
    forceFloat: Boolean? = null,
    notificationKey: String = "",
    actions: List<Pair<String, Boolean>>,
): PreviewCardSpec {
    val live = LiveNotificationRenderer.onlineDownloadLiveSpec(progress, status, done)
    val island = LiveNotificationRenderer.onlineDownloadIslandPayload(
        bookName = bookName,
        status = status,
        progress = progress,
        done = done,
        cancellable = true,
        outerGlow = true,
        forceFloat = forceFloat,
        spec = live,
        notificationKey = notificationKey,
    )
    val semanticAccentHex = island.accentHex.takeUnless {
        it.equals(IslandStatusCopy.HEX_PRIMARY, ignoreCase = true)
    }.orEmpty()
    return PreviewCardSpec(
        stageDurationMs = stageDurationMs,
        island = island,
        title = onlineCompletionDownloadTitle(bookName, progress, status, done).toString(),
        body = onlineCompletionDownloadText(bookName, status, progress, done).toString(),
        liveBody = LiveNotificationRenderer.onlineDownloadLiveBodyText(status, progress, done, bookName, notificationKey),
        pipelineLine = onlineCompletionDownloadBigText(bookName, status, progress, done, notificationKey).toString().substringAfter('\n', ""),
        subText = onlineCompletionStageSubText(status, done, bookName, notificationKey),
        liveSubText = LiveNotificationRenderer.onlineDownloadLiveSubText(status, done, bookName, notificationKey),
        liveChipText = LiveNotificationRenderer.onlineDownloadLiveChipText(progress, status, done, bookName, notificationKey),
        liveProgress = (live.progressInTotal / 100f).takeIf { live.showLiveProgress },
        standardProgress = (progress / 100f).takeUnless {
            done || live.isSuccess || live.isFailed || live.isPaused || live.isCancelled
        },
        isProgressIndeterminate = live.isIndeterminate,
        badgeKind = island.badgeKind,
        isResultType = false,
        isSuccess = live.isSuccess,
        isCyanAccent = island.accentHex == IslandStatusCopy.HEX_BOOKSHELF,
        segments = live.segments,
        milestoneFractions = live.points.map { it.position / 100f },
        actions = actions,
        accentHex = semanticAccentHex,
        glyphMotion = island.glyphMotion,
        isLiveOngoing = !done && !live.isSuccess,
    )
}

private fun buildSingleTaskLifecycleSteps(
    taskType: String,
    resultRaw: String,
    resultItemsJson: String,
    strings: PreviewSceneStrings,
    fullTitle: String = "主号 · ${LocalTaskRunner.localTaskTitle(taskType)}",
    merchantTransport: MerchantTransport = MerchantTransport.NONE,
    result: String = "success",
): List<PreviewCardSpec> {
    val progressTitle = if (result == "success") fullTitle else fullTitle.removeSuffix("异常")
    val wakingSpec = LiveNotificationRenderer.taskProgressLiveSpec("waking")
    val runningSpec = LiveNotificationRenderer.taskProgressLiveSpec("running")
    val wakingIsland = CloudTaskNotifications.progressIslandPayload(
        taskType, "waking", progressTitle, outerGlow = true, merchantTransport = merchantTransport,
    )
    val runningIsland = CloudTaskNotifications.progressIslandPayload(
        taskType, "running", progressTitle, outerGlow = true, merchantTransport = merchantTransport,
    )
    val wakingBody = IslandStatusCopy.taskProgressContent("waking", taskType)
    val runningBody = IslandStatusCopy.taskProgressContent("running", taskType)
    return listOf(
        // Stage 1: Waking local engine
        PreviewCardSpec(
            stageDurationMs = LiveNotificationRenderer.TASK_PREVIEW_WAKE_MS,
            island = wakingIsland,
            title = progressTitle,
            body = wakingBody,
            liveBody = wakingBody,
            pipelineLine = null,
            subText = strings.taskSubText,
            liveSubText = strings.taskSubText,
            liveChipText = LiveNotificationRenderer.taskProgressLiveChipText(taskType, "waking"),
            liveProgress = wakingSpec.progressInTotal / 100f,
            standardProgress = wakingSpec.progressInTotal / 100f,
            isProgressIndeterminate = wakingSpec.isIndeterminate,
            badgeKind = wakingSpec.badgeKind,
            isResultType = false,
            isSuccess = false,
            isCyanAccent = false,
            segments = wakingSpec.segments,
            milestoneFractions = wakingSpec.points.map { it.position / 100f },
            actions = listOf(strings.recordsAction to false),
            accentHex = wakingIsland.accentHex,
            glyphMotion = wakingIsland.glyphMotion,
            isLiveOngoing = true,
        ),
        // Stage 2: Executing task
        PreviewCardSpec(
            stageDurationMs = 1950L,
            island = runningIsland,
            title = progressTitle,
            body = runningBody,
            liveBody = runningBody,
            pipelineLine = null,
            subText = strings.taskSubText,
            liveSubText = strings.taskSubText,
            liveChipText = LiveNotificationRenderer.taskProgressLiveChipText(taskType, "running"),
            liveProgress = runningSpec.progressInTotal / 100f,
            standardProgress = runningSpec.progressInTotal / 100f,
            isProgressIndeterminate = runningSpec.isIndeterminate,
            badgeKind = runningSpec.badgeKind,
            isResultType = false,
            isSuccess = false,
            isCyanAccent = false,
            segments = runningSpec.segments,
            milestoneFractions = runningSpec.points.map { it.position / 100f },
            actions = listOf(strings.recordsAction to false),
            glyphMotion = runningIsland.glyphMotion,
            isLiveOngoing = true,
        ),
        taskResultPreview(taskType, fullTitle, resultRaw, resultItemsJson, strings, merchantTransport, result),
    )
}

private fun taskResultPreview(
    taskType: String,
    fullTitle: String,
    resultRaw: String,
    resultItemsJson: String,
    strings: PreviewSceneStrings,
    merchantTransport: MerchantTransport = MerchantTransport.NONE,
    result: String = "success",
): PreviewCardSpec {
    val resultBody = cloudTaskNotificationBody(resultRaw, resultItemsJson, taskType, result).text
    val resultIsland = CloudTaskNotifications.resultIslandPayload(
        fullTitle, resultBody, taskType, result, outerGlow = true, itemsJson = resultItemsJson,
        merchantTransport = merchantTransport,
    )
    return PreviewCardSpec(
        stageDurationMs = 3000L,
        island = resultIsland,
        title = fullTitle,
        body = resultBody,
        liveBody = resultBody,
        pipelineLine = null,
        subText = strings.taskSubText,
        liveSubText = strings.taskSubText,
        liveChipText = resultIsland.shortText,
        liveProgress = null,
        badgeKind = resultIsland.badgeKind,
        isResultType = true,
        taskResult = result,
        taskType = taskType,
        isSuccess = false,
        isCyanAccent = false,
        rewardItemsJson = resultItemsJson,
        segments = emptyList(),
        milestoneFractions = emptyList(),
        actions = listOf(strings.recordsAction to true),
        accentHex = resultIsland.accentHex,
        glyphMotion = resultIsland.glyphMotion,
    )
}

private fun buildBookshelfLifecycleSteps(strings: PreviewSceneStrings): List<PreviewCardSpec> {
    val pause = strings.pauseAction to false
    val cancel = strings.cancelAction to false
    val openAction = strings.openModuleAction to true
    val batchBookName = "书架批量更新"
    val batchKey = "update:bookshelf-preview"
    val doneTitle = strings.bookshelfTitle
    val doneSummary = "3 本新增 12 章，已检查 15/15 本；诡秘之主 +6章，道诡异仙 +4章，宿命之环 +2章"
    val reportPayload = BookshelfUpdateNotifications.islandPayload(doneTitle, doneSummary, outerGlow = true)
    return listOf(
        // Stage 1: Updating a book in the bookshelf batch (mirrors BookshelfCompletionHook)
        buildOnlineCompletionPreviewStep(
            bookName = batchBookName,
            status = "5/15 本 · 诡秘之主 · 下载新增章节 4/6",
            progress = 34,
            done = false,
            stageDurationMs = 2000L,
            notificationKey = batchKey,
            actions = listOf(pause, cancel),
        ),
        // Stage 2: Bookshelf scan progress
        buildOnlineCompletionPreviewStep(
            bookName = batchBookName,
            status = "已检查 11/15 本",
            progress = 73,
            done = false,
            stageDurationMs = 2000L,
            notificationKey = batchKey,
            actions = listOf(pause, cancel),
        ),
        // Stage 3: Summary completed
        PreviewCardSpec(
            stageDurationMs = 3100L,
            island = reportPayload,
            title = doneTitle,
            body = doneSummary,
            liveBody = doneSummary,
            pipelineLine = null,
            subText = "书架更新",
            liveSubText = "书架更新",
            liveChipText = HyperFocusProtocolV3.compactIslandRightLabel(reportPayload.shortText),
            liveProgress = null,
            badgeKind = reportPayload.badgeKind,
            isResultType = true,
            isSuccess = false,
            isCyanAccent = true,
            segments = emptyList(),
            milestoneFractions = emptyList(),
            actions = listOf(openAction),
            accentHex = reportPayload.accentHex,
            glyphMotion = reportPayload.glyphMotion,
        ),
    )
}

private fun buildHotReloadLifecycleSteps(
    strings: PreviewSceneStrings,
    canReturnToHost: Boolean,
): List<PreviewCardSpec> {
    val loadingMessage = "正在卸载旧回调并装载新模块，请稍候"
    val doneMessage = "API102 原地热重载完成"
    val runningSpec = LiveNotificationRenderer.hotReloadLiveSpec(finished = false)
    val finishedSpec = LiveNotificationRenderer.hotReloadLiveSpec(finished = true)
    val runningIsland = HotReloadNotifications.islandPayload(
        finished = false,
        canReturnToHost = canReturnToHost,
        outerGlow = true,
        message = loadingMessage,
    )
    val finishedIsland = HotReloadNotifications.islandPayload(
        finished = true,
        canReturnToHost = canReturnToHost,
        outerGlow = true,
        message = doneMessage,
    )
    return listOf(
        // Stage 1: Unloading old hooks & loading new module
        PreviewCardSpec(
            stageDurationMs = 2100L,
            island = runningIsland,
            title = runningIsland.title,
            body = loadingMessage,
            liveBody = LiveNotificationRenderer.hotReloadLiveBodyText(false, loadingMessage),
            pipelineLine = null,
            subText = strings.reloadSubText,
            liveSubText = strings.reloadSubText,
            liveChipText = LiveNotificationRenderer.hotReloadLiveChipText(false, runningSpec.progressInTotal),
            liveProgress = runningSpec.progressInTotal / 100f,
            standardProgress = runningIsland.progress?.div(100f),
            badgeKind = runningSpec.badgeKind,
            isResultType = false,
            isSuccess = false,
            isCyanAccent = false,
            segments = runningSpec.segments,
            milestoneFractions = runningSpec.points.map { it.position / 100f },
            actions = emptyList(),
            glyphMotion = runningIsland.glyphMotion,
            isLiveOngoing = true,
        ),
        // Stage 2: Reload finished
        PreviewCardSpec(
            stageDurationMs = 3000L,
            island = finishedIsland,
            title = finishedIsland.title,
            body = doneMessage,
            liveBody = LiveNotificationRenderer.hotReloadLiveBodyText(true, doneMessage),
            pipelineLine = null,
            subText = strings.reloadSubText,
            liveSubText = strings.reloadSubText,
            liveChipText = LiveNotificationRenderer.hotReloadLiveChipText(true, finishedSpec.progressInTotal),
            liveProgress = finishedSpec.progressInTotal / 100f,
            standardProgress = finishedIsland.progress?.div(100f),
            badgeKind = finishedSpec.badgeKind,
            isResultType = false,
            isSuccess = true,
            isCyanAccent = false,
            segments = finishedSpec.segments,
            milestoneFractions = finishedSpec.points.map { it.position / 100f },
            actions = if (canReturnToHost) listOf("返回阅微" to true) else listOf(strings.openModuleAction to true),
            accentHex = finishedIsland.accentHex,
            glyphMotion = finishedIsland.glyphMotion,
            leadingOpenIcon = canReturnToHost,
        ),
    )
}

private val HYPEROS_OUTER_GLOW_POSITIONS = floatArrayOf(0.0f, 0.20f, 0.40f, 0.62f, 0.82f, 1.0f)

// The preview uses the selected launcher icon's colors with the existing edge motion.
private const val HYPEROS_ISLAND_GLOW_AGSL = """
uniform float2 uCenter;
uniform float2 uRectSize;
uniform float  uCornerRadius;
uniform float  uGlowSpread;
uniform float  uPhase;
uniform float  uBreath;
uniform float  uAlpha;
uniform float3 uPalette0;
uniform float3 uPalette1;
uniform float3 uPalette2;
uniform float3 uPalette3;
uniform float3 uPalette4;

const float PI = 3.14159265;
const float TWO_PI = 6.2831853;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half3 hyperOsLightPalette(float angleNorm) {
    float t = fract(angleNorm);
    half3 c0 = half3(uPalette0);
    half3 c1 = half3(uPalette1);
    half3 c2 = half3(uPalette2);
    half3 c3 = half3(uPalette3);
    half3 c4 = half3(uPalette4);
    if (t < 0.20) return mix(c0, c1, smoothstep(0.00, 0.20, t));
    if (t < 0.40) return mix(c1, c2, smoothstep(0.20, 0.40, t));
    if (t < 0.62) return mix(c2, c3, smoothstep(0.40, 0.62, t));
    if (t < 0.82) return mix(c3, c4, smoothstep(0.62, 0.82, t));
    return mix(c4, c0, smoothstep(0.82, 1.00, t));
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord - uCenter;
    float2 halfBox = max(uRectSize * 0.5, float2(1.0));
    float sdf = sdRoundedBox(p, halfBox, uCornerRadius);
    if (sdf >= uGlowSpread) {
        return half4(0.0);
    }

    float2 normP = p / halfBox;
    float angle = atan(normP.y, normP.x);
    float angleNorm = (angle / TWO_PI) + 0.5 + (uPhase / TWO_PI);
    half3 baseCol = hyperOsLightPalette(angleNorm);

    float orbit1 = 0.5 + 0.5 * cos(angle - uPhase);
    float orbit2 = 0.5 + 0.5 * cos(angle - uPhase + PI);
    float crescent = pow(orbit1, 3.0) * 0.46 + pow(orbit2, 3.0) * 0.28;
    half3 col = mix(baseCol, half3(uPalette1), half(crescent * 0.42));

    float outerDist = max(sdf, 0.0);
    float normDist = outerDist / max(uGlowSpread, 1.0);
    float gaussian = exp(-normDist * normDist * 4.4);
    float zeroEnvelope = 1.0 - smoothstep(0.42, 1.0, normDist);
    float outerField = gaussian * zeroEnvelope * step(0.0, sdf);

    float rim = exp(-abs(sdf) / 2.2) * (0.68 + crescent * 0.42);
    float innerSoft = exp(-max(-sdf, 0.0) / 3.0) * step(sdf, 0.0) * 0.30;

    float intensity = max(outerField * 0.82 * (0.78 + crescent * 0.36), max(rim * 0.72, innerSoft));
    float a = clamp(intensity * uBreath * uAlpha, 0.0, 1.0);
    return half4(col * half(a), half(a));
}
"""

@Composable
private fun MiIslandScenePreview(
    payload: HyperFocusProtocolV3.Payload,
    outerGlow: Boolean,
    launcherIconStyle: ModuleIconStyle,
    darkTheme: Boolean,
) {
    val context = LocalContext.current
    val params = remember(payload, outerGlow) {
        HyperFocusProtocolV3.buildParamJson(payload.copy(outerGlow = outerGlow)).getJSONObject("param_v2")
    }
    val pictures = remember(context, payload, launcherIconStyle) {
        HyperFocusProtocolV3.buildPictures(context, payload, launcherIconStyle)
    }
    val island = params.getJSONObject("param_island")
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SuperIslandCapsule(island, pictures, Modifier.weight(1f, fill = false))
            SmallIslandBadge(island.getJSONObject("smallIslandArea"), pictures)
        }
        Spacer(Modifier.height(18.dp))
        FocusNotificationPreviewCard(params, pictures, launcherIconStyle, darkTheme, payload.actions)
    }
}

@Composable
private fun FocusPicture(pictures: Bundle, key: String, size: Dp, description: String? = null) {
    val icon = BundleCompat.getParcelable(pictures, key, AndroidIcon::class.java) ?: return
    FocusIcon(icon, size, description)
}

@Composable
private fun FocusIcon(icon: AndroidIcon, size: Dp, description: String? = null) {
    val context = LocalContext.current
    val drawable = remember(context, icon) { icon.loadDrawable(context) } ?: return
    AndroidView(
        factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
        modifier = Modifier.size(size),
        onRelease = { it.setImageDrawable(null) },
        update = { view ->
            view.contentDescription = description
            if (view.drawable !== drawable) view.setImageDrawable(drawable)
        },
    )
}

private fun JSONObject.previewColor(key: String, fallback: Color): Color =
    optString(key).takeIf { it.isNotBlank() }?.let { Color(android.graphics.Color.parseColor(it)) } ?: fallback

internal fun decodeFocusHtml(raw: String): String {
    val unwrapped = if (raw.startsWith("<big>") && raw.endsWith("</big>")) {
        raw.substring(5, raw.length - 6)
    } else {
        raw
    }
    return if ('&' !in unwrapped) unwrapped else unwrapped.replace("&lt;", "<").replace("&amp;", "&")
}

@Composable
private fun Dp.toUnscaledSp(): TextUnit = with(LocalDensity.current) { this@toUnscaledSp.toSp() }

@Composable
private fun FocusProgressRing(info: JSONObject, size: Dp, strokeWidth: Dp, expandedAction: Boolean = false) {
    val fraction by animateFloatAsState(
        targetValue = info.getInt("progress").coerceIn(0, 100) / 100f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 240f),
        label = "focusProgress",
    )
    val fill = Color(android.graphics.Color.parseColor(info.getString(if (expandedAction) "colorProgressDark" else "colorReach")))
    val track = Color(android.graphics.Color.parseColor(info.getString(if (expandedAction) "colorProgressEndDark" else "colorUnReach")))
    val start = if (info.optBoolean("isCCW")) -90f else 0f
    Canvas(Modifier.size(size).padding(strokeWidth / 2)) {
        val stroke = Stroke(width = strokeWidth.toPx(), cap = StrokeCap.Round)
        drawArc(track, 0f, 360f, false, style = stroke)
        drawArc(fill, start, 360f * fraction.coerceIn(0f, 1f), false, style = stroke)
    }
}

@Composable
private fun SmallIslandBadge(area: JSONObject, pictures: Bundle) {
    val combined = area.optJSONObject("combinePicInfo")
    val picture = (combined ?: area).getJSONObject("picInfo")
    Box(Modifier.size(34.dp).clip(CircleShape).background(Color.Black), contentAlignment = Alignment.Center) {
        combined?.optJSONObject("progressInfo")?.let { FocusProgressRing(it, 28.dp, 2.dp) }
        FocusPicture(pictures, picture.getString("pic"), 20.dp)
    }
}

private class HyperOsGlowRenderer(palette: IconStagePalette) {
    val colors = intArrayOf(
        palette.primary.toArgb(),
        palette.highlight.toArgb(),
        palette.secondary.toArgb(),
        lerp(palette.secondary, palette.primary, 0.5f).toArgb(),
        lerp(palette.primary, palette.secondary, 0.15f).toArgb(),
        palette.primary.toArgb(),
    )
    val runtimeShader: RuntimeShader? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        runCatching {
            RuntimeShader(HYPEROS_ISLAND_GLOW_AGSL).apply {
                for (index in 0 until colors.lastIndex) {
                    val color = Color(colors[index])
                    setFloatUniform("uPalette$index", color.red, color.green, color.blue)
                }
            }
        }.getOrNull()
    } else {
        null
    }
    val shaderPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG)
    val fallbackBlurPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
    }
    val fallbackRimPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        style = AndroidPaint.Style.STROKE
    }
    val matrix = Matrix()
    var lastBlurRadiusPx: Float = -1f
}

private fun DrawScope.drawPreviewOuterGlow(
    renderer: HyperOsGlowRenderer,
    rectWidthPx: Float,
    rectHeightPx: Float,
    cornerRadiusPx: Float,
    spreadPx: Float,
    phaseRad: Float,
    angleDeg: Float,
    breath: Float,
    alpha: Float,
    darkStage: Boolean,
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    val stageGain = alpha * if (darkStage) 0.53f else 0.45f

    val shader = renderer.runtimeShader
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
        shader.setFloatUniform("uCenter", cx, cy)
        shader.setFloatUniform("uRectSize", rectWidthPx, rectHeightPx)
        shader.setFloatUniform("uCornerRadius", cornerRadiusPx)
        shader.setFloatUniform("uGlowSpread", spreadPx)
        shader.setFloatUniform("uPhase", phaseRad)
        shader.setFloatUniform("uBreath", breath)
        shader.setFloatUniform("uAlpha", stageGain)
        renderer.shaderPaint.shader = shader
        val bleed = spreadPx + 1f
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(
                cx - rectWidthPx / 2f - bleed,
                cy - rectHeightPx / 2f - bleed,
                cx + rectWidthPx / 2f + bleed,
                cy + rectHeightPx / 2f + bleed,
                renderer.shaderPaint,
            )
        }
        return
    }

    // API < 33 smooth Gaussian BlurMaskFilter fallback (zero concentric ring banding)
    val modulated = IntArray(renderer.colors.size) { i ->
        val c = renderer.colors[i]
        val a = ((android.graphics.Color.alpha(c) * stageGain * breath).toInt()).coerceIn(0, 255)
        (a shl 24) or (c and 0x00FFFFFF)
    }
    renderer.matrix.reset()
    renderer.matrix.setRotate(angleDeg, cx, cy)
    val sweep = SweepGradient(cx, cy, modulated, HYPEROS_OUTER_GLOW_POSITIONS).apply {
        setLocalMatrix(renderer.matrix)
    }
    val blurRadius = (spreadPx * 0.48f).coerceAtLeast(1f)
    if (kotlin.math.abs(renderer.lastBlurRadiusPx - blurRadius) > 0.5f) {
        renderer.fallbackBlurPaint.maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
        renderer.lastBlurRadiusPx = blurRadius
    }
    renderer.fallbackBlurPaint.shader = sweep
    renderer.fallbackBlurPaint.strokeWidth = spreadPx * 0.45f
    renderer.fallbackRimPaint.shader = sweep
    renderer.fallbackRimPaint.strokeWidth = 1.4.dp.toPx()

    val left = cx - rectWidthPx / 2f
    val top = cy - rectHeightPx / 2f
    val right = cx + rectWidthPx / 2f
    val bottom = cy + rectHeightPx / 2f
    drawIntoCanvas { canvas ->
        val out = 1.5.dp.toPx()
        canvas.nativeCanvas.drawRoundRect(
            left - out, top - out, right + out, bottom + out,
            cornerRadiusPx + out, cornerRadiusPx + out,
            renderer.fallbackBlurPaint,
        )
        canvas.nativeCanvas.drawRoundRect(
            left, top, right, bottom,
            cornerRadiusPx, cornerRadiusPx,
            renderer.fallbackRimPaint,
        )
    }
}

@Composable
private fun SuperIslandCapsule(island: JSONObject, pictures: Bundle, modifier: Modifier = Modifier) {
    val area = island.getJSONObject("bigIslandArea")
    val left = area.getJSONObject("imageTextInfoLeft")
    val progress = area.optJSONObject("progressTextInfo")
    val highlight = island.previewColor("highlightColor", Color.White)
    Row(
        modifier
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.83f, stiffness = 230f),
                alignment = Alignment.Center,
            )
            .width(IntrinsicSize.Max)
            .height(34.dp)
            .clip(CircleShape)
            .background(Color.Black)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FocusPicture(pictures, left.getJSONObject("picInfo").getString("pic"), 20.dp)
            left.optJSONObject("textInfo")?.let { IslandText(it, highlight, Modifier.weight(1f, fill = false)) }
        }
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(11.dp).background(Color(0xFF0E1118), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(3.5.dp).background(Color(0xFF233352), CircleShape))
            }
        }
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            (progress ?: area).optJSONObject("textInfo")?.let {
                IslandText(it, highlight, Modifier.weight(1f, fill = false))
            }
            progress?.getJSONObject("progressInfo")?.let { FocusProgressRing(it, 20.dp, 2.dp) }
        }
    }
}

@Composable
private fun IslandText(info: JSONObject, highlight: Color, modifier: Modifier) {
    val condensed = remember { FontFamily(Typeface.create("sans-serif-condensed", Typeface.NORMAL)) }
    val highlighted = info.optBoolean("showHighlightColor")
    val frontTitle = info.optString("frontTitle").takeIf { it.isNotBlank() }
    val caption = info.optString("content").takeIf { it.isNotBlank() }
    val turnAnim = info.optBoolean("turnAnim", true)
    AnimatedContent(
        targetState = IslandTextState(
            title = info.getString("title"),
            narrow = info.optBoolean("narrowFont"),
            color = if (highlighted) highlight else Color.White,
            frontTitle = frontTitle,
            caption = caption,
        ),
        modifier = modifier,
        transitionSpec = {
            if (turnAnim) {
                (fadeIn(tween(220)) + slideInVertically(tween(240)) { it / 3 }) togetherWith
                    (fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 3 })
            } else {
                fadeIn(tween(160)) togetherWith fadeOut(tween(120))
            }
        },
        label = "islandText",
    ) { state ->
        // Matches MIUISystemUIPlugin IslandTitleStyle (island_title_size=14dp, mipro-demibold, unscaled).
        val titleSize = 14.dp.toUnscaledSp()
        val captionSize = 10.dp.toUnscaledSp()
        if (state.narrow && state.frontTitle == null && state.caption == "分钟") {
            ReadingMinuteLabel(state.title, state.color, condensed)
            return@AnimatedContent
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            state.frontTitle?.let {
                Text(
                    text = it,
                    fontSize = captionSize,
                    fontWeight = FontWeight.Normal,
                    color = state.color.copy(alpha = state.color.alpha * 0.8f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }
            Text(
                text = state.title,
                fontSize = titleSize,
                fontWeight = FontWeight.SemiBold,
                fontFamily = if (state.narrow) condensed else null,
                color = state.color,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
            state.caption?.let {
                Text(
                    text = it,
                    fontSize = captionSize,
                    fontWeight = FontWeight.Normal,
                    color = state.color.copy(alpha = state.color.alpha * 0.8f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

@Composable
private fun ReadingMinuteLabel(amount: String, color: Color, condensed: FontFamily) {
    Layout(
        modifier = Modifier.clipToBounds().clearAndSetSemantics { contentDescription = "${amount}分钟" },
        content = {
            Text(amount, fontSize = 14.dp.toUnscaledSp(), fontFamily = condensed,
                fontWeight = FontWeight.SemiBold, color = color, maxLines = 1, softWrap = false)
            Text("分钟", fontSize = 11.dp.toUnscaledSp(), color = color.copy(alpha = color.alpha * 0.8f),
                maxLines = 1, softWrap = false)
        },
        measurePolicy = ReadingMinuteMeasurePolicy,
    )
}

private object ReadingMinuteMeasurePolicy : MeasurePolicy {
    // SuperIslandCapsule asks for IntrinsicSize.Max before allocating the two sides.
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        measurables.sumOf { it.maxIntrinsicWidth(height) } + 1.dp.roundToPx()

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val natural = constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity, minHeight = 0)
        val number = measurables[0].measure(natural)
        val unit = measurables[1].measure(natural)
        val gap = 1.dp.roundToPx()
        val available = constraints.maxWidth
        val compactScale = 0.79f
        val compactWidth = ceil(number.width * compactScale).toInt()
        val withUnit = gap + unit.width
        val showUnit = compactWidth + withUnit <= available
        // IslandRightTextViewHolder.updateWidth: try to keep the whole unit, then prefer a full-size number.
        val scale = when {
            number.width + withUnit <= available -> 1f
            showUnit -> compactScale
            number.width + gap <= available -> 1f
            compactWidth + gap <= available -> compactScale
            number.width <= available -> 1f
            else -> compactScale
        }
        val visibleNumberWidth = if (scale == 1f) number.width else compactWidth
        val width = (visibleNumberWidth + if (showUnit) withUnit else 0).coerceIn(constraints.minWidth, available)
        val height = maxOf(number.height, unit.height).coerceIn(constraints.minHeight, constraints.maxHeight)
        val pivot = TransformOrigin(if (layoutDirection == LayoutDirection.Ltr) 1f else 0f, 0.5f)
        return layout(width, height) {
            number.placeRelativeWithLayer(visibleNumberWidth - number.width, height - number.height) {
                transformOrigin = pivot
                scaleX = scale
                scaleY = scale
            }
            if (showUnit) unit.placeRelative(visibleNumberWidth + gap, height - unit.height)
        }
    }
}

private data class IslandTextState(
    val title: String,
    val narrow: Boolean,
    val color: Color,
    val frontTitle: String?,
    val caption: String?,
)

private const val HYPEROS_EXPANDED_REFERENCE_WIDTH_DP = 368f

@Composable
private fun FocusNotificationPreviewCard(
    params: JSONObject,
    pictures: Bundle,
    launcherIconStyle: ModuleIconStyle,
    darkStage: Boolean,
    actionSpecs: List<HyperFocusProtocolV3.ActionSpec>,
) {
    val text = params.getJSONObject("iconTextInfo")
    val actions = params.optJSONArray("actions")
    val showGlow = params.has("outEffectSrc")
    val glowAlpha by animateFloatAsState(
        targetValue = if (showGlow) 1f else 0f,
        animationSpec = tween(320),
        label = "outerGlowAlpha",
    )
    val cardModifier = if (showGlow || glowAlpha > 0.01f) {
        val animation = rememberInfiniteTransition(label = "expandedIslandGlow")
        val phase = animation.animateFloat(
            0f, (2.0 * PI).toFloat(), infiniteRepeatable(tween(5600, easing = LinearEasing)), label = "glowPhase",
        )
        val breath = animation.animateFloat(
            0.74f, 1f, infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glowBreath",
        )
        val palette = iconStagePalette(launcherIconStyle, isDark = darkStage)
        val renderer = remember(palette) { HyperOsGlowRenderer(palette) }
        Modifier.drawBehind {
            drawPreviewOuterGlow(
                renderer, size.width, size.height, 30.dp.toPx(), 14.dp.toPx(),
                phase.value, phase.value * 180f / PI.toFloat(), breath.value, glowAlpha, darkStage,
            )
        }
    } else Modifier
    // Render using exact MIUISystemUIPlugin dp metrics proportionally fitted to the preview stage
    // (reference 368dp expanded island width, unscaled fontScale=1f) so line breaks and truncation match SystemUI.
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        val baseDensity = LocalDensity.current
        val scale = (maxWidth.value / HYPEROS_EXPANDED_REFERENCE_WIDTH_DP).coerceIn(0.72f, 1f)
        val islandDensity = remember(baseDensity, scale) {
            Density(density = baseDensity.density * scale, fontScale = 1f)
        }
        CompositionLocalProvider(LocalDensity provides islandDensity) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 396.dp)
                    .then(cardModifier)
                    .squircleSurface(Color(0xF71A1A1A), 30.dp)
                    .padding(16.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    FocusIconTextHeroRow(text, pictures, Modifier.weight(1f))
                    if (actions != null) {
                        Spacer(Modifier.width(10.dp))
                        FocusCircularActionsRow(actions, pictures, actionSpecs)
                    }
                }
                params.optJSONObject("multiProgressInfo")?.let { progress ->
                    Spacer(Modifier.height(10.dp))
                    FocusMultiProgressBar(progress)
                }
                params.optJSONObject("hintInfo")?.let { hint ->
                    Spacer(Modifier.height(10.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .height(1.6.dp)
                            .background(Color(0x19FFFFFF)),
                    )
                    Spacer(Modifier.height(10.dp))
                    FocusHintActionBar(hint, pictures)
                }
                params.optJSONArray("textButton")?.let { buttons ->
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(buttons.length()) { index ->
                            val button = buttons.getJSONObject(index)
                            val highlighted = button.has("actionBgColorDark")
                            FocusPreviewButton(
                                text = decodeFocusHtml(button.getString("actionTitle")),
                                highlighted = highlighted,
                                accentColor = button.previewColor("actionBgColorDark", Color.DarkGray),
                                textColor = button.previewColor(
                                    "actionTitleColorDark",
                                    if (highlighted) Color.White else Color(0xFFE8EEF8),
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusIconTextHeroRow(text: JSONObject, pictures: Bundle, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // Matches focus_notification_module_new_image_text: 48dp icon centered inside 56dp slot, 8dp end gap.
        Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            FocusPicture(pictures, text.getJSONObject("animIconInfo").getString("srcDark"), 48.dp)
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = decodeFocusHtml(text.getString("title")),
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = text.previewColor("colorTitleDark", Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            val content = decodeFocusHtml(text.getString("content"))
            val subContent = decodeFocusHtml(text.optString("subContent"))
            val contentColor = text.previewColor("colorContentDark", Color.LightGray)
            if (subContent.isBlank()) {
                Text(
                    text = content,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                FocusAdaptedContentRow(
                    content = content,
                    subContent = subContent,
                    contentColor = contentColor,
                    subContentColor = text.previewColor("colorSubContentDark", Color.Gray),
                )
            }
        }
    }
}

/**
 * Mirrors `ModuleNewImageTextViewHolder.adaptContentViews()` in `MIUISystemUIPlugin`:
 * wrap both `content` and `subContent` around `|` (`4dp` each side) when they fit;
 * on overflow, cap `content` at `min(naturalWidth, (available - divider) / 2)` and give `subContent` the remainder.
 */
@Composable
private fun FocusAdaptedContentRow(
    content: String,
    subContent: String,
    contentColor: Color,
    subContentColor: Color,
) {
    val gapPx = with(LocalDensity.current) { 4.dp.roundToPx() }
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Text(
                text = content,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "|",
                fontSize = 14.sp,
                lineHeight = 18.sp,
                color = subContentColor,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = subContent,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                color = subContentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) { measurables, constraints ->
        val maxW = constraints.maxWidth
        val unconstrained = Constraints(maxWidth = Constraints.Infinity, maxHeight = constraints.maxHeight)
        val dividerPlaceable = measurables[1].measure(unconstrained)
        val dividerTotal = dividerPlaceable.width + gapPx * 2
        val contentNatural = measurables[0].maxIntrinsicWidth(constraints.maxHeight)
        val subNatural = measurables[2].maxIntrinsicWidth(constraints.maxHeight)
        val (contentPlaceable, subPlaceable) = if (contentNatural + dividerTotal + subNatural <= maxW) {
            measurables[0].measure(Constraints(maxWidth = maxW, maxHeight = constraints.maxHeight)) to
                measurables[2].measure(Constraints(maxWidth = maxW, maxHeight = constraints.maxHeight))
        } else {
            val remaining = (maxW - dividerTotal).coerceAtLeast(0)
            val contentW = minOf(contentNatural, remaining / 2)
            val subW = (remaining - contentW).coerceAtLeast(0)
            measurables[0].measure(Constraints(maxWidth = contentW, maxHeight = constraints.maxHeight)) to
                measurables[2].measure(Constraints(maxWidth = subW, maxHeight = constraints.maxHeight))
        }
        val height = maxOf(contentPlaceable.height, dividerPlaceable.height, subPlaceable.height)
        layout(maxW, height) {
            var x = 0
            contentPlaceable.placeRelative(x, (height - contentPlaceable.height) / 2)
            x += contentPlaceable.width + gapPx
            dividerPlaceable.placeRelative(x, (height - dividerPlaceable.height) / 2)
            x += dividerPlaceable.width + gapPx
            subPlaceable.placeRelative(x, (height - subPlaceable.height) / 2)
        }
    }
}

@Composable
private fun FocusCircularActionsRow(
    actions: org.json.JSONArray,
    pictures: Bundle,
    actionSpecs: List<HyperFocusProtocolV3.ActionSpec>,
) {
    // Matches focus_notification_module_button_1 in MIUISystemUIPlugin:
    // focus_notify_action_height = 52dp, focus_notify_circle_stroke_width = 3.79dp, 10dp spacing.
    val buttonSize = 52.dp
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(actions.length()) { index ->
            val action = actions.getJSONObject(index)
            val progress = action.optJSONObject("progressInfo")
            Box(
                Modifier.size(buttonSize),
                contentAlignment = Alignment.Center,
            ) {
                if (progress != null) FocusProgressRing(progress, buttonSize, 3.8.dp, expandedAction = true)
                val kind = actionSpecs.firstOrNull { it.key == action.optString("action") }?.iconKind
                val nativeIcon = kind?.let { HyperFocusProtocolV3.nativeActionIcon(it, isDark = true) }
                if (nativeIcon != null) {
                    FocusIcon(nativeIcon, buttonSize, action.optString("actionTitle"))
                } else {
                    FocusPicture(pictures, action.optString("actionIconDark"), buttonSize, action.optString("actionTitle"))
                }
            }
        }
    }
}

@Composable
private fun FocusHintActionBar(hint: JSONObject, pictures: Bundle) {
    val action = hint.getJSONObject("actionInfo")
    val actionIcon = action.optString("actionIconDark").takeIf { it.isNotEmpty() }
    val hintTag = decodeFocusHtml(hint.optString("content"))
    // Matches focus_notification_module_button_3 + focus_notification_module_mark_4 in MIUISystemUIPlugin.
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = decodeFocusHtml(hint.getString("title")),
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = hint.previewColor("colorTitleDark", Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (hintTag.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .padding(bottom = 1.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(hint.previewColor("colorContentBg", Color(0x1EFFFFFF)))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = hintTag,
                        modifier = Modifier.widthIn(max = 70.dp),
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = hint.previewColor("colorContentDark", Color.White),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(action.previewColor("actionBgColorDark", Color.DarkGray))
                .padding(
                    start = if (actionIcon == null) 12.dp else 8.dp,
                    end = 12.dp,
                    top = if (actionIcon == null) 5.5.dp else 4.5.dp,
                    bottom = if (actionIcon == null) 5.5.dp else 4.5.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (actionIcon != null) {
                FocusPicture(pictures, actionIcon, 19.dp)
                Spacer(Modifier.width(2.dp))
            }
            Text(
                text = decodeFocusHtml(action.getString("actionTitle")),
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = action.previewColor("actionTitleColorDark", Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun OpticallyAlignedNotificationSymbol(
    kind: NotificationBadgeKind,
    slot: NotificationIconSlot,
    containerSize: Dp,
    tint: Color,
) {
    OpticallyAlignedVariableSymbol(
        symbol = kind.symbol,
        optics = NotificationBadgeIcons.resolveOptics(kind, slot),
        containerSize = containerSize,
        tint = tint,
    )
}

@Composable
private fun OpticallyAlignedVariableSymbol(
    symbol: VariableSymbol,
    optics: NotificationSymbolOptics,
    containerSize: Dp,
    tint: Color,
) {
    val baseSize = containerSize * optics.boxRatio
    Symbol(
        symbol = symbol,
        contentDescription = null,
        modifier = Modifier
            .size(baseSize)
            .graphicsLayer {
                scaleX = optics.scale
                scaleY = optics.scale
                translationX = size.width * optics.offsetXFraction
                translationY = size.height * optics.offsetYFraction
            },
        weight = optics.weight,
        tint = tint,
    )
}

@Composable
private fun PreviewSemanticBadge(
    kind: NotificationBadgeKind,
    slot: NotificationIconSlot,
    accentColor: Color,
    cardSurface: Color,
    darkTheme: Boolean,
    badgeSize: Dp = 36.dp,
    glyphMotion: IslandGlyphMotion? = null,
) {
    val containerBg = accentColor.copy(alpha = if (darkTheme) 0.16f else 0.10f)
    val glyphColor = NotificationBadgeIcons.badgeGlyphOn(accentColor, containerBg.compositeOver(cardSurface))
    val borderCol = accentColor.copy(alpha = if (darkTheme) 0.28f else 0.18f)
    val corner = badgeSize * 0.32f
    Box(
        modifier = Modifier
            .size(badgeSize)
            .squircleSurface(containerBg, corner)
            .squircleBorder(width = 0.8.dp, color = borderCol, cornerRadius = corner),
        contentAlignment = Alignment.Center,
    ) {
        if (glyphMotion != null) {
            PreviewBadgeGlyph(glyphMotion, glyphColor, badgeSize * 0.62f)
        } else {
            OpticallyAlignedNotificationSymbol(
                kind = kind,
                slot = slot,
                containerSize = badgeSize * 0.88f,
                tint = glyphColor,
            )
        }
    }
}

@Composable
private fun PreviewBadgeGlyph(motion: IslandGlyphMotion, tint: Color, size: Dp) {
    if (motion == IslandGlyphMotion.COURTYARD_RESULT || motion == IslandGlyphMotion.PAWN_RESULT) {
        val icon = remember(motion, tint) { motion.createIcon(tint.toArgb()) }
        FocusIcon(icon, size)
    } else {
        Icon(painterResource(motion.vectorRes), null, Modifier.size(size), tint = tint)
    }
}

@Composable
private fun FocusMultiProgressBar(info: JSONObject) {
    val label = decodeFocusHtml(info.getString("title"))
    val fill = Color(android.graphics.Color.parseColor(info.getString("color")))
    // The ROM drawable owns the faded color; multiProgressInfo has no field for overriding it.
    val track = Color(android.graphics.Color.parseColor(HyperFocusProtocolV3.PROGRESS_TRACK_HEX))
    val nodes = info.optInt("points").coerceIn(0, 4)
    val animatedProgress by animateFloatAsState(
        targetValue = info.getInt("progress").coerceIn(0, 100).toFloat(),
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 240f),
        label = "focusMultiProgress",
    )
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                color = info.previewColor("colorTitleDark", Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
            val barH = 12.dp.toPx()
            val cy = size.height / 2f
            val topY = cy - barH / 2f
            val progress = animatedProgress.coerceIn(0f, 100f)
            val segments = nodes.coerceAtLeast(1)
            val step = 100 / segments
            val current = (progress / step).toInt()
            val nodeSlot = 16.dp.toPx()
            val available = (size.width - nodes * nodeSlot).coerceAtLeast(0f)
            val segWidth = available * step / 100f
            val gap = 2.dp.toPx()
            val corner = CornerRadius(barH / 2)
            for (i in 0 until segments) {
                val x = i * (segWidth + nodeSlot)
                val start = x + if (i > 0) gap else 0f
                val endGap = if (nodes > 0) gap else 0f
                val width = (x + segWidth - endGap - start).coerceAtLeast(0f)
                drawRoundRect(if (i < current) fill else track, Offset(start, topY), Size(width, barH), corner)
                if (i == current) {
                    val filled = ((progress - i * step) * available / 100f - endGap).coerceIn(0f, width)
                    if (filled > 0f) drawRoundRect(fill, Offset(start, topY), Size(filled, barH), corner)
                }
                if (nodes > 0) {
                    val center = Offset(x + segWidth + nodeSlot / 2, cy)
                    if (i < current) {
                        drawCircle(fill, 6.dp.toPx(), center)
                    } else {
                        drawCircle(if (i == current) fill else track, 6.dp.toPx(), center, style = Stroke(3.dp.toPx()))
                        if (i == current) drawCircle(fill, 3.dp.toPx(), center)
                    }
                }
            }
        }
    }
}

@Composable
private fun FocusPreviewButton(
    text: String,
    highlighted: Boolean,
    accentColor: Color,
    textColor: Color = if (highlighted) Color.White else Color(0xFFE8EEF8),
    modifier: Modifier = Modifier,
) {
    val bgColor = if (highlighted) accentColor else Color(0xFF3B3E47)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bgColor)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val ANDROID16_SHADE_REFERENCE_WIDTH_DP = 364f

@Immutable
private data class Android16ShadePalette(
    val statusInk: Color,
    val cardSurface: Color,
    val onCard: Color,
    val onCardSecondary: Color,
    val headerMuted: Color,
    val chevronBg: Color,
    val badgeSurface: Color,
    val trackBg: Color,
)

private fun resolveAndroid16ShadePalette(darkTheme: Boolean): Android16ShadePalette =
    if (darkTheme) {
        Android16ShadePalette(
            statusInk = Color(0xFFDCE0E8),
            cardSurface = NotificationBadgeIcons.cardSurface(isDark = true),
            onCard = Color(0xFFF1F3F6),
            onCardSecondary = Color(0xFFB4BAC6),
            headerMuted = Color(0xFF8E95A4),
            chevronBg = Color(0xFF2B2E35),
            badgeSurface = NotificationBadgeIcons.liveBadgeSurface(isDark = true),
            trackBg = Color(0xFF333741),
        )
    } else {
        Android16ShadePalette(
            statusInk = Color(0xFF1E222B),
            cardSurface = NotificationBadgeIcons.cardSurface(isDark = false),
            onCard = Color(0xFF1A1C20),
            onCardSecondary = Color(0xFF565C68),
            headerMuted = Color(0xFF6B7280),
            chevronBg = Color(0xFFEDF0F5),
            badgeSurface = NotificationBadgeIcons.liveBadgeSurface(isDark = false),
            trackBg = Color(0xFFDCE1EA),
        )
    }

@Composable
private fun Android16ScenePreview(
    spec: PreviewCardSpec,
    dynamicColor: Boolean,
    darkTheme: Boolean,
) {
    val liveProgress = spec.liveProgress
    val isProgressCard = !spec.isResultType && liveProgress != null
    val isPromotedChip = isProgressCard && spec.isLiveOngoing
    val primaryCol = resolveAndroid16Accent(spec, dynamicColor, darkTheme)
    val animatedPrimary by animateColorAsState(primaryCol, tween(260), label = "android16Primary")
    val palette = remember(darkTheme) { resolveAndroid16ShadePalette(darkTheme) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        val baseDensity = LocalDensity.current
        val scale = (maxWidth.value / ANDROID16_SHADE_REFERENCE_WIDTH_DP).coerceIn(0.76f, 1f)
        val shadeDensity = remember(baseDensity, scale) {
            Density(density = baseDensity.density * scale, fontScale = 1f)
        }
        CompositionLocalProvider(LocalDensity provides shadeDensity) {
            Column(
                modifier = Modifier
                    .widthIn(max = 392.dp)
                    .fillMaxWidth(),
            ) {
                Android16StatusStrip(
                    chipText = spec.liveChipText,
                    chipColor = animatedPrimary,
                    isPromoted = isPromotedChip,
                    palette = palette,
                )
                Spacer(Modifier.height(10.dp))
                Android16NotificationCard(
                    spec = spec,
                    liveProgress = liveProgress,
                    isProgressCard = isProgressCard,
                    accentColor = animatedPrimary,
                    semanticTitles = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN,
                    palette = palette,
                    darkTheme = darkTheme,
                )
            }
        }
    }
}

@Composable
private fun resolveAndroid16Accent(
    spec: PreviewCardSpec,
    dynamicColor: Boolean,
    darkTheme: Boolean,
): Color {
    val effectiveAccentHex = spec.accentHex.takeUnless {
        !spec.isResultType && it.equals(IslandStatusCopy.HEX_TERTIARY, ignoreCase = true)
    }.orEmpty()
    val semanticColor = effectiveAccentHex.takeIf { it.isNotBlank() }?.let {
        Color(LiveNotificationRenderer.resolveSemanticAccentColor(it, darkTheme))
    }
    val statusOverride = LiveNotificationRenderer.taskResultStatusColor(spec.taskResult, darkTheme)?.let(::Color)
    return when {
        statusOverride != null -> statusOverride
        semanticColor != null -> semanticColor
        spec.isSuccess -> Color(LiveNotificationRenderer.resolveSemanticAccentColor(IslandStatusCopy.HEX_SUCCESS, darkTheme))
        spec.isCyanAccent -> Color(LiveNotificationRenderer.resolveSemanticAccentColor(IslandStatusCopy.HEX_BOOKSHELF, darkTheme))
        else -> {
            val context = LocalContext.current
            val keyColor = LocalModuleThemeConfig.current.keyColor
            remember(context, darkTheme, dynamicColor, keyColor) {
                Color(LiveNotificationRenderer.resolveAppAccentColor(context, darkTheme, dynamicColor))
            }
        }
    }
}

@Composable
private fun Android16StatusStrip(
    chipText: String,
    chipColor: Color,
    isPromoted: Boolean,
    palette: Android16ShadePalette,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "14:28",
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            color = palette.statusInk,
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        AnimatedContent(
            targetState = isPromoted,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(130)) },
            label = "android16StatusMode",
        ) { promoted ->
            if (promoted) {
                val chipInk = contentColorOn(chipColor)
                Row(
                    modifier = Modifier
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(chipColor)
                        .animateContentSize(animationSpec = spring(dampingRatio = 0.88f, stiffness = 260f))
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_notification_reamicrofix),
                        contentDescription = null,
                        modifier = Modifier.size(11.dp),
                        tint = chipInk,
                    )
                    Spacer(Modifier.width(4.dp))
                    AnimatedContent(
                        targetState = chipText.take(7),
                        transitionSpec = {
                            (fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 3 }) togetherWith
                                (fadeOut(tween(120)) + slideOutVertically(tween(140)) { -it / 3 })
                        },
                        label = "android16ChipMorph",
                    ) { label ->
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = chipInk,
                            maxLines = 1,
                        )
                    }
                }
            } else {
                // Non-ongoing results appear only as a monochrome app icon in the status bar on native Android 16.
                Box(modifier = Modifier.height(22.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_notification_reamicrofix),
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = palette.statusInk.copy(alpha = 0.78f),
                    )
                }
            }
        }
    }
}

@Composable
private fun Android16NotificationCard(
    spec: PreviewCardSpec,
    liveProgress: Float?,
    isProgressCard: Boolean,
    accentColor: Color,
    semanticTitles: Boolean,
    palette: Android16ShadePalette,
    darkTheme: Boolean,
) {
    val moduleName = stringResource(R.string.module_name)
    val nowLabel = stringResource(R.string.notification_preview_time_now)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.cardSurface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Android16CardHeaderRow(
            moduleName = moduleName,
            subText = spec.liveSubText,
            nowLabel = nowLabel,
            accentColor = accentColor,
            palette = palette,
        )
        Spacer(Modifier.height(8.dp))
        Android16CardContentRow(
            spec = spec,
            isProgressCard = isProgressCard,
            accentColor = accentColor,
            semanticTitles = semanticTitles,
            palette = palette,
            darkTheme = darkTheme,
        )
        if (isProgressCard && liveProgress != null) {
            Spacer(Modifier.height(14.dp))
            Android16ProgressBar(
                spec = spec,
                progress = liveProgress,
                primary = accentColor,
                palette = palette,
                darkTheme = darkTheme,
            )
        }
        if (spec.actions.isNotEmpty()) {
            Spacer(Modifier.height(if (isProgressCard) 10.dp else 12.dp))
            Android16ActionRow(
                actions = spec.actions,
                accentColor = accentColor,
                palette = palette,
            )
        }
    }
}

@Composable
private fun Android16CardHeaderRow(
    moduleName: String,
    subText: String,
    nowLabel: String,
    accentColor: Color,
    palette: Android16ShadePalette,
) {
    val smallIconInk = contentColorOn(accentColor)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Real Android notification header renders smallIcon inside a solid notification.color circle.
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(accentColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_notification_reamicrofix),
                contentDescription = null,
                modifier = Modifier.size(10.5.dp),
                tint = smallIconInk,
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = moduleName,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                color = palette.onCardSecondary,
                maxLines = 1,
            )
            Text(
                text = if (subText.isNotBlank()) " · $subText · $nowLabel" else " · $nowLabel",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = palette.headerMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(palette.chevronBg),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(8.dp, 4.5.dp)) {
                val stroke = 1.3.dp.toPx()
                val midX = size.width / 2f
                drawLine(
                    color = palette.onCardSecondary,
                    start = Offset(0f, size.height * 0.85f),
                    end = Offset(midX, size.height * 0.18f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = palette.onCardSecondary,
                    start = Offset(midX, size.height * 0.18f),
                    end = Offset(size.width, size.height * 0.85f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun Android16CardContentRow(
    spec: PreviewCardSpec,
    isProgressCard: Boolean,
    accentColor: Color,
    semanticTitles: Boolean,
    palette: Android16ShadePalette,
    darkTheme: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            val titleColor = if (semanticTitles && spec.taskResult.equals("failed", ignoreCase = true)) {
                accentColor
            } else {
                palette.onCard
            }
            Text(
                text = spec.title,
                fontSize = 15.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            if (spec.rewardItemsJson.isNotBlank()) {
                val coloredItems = remember(spec, darkTheme) {
                    cloudTaskNotificationText(
                        spec.body,
                        spec.rewardItemsJson,
                        spec.taskType,
                        darkTheme,
                        spec.taskResult,
                    ).toPreviewAnnotatedString()
                }
                Text(
                    text = coloredItems,
                    fontSize = 13.sp,
                    lineHeight = 18.5.sp,
                    color = palette.onCardSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = spec.liveBody,
                    fontSize = 13.sp,
                    lineHeight = 18.5.sp,
                    color = palette.onCardSecondary,
                    maxLines = if (isProgressCard) 2 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Android16LargeIcon(
            kind = spec.badgeKind,
            accentColor = accentColor,
            surfaceColor = palette.badgeSurface,
            glyphMotion = spec.glyphMotion,
        )
    }
}

@Composable
private fun Android16LargeIcon(
    kind: NotificationBadgeKind,
    accentColor: Color,
    surfaceColor: Color,
    glyphMotion: IslandGlyphMotion? = null,
) {
    val size = 44.dp
    val glyphColor = NotificationBadgeIcons.badgeGlyphOn(accentColor, surfaceColor)
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.25f))
            .background(surfaceColor),
        contentAlignment = Alignment.Center,
    ) {
        if (glyphMotion != null) {
            PreviewBadgeGlyph(glyphMotion, glyphColor, size * 0.56f)
        } else {
            OpticallyAlignedNotificationSymbol(
                kind = kind,
                slot = NotificationIconSlot.LIVE_CARD_BADGE,
                containerSize = size * 0.86f,
                tint = glyphColor,
            )
        }
    }
}

@Composable
private fun Android16ProgressBar(
    spec: PreviewCardSpec,
    progress: Float,
    primary: Color,
    palette: Android16ShadePalette,
    darkTheme: Boolean,
) {
    if (spec.isProgressIndeterminate) {
        Android16IndeterminateTrack(primary = primary, trackColor = palette.trackBg)
    } else {
        Android16DeterminateProgressTrack(
            spec = spec,
            progress = progress,
            primary = primary,
            palette = palette,
            darkTheme = darkTheme,
        )
    }
}

@Composable
private fun Android16IndeterminateTrack(
    primary: Color,
    trackColor: Color,
) {
    // Native Android 16 setProgressIndeterminate(true) renders a smooth bar without tracker or end icons.
    val transition = rememberInfiniteTransition(label = "android16Indeterminate")
    val phase by transition.animateFloat(
        initialValue = -0.32f,
        targetValue = 1.32f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
            RepeatMode.Restart,
        ),
        label = "indeterminateSweep",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(4.5.dp)) {
            val radius = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(color = trackColor, cornerRadius = radius)
            val startFrac = (phase - 0.18f).coerceIn(0f, 1f)
            val endFrac = (phase + 0.18f).coerceIn(0f, 1f)
            val barW = size.width * (endFrac - startFrac)
            if (barW > 0f) {
                drawRoundRect(
                    color = primary,
                    topLeft = Offset(size.width * startFrac, 0f),
                    size = Size(barW, size.height),
                    cornerRadius = radius,
                )
            }
        }
    }
}

@Composable
private fun Android16DeterminateProgressTrack(
    spec: PreviewCardSpec,
    progress: Float,
    primary: Color,
    palette: Android16ShadePalette,
    darkTheme: Boolean,
) {
    val weights = remember(spec.segments) {
        spec.segments.map { it.weight.coerceAtLeast(1).toFloat() }.ifEmpty { listOf(100f) }
    }
    val colors = remember(spec.segments, primary, darkTheme) {
        spec.segments.map { Color(LiveNotificationRenderer.resolveRoleColor(it.role, primary.toArgb(), darkTheme)) }
            .ifEmpty { listOf(primary) }
    }
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 220f),
        label = "android16LiveProgress",
    )
    val total = weights.sum().coerceAtLeast(1f)
    val clampedProg = animatedProgress.coerceIn(0f, 1f)
    val endReached = progress >= 1f && clampedProg >= 0.99f

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val density = LocalDensity.current
        val trackerSize = 22.dp
        val endNodeSize = 14.dp
        val trackerSizePx = with(density) { trackerSize.toPx() }
        val endNodeSizePx = with(density) { endNodeSize.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }
        val gapPx = with(density) { 3.dp.toPx() }
        val activeBarPx = with(density) { 5.dp.toPx() }
        val idleBarPx = with(density) { 3.5.dp.toPx() }

        val trackStartPx = trackerSizePx / 2f
        val trackSpanPx = liveProgressTrackSpanPx(widthPx, trackerSizePx, endNodeSizePx, gapPx)
        val trackerOffsetPx = computeSegmentedTrackerX(
            widthPx = trackSpanPx,
            gapPx = gapPx,
            barHPx = activeBarPx,
            weights = weights,
            total = total,
            progress = clampedProg,
        )

        if (trackSpanPx > 0f) {
            Canvas(modifier = Modifier.fillMaxWidth().height(22.dp)) {
                drawAndroid16SegmentedTrack(
                    weights = weights,
                    colors = colors,
                    milestoneFractions = spec.milestoneFractions,
                    total = total,
                    clampedProg = clampedProg,
                    trackStartPx = trackStartPx,
                    trackSpanPx = trackSpanPx,
                    gapPx = gapPx,
                    activeBarPx = activeBarPx,
                    idleBarPx = idleBarPx,
                    primary = primary,
                    trackBg = palette.trackBg,
                    cardSurface = palette.cardSurface,
                )
            }

            Android16ProgressEndNode(
                reached = endReached,
                primary = primary,
                cardSurface = palette.cardSurface,
                darkTheme = darkTheme,
                size = endNodeSize,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        Android16ProgressTrackerDisc(
            kind = spec.badgeKind,
            glyphMotion = spec.glyphMotion,
            primary = primary,
            cardSurface = palette.cardSurface,
            size = trackerSize,
            offsetXPx = trackerOffsetPx.roundToInt(),
        )
    }
}

private fun DrawScope.drawAndroid16SegmentedTrack(
    weights: List<Float>,
    colors: List<Color>,
    milestoneFractions: List<Float>,
    total: Float,
    clampedProg: Float,
    trackStartPx: Float,
    trackSpanPx: Float,
    gapPx: Float,
    activeBarPx: Float,
    idleBarPx: Float,
    primary: Color,
    trackBg: Color,
    cardSurface: Color,
) {
    val cy = size.height / 2f
    val activeTopY = cy - activeBarPx / 2f
    val idleTopY = cy - idleBarPx / 2f
    val availW = (trackSpanPx - gapPx * (weights.size - 1)).coerceAtLeast(0f)
    val currentVal = clampedProg * total
    var curX = trackStartPx
    var acc = 0f

    weights.forEachIndexed { idx, w ->
        val segW = availW * (w / total)
        drawRoundRect(
            color = trackBg,
            topLeft = Offset(curX, idleTopY),
            size = Size(segW, idleBarPx),
            cornerRadius = CornerRadius(idleBarPx / 2f, idleBarPx / 2f),
        )
        val fillCol = colors.getOrElse(idx) { primary }
        val segEnd = acc + w
        if (currentVal >= segEnd) {
            drawRoundRect(
                color = fillCol,
                topLeft = Offset(curX, activeTopY),
                size = Size(segW, activeBarPx),
                cornerRadius = CornerRadius(activeBarPx / 2f, activeBarPx / 2f),
            )
        } else if (currentVal > acc) {
            val frac = (currentVal - acc) / w
            val fw = (segW * frac).coerceAtLeast(activeBarPx).coerceAtMost(segW)
            drawRoundRect(
                color = fillCol,
                topLeft = Offset(curX, activeTopY),
                size = Size(fw, activeBarPx),
                cornerRadius = CornerRadius(activeBarPx / 2f, activeBarPx / 2f),
            )
        }
        curX += segW + gapPx
        acc += w
    }

    milestoneFractions.forEach { frac ->
        val clampedF = frac.coerceIn(0f, 1f)
        if (clampedF <= 0.01f || clampedF >= 0.99f) return@forEach
        val mx = trackStartPx + computeSegmentedTrackerX(
            widthPx = trackSpanPx,
            gapPx = gapPx,
            barHPx = activeBarPx,
            weights = weights,
            total = total,
            progress = clampedF,
        )
        val reached = clampedProg >= clampedF
        drawCircle(color = cardSurface, radius = 3.dp.toPx(), center = Offset(mx, cy))
        drawCircle(
            color = if (reached) primary else trackBg,
            radius = 1.9.dp.toPx(),
            center = Offset(mx, cy),
        )
    }
}

@Composable
private fun Android16ProgressEndNode(
    reached: Boolean,
    primary: Color,
    cardSurface: Color,
    darkTheme: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (reached) {
            Box(
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .background(cardSurface)
                    .padding(1.2.dp)
                    .clip(CircleShape)
                    .background(primary),
                contentAlignment = Alignment.Center,
            ) {
                Symbol(
                    symbol = MiuixIcons.Symbol.Ok,
                    contentDescription = null,
                    modifier = Modifier.size(8.dp),
                    weight = 620f,
                    tint = contentColorOn(primary),
                )
            }
        } else {
            val neutralRing = if (darkTheme) Color(0xFF686E7A) else Color(0xFF9AA1AE)
            Canvas(modifier = Modifier.size(size)) {
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val r = this.size.minDimension * 0.40f
                drawCircle(color = cardSurface, radius = r, center = center)
                drawCircle(color = neutralRing, radius = r, center = center, style = Stroke(width = 1.3.dp.toPx()))
                drawCircle(color = neutralRing, radius = 1.5.dp.toPx(), center = center)
            }
        }
    }
}

@Composable
private fun Android16ProgressTrackerDisc(
    kind: NotificationBadgeKind,
    glyphMotion: IslandGlyphMotion?,
    primary: Color,
    cardSurface: Color,
    size: Dp,
    offsetXPx: Int,
) {
    val discInk = contentColorOn(primary)
    Box(
        modifier = Modifier
            .offset { IntOffset(offsetXPx, 0) }
            .size(size)
            .clip(CircleShape)
            .background(cardSurface)
            .padding(2.dp)
            .clip(CircleShape)
            .background(primary),
        contentAlignment = Alignment.Center,
    ) {
        if (glyphMotion != null) {
            Icon(
                painter = painterResource(glyphMotion.vectorRes),
                contentDescription = null,
                modifier = Modifier.size(11.dp),
                tint = discInk,
            )
        } else {
            OpticallyAlignedNotificationSymbol(
                kind = kind,
                slot = NotificationIconSlot.LIVE_PROGRESS_TRACKER,
                containerSize = size * 0.82f,
                tint = discInk,
            )
        }
    }
}

@Composable
private fun Android16ActionRow(
    actions: List<Pair<String, Boolean>>,
    accentColor: Color,
    palette: Android16ShadePalette,
) {
    val actionInk = NotificationBadgeIcons.liveAccentOn(accentColor, palette.cardSurface, minimumContrast = 4.5f)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        actions.forEach { (label, highlighted) ->
            Text(
                text = label,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (highlighted || actions.size == 1) actionInk else palette.onCardSecondary,
                maxLines = 1,
                modifier = Modifier.padding(vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun NotificationActionPillRow(
    actions: List<Pair<String, Boolean>>,
    accentColor: Color,
    darkTheme: Boolean,
    leadingOpenIcon: Boolean = false,
) {
    val secondaryBg = if (darkTheme) Color.White.copy(alpha = 0.08f) else accentColor.copy(alpha = 0.10f)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        actions.forEach { (label, highlighted) ->
            val bg = if (highlighted) accentColor else secondaryBg
            val contentColor = if (highlighted) contentColorOn(accentColor) else accentColor
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .padding(
                        start = if (highlighted && leadingOpenIcon) 9.dp else 12.dp,
                        end = 12.dp,
                        top = 5.dp,
                        bottom = 5.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (highlighted && leadingOpenIcon) {
                    Symbol(
                        symbol = MiuixIcons.Symbol.Next,
                        contentDescription = null,
                        modifier = Modifier.size(12.dp),
                        weight = 520f,
                        tint = contentColor,
                    )
                }
                Text(
                    text = label,
                    style = moduleFootnoteTextStyle(),
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun contentColorOn(background: Color): Color =
    Color(NotificationBadgeIcons.contentOn(background.toArgb()))

// The tracker travels between its two center positions, leaving the end icon visible at 100%.
internal fun liveProgressTrackSpanPx(
    widthPx: Float,
    trackerSizePx: Float,
    endNodeSizePx: Float,
    gapPx: Float,
): Float = (widthPx - trackerSizePx - endNodeSizePx - gapPx).coerceAtLeast(0f)

internal fun computeSegmentedTrackerX(
    widthPx: Float,
    gapPx: Float,
    barHPx: Float,
    weights: List<Float>,
    total: Float,
    progress: Float,
): Float {
    val availW = (widthPx - gapPx * (weights.size - 1)).coerceAtLeast(0f)
    val currentVal = progress * total
    var curX = 0f
    var acc = 0f
    var trackerX = 0f
    weights.forEach { w ->
        val segW = availW * (w / total)
        val segEnd = acc + w
        if (currentVal >= segEnd) {
            trackerX = curX + segW
        } else if (currentVal > acc) {
            val frac = (currentVal - acc) / w
            trackerX = curX + (segW * frac).coerceAtLeast(barHPx).coerceAtMost(segW)
        }
        curX += segW + gapPx
        acc += w
    }
    return trackerX.coerceAtMost(widthPx)
}

@Composable
private fun StandardScenePreview(
    spec: PreviewCardSpec,
    darkTheme: Boolean,
    note: String? = null,
) {
    val cardBg = if (darkTheme) Color(0xFF1D222E) else moduleCardColor()
    val cardBorder = if (darkTheme) Color.White.copy(alpha = 0.08f) else Color(0xFFE3E8F2)
    val trackColor = if (darkTheme) Color(0xFF2D3547) else moduleSecondaryContainerColor()
    val semanticColor = spec.accentHex.takeIf { it.isNotBlank() }?.let {
        Color(LiveNotificationRenderer.resolveSemanticAccentColor(it, darkTheme))
    }
    val statusColor = LiveNotificationRenderer.taskResultStatusColor(spec.taskResult, darkTheme)
    val targetFillColor = when {
        statusColor != null -> Color(statusColor)
        semanticColor != null -> semanticColor
        spec.isSuccess -> Color(LiveNotificationRenderer.resolveSemanticAccentColor(IslandStatusCopy.HEX_SUCCESS, darkTheme))
        spec.isCyanAccent -> Color(LiveNotificationRenderer.resolveSemanticAccentColor(IslandStatusCopy.HEX_BOOKSHELF, darkTheme))
        else -> Color(NotificationBadgeIcons.adaptiveAccent(moduleAccentColor().toArgb(), darkTheme))
    }
    val fillColor by animateColorAsState(targetFillColor, tween(300), label = "standardAccent")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleSurface(cardBg, 18.dp)
            .squircleBorder(width = 0.8.dp, color = cardBorder, cornerRadius = 18.dp)
            .padding(13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_notification_reamicrofix),
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = fillColor,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${stringResource(R.string.module_name)} · ${spec.subText} · ${stringResource(R.string.notification_preview_time_now)}",
                        style = moduleFootnoteTextStyle(),
                        color = moduleSecondaryTextColor(),
                    )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = spec.title,
                    style = moduleBodyTextStyle(),
                    fontWeight = FontWeight.SemiBold,
                    color = moduleOnSurfaceColor(),
                )
                Spacer(Modifier.height(3.dp))
                if (spec.rewardItemsJson.isNotBlank()) {
                    ColoredLootPreviewText(spec, darkTheme)
                } else {
                    Text(
                        text = spec.body,
                        style = moduleFootnoteTextStyle(),
                        color = moduleSecondaryTextColor(),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            PreviewSemanticBadge(
                kind = spec.badgeKind,
                slot = NotificationIconSlot.STANDARD_LARGE_BADGE,
                accentColor = fillColor,
                cardSurface = cardBg,
                darkTheme = darkTheme,
                badgeSize = 36.dp,
                glyphMotion = spec.glyphMotion,
            )
        }
        if (!spec.pipelineLine.isNullOrBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = spec.pipelineLine,
                style = moduleFootnoteTextStyle(),
                color = moduleSecondaryTextColor().copy(alpha = 0.85f),
            )
        }
        spec.standardProgress?.let { progress ->
            Spacer(Modifier.height(9.dp))
            if (spec.isProgressIndeterminate) {
                ModuleLinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp), fillColor, trackColor)
            } else {
                val animatedProgress by animateFloatAsState(
                    targetValue = progress,
                    animationSpec = spring(dampingRatio = 0.88f, stiffness = 210f),
                    label = "standardLinearProgress",
                )
                Box(
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50)).background(trackColor),
                ) {
                    Box(Modifier.fillMaxWidth(animatedProgress).height(4.dp).background(fillColor, RoundedCornerShape(50)))
                }
            }
        }
        if (spec.actions.isNotEmpty()) {
            Spacer(Modifier.height(9.dp))
            NotificationActionPillRow(
                actions = spec.actions,
                accentColor = fillColor,
                darkTheme = darkTheme,
                leadingOpenIcon = spec.leadingOpenIcon,
            )
        }
        if (!note.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = note,
                style = moduleFootnoteTextStyle(),
                color = moduleSecondaryTextColor(),
            )
        }
    }
}

@Composable
private fun ColoredLootPreviewText(spec: PreviewCardSpec, dark: Boolean) {
    val coloredItems = remember(spec, dark) {
        cloudTaskNotificationText(spec.body, spec.rewardItemsJson, spec.taskType, dark, spec.taskResult).toPreviewAnnotatedString()
    }
    Text(
        text = coloredItems,
        style = moduleFootnoteTextStyle(),
        color = moduleSecondaryTextColor(),
    )
}

private fun CharSequence.toPreviewAnnotatedString(): AnnotatedString {
    val spanned = this as? Spanned ?: return AnnotatedString(toString())
    return buildAnnotatedString {
        append(spanned.toString())
        spanned.getSpans(0, spanned.length, ForegroundColorSpan::class.java).forEach { span ->
            val start = spanned.getSpanStart(span).coerceIn(0, spanned.length)
            val end = spanned.getSpanEnd(span).coerceIn(start, spanned.length)
            if (end > start) {
                addStyle(SpanStyle(color = Color(span.foregroundColor), fontWeight = FontWeight.Medium), start, end)
            }
        }
    }
}
