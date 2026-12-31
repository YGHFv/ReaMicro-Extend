package com.reamicro.fix.ui

import com.reamicro.fix.ui.ModuleLauncherIcons.UI_PREFS

import com.reamicro.fix.R
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import android.content.Context
import androidx.annotation.StringRes
import androidx.annotation.PluralsRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import android.Manifest
import android.app.ActivityManager
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.Image
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults.flingBehavior
import androidx.compose.foundation.pager.PagerDefaults.pageNestedScrollConnection
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reamicro.fix.BuildConfig
import com.reamicro.fix.reload.TaskCancellation
import com.reamicro.fix.cloud.local.CloudTaskLocalRunner
import com.reamicro.fix.cloud.local.CourtyardCare
import com.reamicro.fix.cloud.local.LocalTask
import com.reamicro.fix.cloud.local.LocalTaskAccount
import com.reamicro.fix.cloud.local.LocalTaskBook
import com.reamicro.fix.cloud.local.RECENT_BOOK_COUNT
import com.reamicro.fix.cloud.local.toTaskBooksJson
import com.reamicro.fix.cloud.local.LocalTaskCredentials
import com.reamicro.fix.cloud.local.localTaskAccount
import com.reamicro.fix.cloud.local.AutoReadDuration
import com.reamicro.fix.cloud.local.AutoReadGoal
import com.reamicro.fix.cloud.local.LocalTaskRecord
import com.reamicro.fix.cloud.local.LocalTaskRunner
import com.reamicro.fix.cloud.local.LocalTaskStore
import com.reamicro.fix.cloud.local.MerchantTransport
import com.reamicro.fix.cloud.local.mapLocalTasks
import com.reamicro.fix.cloud.local.localTaskRecordFromJson
import com.reamicro.fix.cloud.local.localTaskRuntimeState
import com.reamicro.fix.cloud.local.nextLocalTaskAt
import com.reamicro.fix.cloud.root.RootModuleStatus
import com.reamicro.fix.cloud.root.RootTaskBridge
import com.reamicro.fix.hook.LOCAL_AUTOMATION_TASKS
import com.reamicro.fix.hook.CloudAutomationTaskSpec
import com.reamicro.fix.logging.ModuleAndroidLog
import com.reamicro.fix.logging.ModuleLogBuffer
import com.reamicro.fix.logging.ModuleLogEntry
import com.reamicro.fix.notification.CloudTaskNotifications
import com.reamicro.fix.notification.LiveNotificationRenderer
import com.reamicro.fix.notification.NotificationDeviceCapabilities
import com.reamicro.fix.notification.NotificationRecord
import com.reamicro.fix.notification.MerchantPreviewResult
import com.reamicro.fix.notification.WishResultPreview
import com.reamicro.fix.notification.NotificationRecordStore
import com.reamicro.fix.notification.NotificationStyle
import com.reamicro.fix.notification.NotificationStyleConfig
import com.reamicro.fix.notification.NotificationStyleStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.layout.Scaffold as CouiScaffold
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu as CouiMenu
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.reamicro.fix.notification.cloudTaskQualityColor
import org.json.JSONArray
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.basic.RefreshState
import top.yukonga.miuix.kmp.basic.rememberPullToRefreshState
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.Recent
import top.yukonga.miuix.kmp.icon.symbol.Tasks
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PagerGestureNestedScrollConnection
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val DangerRed = Color(0xFFD03A2B)

internal sealed interface ModuleRoute : NavKey {
    data object Main : ModuleRoute
    data object ThemeSettings : ModuleRoute
    data object Personalization : ModuleRoute
    data object Acknowledgements : ModuleRoute
    data class LicenseDocument(val credit: OpenSourceCredit) : ModuleRoute
    data object NotificationSettings : ModuleRoute
    data object NotificationRecords : ModuleRoute
    data object ModuleLogs : ModuleRoute
}

internal class LogExportViewModel : ViewModel() {
    class Request(val entries: List<ModuleLogEntry>?)

    private var pending: Request? = null

    fun begin(entries: List<ModuleLogEntry>?): Boolean {
        if (pending != null) return false
        pending = Request(entries?.toList())
        return true
    }

    fun consume(): Request? = pending.also { pending = null }
}

class ModuleMainActivity : ComponentActivity() {

    private val tab = mutableIntStateOf(TAB_RECORDS)

    private val recordRows = mutableStateOf<List<ModuleRecordRow>>(emptyList())
    private var recordsSelecting by mutableStateOf(false)
    private var selectedRecordKeys by mutableStateOf<Set<String>>(emptySet())
    private var deletingRecordKeys by mutableStateOf<Set<String>>(emptySet())
    private var exitingRecordKeys by mutableStateOf<Set<String>>(emptySet())
    private var recordsDeleteConfirmation by mutableStateOf(false)
    private var recordsDeleting by mutableStateOf(false)
    private var taskDragging by mutableStateOf(false)
    private var taskSortPopupOpen by mutableStateOf(false)
    private var accountFilterPopupOpen by mutableStateOf(false)
    private var taskOrder by mutableStateOf(ModuleTaskOrder())
    private val taskOrderPreferences by lazy { ModuleTaskOrderPreferences(getSharedPreferences(UI_PREFS, MODE_PRIVATE)) }
    private var recordDeletionError by mutableStateOf(false)
    private val taskRows = mutableStateOf<List<TaskRow>>(emptyList())
    private var accounts by mutableStateOf<List<LocalTaskAccount>>(emptyList())
    private var recordsAccount by mutableStateOf<String?>(null)
    private var tasksAccount by mutableStateOf<String?>(null)
    private val accountsUi = ModuleAccountsUi()
    private val nicknameRefreshAttempts = mutableMapOf<String, String>()
    private var nicknameRetryAt = 0L
    private var nicknameRefreshJob: Job? = null
    private fun accountLabel(id: String): String = accounts.firstOrNull { it.id == id }?.label ?: id
    private fun visibleRecords(): List<ModuleRecordRow> = recordRows.value.filter { recordsAccount == null || it.accountId == recordsAccount }
    private val importCredentialFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importAccounts {
            contentResolver.openInputStream(uri)?.use { input ->
                LocalTaskCredentials.read(input)
            } ?: error(uiText(R.string.accounts_file_unavailable))
        }
    }
    private val overviewText = mutableStateOf("")
    private val hideRecentTask = mutableStateOf(false)

    private val hideLauncherIcon = mutableStateOf(false)

    private val launcherIconStyle = mutableStateOf(ModuleIconStyle.DEFAULT)

    private val launcherIconIssue = mutableStateOf<LauncherIconIssue?>(null)
    private var launcherIconWriteJob: Job? = null
    private val launcherIconReturn = LauncherIconReturnToHome()
    private var launcherIconHomeRequest by mutableStateOf<LauncherIconReturnToHome.Request?>(null)

    private val launcherIcons by lazy { ModuleLauncherIcons.writer(applicationContext) }

    private val appLanguage = mutableIntStateOf(0)
    private val languageContext = mutableStateOf<Context?>(null)
    private val uiContext: Context get() = languageContext.value ?: this

    private fun uiText(@StringRes id: Int, vararg args: Any): String =
        if (args.isEmpty()) uiContext.getString(id) else uiContext.getString(id, *args)
    private fun uiQuantity(@PluralsRes id: Int, count: Int): String =
        uiContext.resources.getQuantityString(id, count, count)
    private val notificationSummary = mutableStateOf("")
    private val logSummary = mutableStateOf("")
    private val notificationRecords = mutableStateOf<List<NotificationRecord>>(emptyList())
    private val moduleLogs = mutableStateOf<List<ModuleLogEntry>>(emptyList())
    private val moduleLogPath = mutableStateOf<String?>(null)
    private val rootUi = mutableStateOf<RootModuleStatus?>(null)
    private val suPathDialog = mutableStateOf<TextFieldState?>(null)
    private val rootConfirmation = mutableStateOf<RootEnhancementAction?>(null)
    private val rootModuleDialog = mutableStateOf(false)
    private val rootBusy = mutableStateOf(false)
    private val taskMutations = mutableStateOf<Set<Pair<String, String>>>(emptySet())
    private val rootChecking = mutableStateOf(false)
    private val rootSyncing = mutableStateOf(false)
    private val rootSyncedAt = mutableStateOf(0L)
    private val rootSyncError = mutableStateOf("")
    private val rootEnhancementEnabled = mutableStateOf(false)
    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationCapabilities = NotificationStyleStore.inspectCapabilities(applicationContext)
        toast(uiText(if (granted) R.string.toast_notification_granted else R.string.permission_notification_denied))
        refresh()
    }
    private val logExport by viewModels<LogExportViewModel>()
    private val exportLogsLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val request = logExport.consume()
        if (uri == null) return@registerForActivityResult
        if (request == null) {
            toast(uiText(R.string.toast_logs_export_failed))
            return@registerForActivityResult
        }
        writeExportedLogs(uri, request.entries)
    }

    private val aboutEffectResumed = mutableStateOf(false)
    private var themeConfig by mutableStateOf(ModuleThemeConfig())
    private var notificationStyleConfig by mutableStateOf(NotificationStyleConfig())
    private var notificationCapabilities by mutableStateOf(
        NotificationDeviceCapabilities(
            sdkInt = Build.VERSION.SDK_INT,
            focusProtocolVersion = 0,
            notificationsEnabled = false,
            promotedNotificationsAllowed = false,
        ),
    )
    private val themePreferences by lazy { ModuleThemePreferences(getSharedPreferences(UI_PREFS, MODE_PRIVATE)) }
    private var appliedThemeSurface: Int? = null

    private val swipeBack = mutableStateOf(true)

    private var predictiveBack by mutableStateOf(false)

    private val textDialog = mutableStateOf<TextDialogUi?>(null)
    private val editorDialog = mutableStateOf<TaskEditor?>(null)
    private var pendingEditorState: Bundle? = null

    private val recordsNavigationRequest = mutableIntStateOf(0)
    private val homeNavigationRequest = mutableIntStateOf(0)
    private var openNotificationRecords = false

    private val splashExit = ModuleSplashExit(this)
    private val uiRefreshLifetime = SupervisorJob()
    private val uiRefreshScope = CoroutineScope(uiRefreshLifetime + Dispatchers.Main.immediate)
    private val uiRefresh by lazy {
        ModuleUiRefresh(
            scope = uiRefreshScope,
            read = {
                val context = uiContext
                withContext(Dispatchers.IO) { readUiData(context) }
            },
            apply = ::applyUiData,
            onError = { ModuleAndroidLog.error(LOG_TAG, "Failed to refresh local task UI", it) },
        )
    }

    override fun onDestroy() {
        uiRefreshLifetime.cancel()
        splashExit.dispose()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {

        if (savedInstanceState == null) splashExit.install()
        setTheme(com.reamicro.fix.R.style.ModuleTheme)
        super.onCreate(savedInstanceState)
        if (relaunchLegacyLauncherTask()) return
        ModuleLogBuffer.attach(this)
        tab.intValue = savedInstanceState?.getInt(STATE_TAB, TAB_RECORDS) ?: TAB_RECORDS
        recordsAccount = savedInstanceState?.getString(STATE_RECORD_ACCOUNT)
        tasksAccount = savedInstanceState?.getString(STATE_TASK_ACCOUNT)
        themeConfig = themePreferences.read()
        notificationStyleConfig = NotificationStyleStore.read(applicationContext)
        notificationCapabilities = NotificationStyleStore.inspectCapabilities(applicationContext)
        taskOrder = taskOrderPreferences.read()
        pendingEditorState = savedInstanceState?.getBundle(STATE_TASK_EDITOR)
        recordsSelecting = savedInstanceState?.getBoolean(STATE_RECORD_SELECTION, false) ?: false
        selectedRecordKeys = savedInstanceState?.getStringArrayList(STATE_SELECTED_RECORDS)?.toSet().orEmpty()
        syncApplicationNightMode(themeConfig.nightMode)

        predictiveBack = readPredictiveBack(getSharedPreferences(UI_PREFS, MODE_PRIVATE).all)
        hideRecentTask.value = hideRecentTaskEnabled()
        swipeBack.value = uiPrefBoolean(KEY_SWIPE_BACK, true)

        val savedIcon = ModuleLauncherIcons.readChoice(applicationContext)
        launcherIconStyle.value = ModuleIconStyle.fromKey(savedIcon.key)
        hideLauncherIcon.value = savedIcon.hidden
        val restoredIcon = launcherIcons.restore()
        launcherIconWriteJob = uiRefreshScope.launch {
            restoredIcon.await()?.let { applyLauncherIconResult(it) }
        }
        updateLanguageContext()
        window?.setBackgroundDrawable(ColorDrawable(windowThemeSurface()))
        ModuleAndroidLog.legacy(LOG_TAG, "module main ui opened")

        consumeNavigationIntent(intent)
        setContent {
            val localizedContext = uiContext
            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalResources provides localizedContext.resources,
                LocalLayoutDirection provides if (localizedContext.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL)
                    LayoutDirection.Rtl else LayoutDirection.Ltr,
                LocalConfiguration provides Configuration(localizedContext.resources.configuration),
                LocalModulePredictiveBack provides predictiveBack,
            ) {
                val dark = themeConfig.isDark(isNightMode())
                ImmersiveSystemBars(dark)
                SystemBarAppearance(dark)
                ModuleAppTheme(config = themeConfig, dark = dark) {
                    ThemeWindowSurface()
                    if (themeConfig.useCouiStyle) {
                        ProvideCouiMenuBackdrop(isolateContent = false) { bodyModifier ->
                            ModulePredictiveBackScope(animated = predictiveBack) {
                                ModuleApp(couiBodyModifier = bodyModifier)
                            }
                        }
                    } else {
                        ModulePredictiveBackScope(animated = predictiveBack) {
                            ModuleApp()
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ThemeWindowSurface() {
        val color = modulePageBackgroundColor().toArgb()
        SideEffect {
            if (appliedThemeSurface != color) {
                appliedThemeSurface = color
                window.setBackgroundDrawable(ColorDrawable(color))
            }
        }
    }

    private fun windowThemeSurface(): Int = appliedThemeSurface
        ?: if (themeConfig.isDark(isNightMode())) DARK_WINDOW_BG else LIGHT_WINDOW_BG

    @Composable
    private fun ImmersiveSystemBars(dark: Boolean) {
        DisposableEffect(dark) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ) { dark },
                navigationBarStyle = SystemBarStyle.auto(
                    android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                ) { dark },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
            onDispose { }
        }
    }

    private fun consumeNavigationIntent(incoming: Intent?) {
        when (incoming?.action) {
            CloudTaskNotifications.ACTION_OPEN_RECORDS -> {
                recordsAccount = incoming.getStringExtra(CloudTaskNotifications.EXTRA_ACCOUNT_ID)?.takeIf { it.isNotBlank() }
                tab.intValue = TAB_RECORDS
                recordsNavigationRequest.intValue++
            }
            LiveNotificationRenderer.ACTION_OPEN_MODULE, CloudTaskNotifications.ACTION_OPEN_NOTIFICATION_RECORDS -> {
                openNotificationRecords = incoming.action == CloudTaskNotifications.ACTION_OPEN_NOTIFICATION_RECORDS
                homeNavigationRequest.intValue++
            }
            else -> return
        }
        pendingEditorState = null
        textDialog.value = null
        editorDialog.value = null
        accountsUi.close()
        exitRecordSelection()
        incoming.action = Intent.ACTION_MAIN
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeNavigationIntent(intent)
        setTaskExcludedFromRecents(hideRecentTaskEnabled())
        if (!isFinishing && !isDestroyed) {
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        if (nicknameRefreshJob?.isActive != true && SystemClock.elapsedRealtime() >= nicknameRetryAt) {
            nicknameRefreshAttempts.clear()
            nicknameRetryAt = SystemClock.elapsedRealtime() + CloudTaskLocalRunner.TASK_RETRY_INTERVAL_MS
        }
        aboutEffectResumed.value = true
        notificationStyleConfig = NotificationStyleStore.read(applicationContext)
        notificationCapabilities = NotificationStyleStore.inspectCapabilities(applicationContext)

        rootUi.value = RootTaskBridge.lastInspection

        setTaskExcludedFromRecents(hideRecentTaskEnabled())
        registerRecordObservers()
        showPendingNotificationPermission()
        runBg(work = { LocalTaskRunner.retryNotifications(applicationContext) }, then = { refresh() })
        RootTaskBridge.requestSync(applicationContext) { recordRefreshHandler.post { refresh() } }
        refresh()
    }

    override fun onPause() {
        cancelLauncherIconReturn()
        aboutEffectResumed.value = false
        unregisterRecordObservers()
        uiRefresh.cancelPending()
        super.onPause()
    }
    override fun onUserLeaveHint() {
        if (hideRecentTask.value) setTaskExcludedFromRecents(true)
        super.onUserLeaveHint()
    }

    override fun onStop() {
        if (!isChangingConfigurations && hideRecentTask.value) setTaskExcludedFromRecents(true)
        super.onStop()
    }

    private val recordRefreshHandler = Handler(Looper.getMainLooper())
    private var observingRecords = false
    private val refreshRecords = Runnable {
        if (observingRecords && !isFinishing && !isDestroyed) {
            showPendingNotificationPermission()
            refresh()
        }
    }
    private val recordPrefsListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            if (observingRecords) {
                recordRefreshHandler.removeCallbacks(refreshRecords)
                recordRefreshHandler.post(refreshRecords)
            }
        }

    private fun registerRecordObservers() {
        if (observingRecords) return
        observingRecords = true
        getSharedPreferences(LocalTaskStore.PREFS_NAME, MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(recordPrefsListener)
        getSharedPreferences(NotificationRecordStore.PREFS_NAME, MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(recordPrefsListener)
        getSharedPreferences(com.reamicro.fix.notification.ModuleNotificationPermission.PREFS_NAME, MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(recordPrefsListener)
    }

    private fun unregisterRecordObservers() {
        observingRecords = false
        getSharedPreferences(LocalTaskStore.PREFS_NAME, MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(recordPrefsListener)
        getSharedPreferences(NotificationRecordStore.PREFS_NAME, MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(recordPrefsListener)
        getSharedPreferences(com.reamicro.fix.notification.ModuleNotificationPermission.PREFS_NAME, MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(recordPrefsListener)
        recordRefreshHandler.removeCallbacks(refreshRecords)
    }

    @Composable
    private fun SystemBarAppearance(dark: Boolean) {
        LaunchedEffect(dark) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                runCatching {

                    val lightMask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                    window.insetsController?.setSystemBarsAppearance(if (dark) 0 else lightMask, lightMask)
                }
            }
        }
    }

    private fun isNightMode(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun refresh() {
        if (observingRecords && !isFinishing && !isDestroyed) uiRefresh.request()
    }

    private fun readUiData(context: Context): UiData {
        val store = LocalTaskStore { applicationContext }
        // Read each account once. Its task state and records then come from the same
        // preference snapshot instead of reparsing its full history for every task.
        val accounts = store.snapshotPayload(recordLimit = LocalTaskStore.MAX_RECORDS).getJSONObject("accounts")
        val accountIds = accounts.keys().asSequence().toList()
        val taskAccounts = accountIds.map { localTaskAccount(it, accounts.getJSONObject(it)) }
        val accountRecords = accountIds.associateWith { accountId ->
            val records = accounts.getJSONObject(accountId).optJSONArray("records") ?: JSONArray()
            (0 until records.length()).mapNotNull { index ->
                records.optJSONObject(index)?.let(::localTaskRecordFromJson)
            }.sortedByDescending { it.at }
        }
        val recordsList = accountIds
            .flatMap { accountId -> accountRecords.getValue(accountId).map { accountId to it } }
            .sortedByDescending { (_, record) -> record.at }
        val now = System.currentTimeMillis()
        val rows = taskAccounts.flatMap { account ->
            val accountId = account.id
            val rawAccount = accounts.getJSONObject(accountId)
            val tasks = rawAccount.getJSONObject("tasks")
            val checkin = tasks.optJSONObject("yeshe_checkin") ?: JSONObject()
            rawAccount.mapLocalTasks { task, rawTask ->
                val state = localTaskRuntimeState(rawTask)
                val spec = specOf(task.taskType)
                val effectiveNext = nextLocalTaskAt(task, state, checkin, now) ?: 0L
                TaskRow(
                    accountId, task, spec,
                    moduleTaskSubtitle(context, task, spec, state, accountRecords.getValue(accountId), effectiveNext),
                    effectiveNext,
                )
            }
        }
        val rootEnabled = RootTaskBridge.isEnabled(applicationContext)
        val next = rows.asSequence()
            .filter { it.task.enabled && it.effectiveNextRunAt > now }.minOfOrNull { it.effectiveNextRunAt }
            ?.let { SimpleDateFormat("MM-dd HH:mm", context.resources.configuration.locales[0]).format(Date(it)) }
            ?: context.getString(R.string.common_none)
        val overview = context.getString(R.string.task_overview_body, accountIds.size, rows.count { it.task.enabled }, next) +
            if (!rootEnabled) "\n" + context.getString(R.string.root_manual_only) else ""
        val notifications = NotificationRecordStore { context }.list()
        val notificationText = if (notifications.isEmpty()) {
            context.getString(R.string.notification_empty_summary)
        } else {
            val delivered = notifications.count { it.delivered }
            context.getString(R.string.notification_summary, notifications.size, delivered, notifications.size - delivered)
        }
        val logs = ModuleLogBuffer.snapshot()
        val path = ModuleLogBuffer.filePath()
        val logText = if (logs.isEmpty()) {
            context.getString(R.string.logs_empty_summary)
        } else {
            context.getString(R.string.log_summary, logs.size)
        }
        return UiData(
            recordsList,
            rows, taskAccounts.sortedBy { it.id.toLongOrNull() },
            rootEnabled, overview, notificationText, logText,
            notifications, logs, path,
        )
    }

    private fun readTaskRow(store: LocalTaskStore, accountId: String, taskType: String): TaskRow {
        val task = checkNotNull(store.get(accountId, taskType)) { "任务不存在，请刷新后重试" }
        val spec = specOf(taskType)
        val state = store.runtimeState(accountId, taskType)
        val effectiveNext = nextLocalTaskAt(
            task, state,
            store.runtimeState(accountId, "yeshe_checkin"), System.currentTimeMillis(),
        ) ?: 0L
        return TaskRow(
            accountId, task, spec,
            moduleTaskSubtitle(uiContext, task, spec, state, store.records(accountId), effectiveNext),
            effectiveNext,
        )
    }

    private fun applySavedTask(row: TaskRow) {
        taskRows.value = taskRows.value.map {
            if (it.accountId == row.accountId && it.task.taskType == row.task.taskType) row else it
        }
        refresh()
        // LocalTaskStore already queues the configuration change. Its confirmed
        // Root snapshot will notify the preference observer when state changes.
    }

    private fun applyUiData(data: UiData) {
        // Keep the displayed multiset frozen through persistence and exit, including identical
        // records whose occurrence keys will be renumbered after one duplicate is removed.
        if (!recordsDeleting) {
            recordRows.value = moduleRecordRows(data.records)
            selectedRecordKeys = selectedRecordKeys.intersect(recordRows.value.mapTo(mutableSetOf()) { it.key })
        }
        taskRows.value = data.tasks
        accounts = data.accounts
        val ids = accounts.mapTo(mutableSetOf()) { it.id }
        if (recordsAccount != null && recordsAccount !in ids) {
            exitRecordSelection()
            recordsAccount = null
        }
        if (tasksAccount != null && tasksAccount !in ids) tasksAccount = null
        rootEnhancementEnabled.value = data.rootEnabled
        overviewText.value = data.overview
        notificationSummary.value = data.notifications
        logSummary.value = data.logs
        notificationRecords.value = data.notificationRecords
        moduleLogs.value = data.moduleLogs
        moduleLogPath.value = data.logFilePath
        restoreTaskEditor(data.tasks)
        refreshAccountNicknames()
    }

    private fun refreshAccountNicknames() {
        if (!observingRecords || nicknameRefreshJob?.isActive == true) return
        fun pendingAccounts() = accounts.filter { it.needsNicknameRefresh(nicknameRefreshAttempts[it.id]) }
        val initial = pendingAccounts()
        if (initial.isEmpty()) return
        nicknameRefreshJob = uiRefreshScope.launch {
            val store = LocalTaskStore { applicationContext }
            var batch = initial
            while (batch.isNotEmpty()) {
                for (account in batch) {
                    if (!observingRecords) return@launch
                    nicknameRefreshAttempts[account.id] = account.generation
                    withContext(Dispatchers.IO) {
                        runCatching { store.refreshAccountNickname(account.id, account.generation) }
                    }
                }
                batch = pendingAccounts()
            }
        }
    }

    @Composable
    private fun ModuleApp(couiBodyModifier: Modifier = Modifier) {
        val tabTitles = TAB_TITLE_RES.map { stringResource(it) }
        val backStack = remember { navBackStackOf(ModuleRoute.Main) }
        val currentRoute = backStack.lastOrNull() ?: ModuleRoute.Main
        LaunchedEffect(currentRoute) {
            if (currentRoute != ModuleRoute.Personalization) cancelLauncherIconReturn()
        }
        val isMainRoute = currentRoute == ModuleRoute.Main
        val pagerState = rememberPagerState(initialPage = tab.intValue, pageCount = { TAB_TITLE_RES.size })
        val scope = rememberCoroutineScope()
        val coui = themeConfig.useCouiStyle
        val settings = themeConfig.active
        val pagerMode = settings.pagerMode
        val interceptPager = pagerMode == PagerInterceptionMode.CrossAxis

        val overlayOpen = hasOpenOverlay()
        LaunchedEffect(overlayOpen, aboutEffectResumed.value) {
            if (!overlayOpen && aboutEffectResumed.value) showPendingNotificationPermission()
        }
        val userScrollEnabled = themeConfig.effectivePageUserScroll && isMainRoute && !overlayOpen && !taskDragging && !taskSortPopupOpen && !accountFilterPopupOpen && !recordsSelecting && !recordsDeleting
        BackHandler(enabled = isMainRoute && recordsSelecting && !overlayOpen && !recordsDeleting) { exitRecordSelection() }
        LaunchedEffect(pagerState.settledPage) {
            tab.intValue = pagerState.settledPage
        }
        BackHandler(enabled = overlayOpen) { dismissTopOverlay() }
        LaunchedEffect(pagerState.settledPage) {
            if (pagerState.settledPage != TAB_RECORDS && !recordsDeleting) exitRecordSelection()
        }

        val scrollBehaviors = List(TAB_TITLE_RES.size) { MiuixScrollBehavior() }
        var pullRefreshing by remember { mutableStateOf(false) }
        val pullState = rememberPullToRefreshState()
        LaunchedEffect(deletingRecordKeys) {
            val deleted = deletingRecordKeys
            if (deleted.isNotEmpty()) {
                delay(140)
                exitingRecordKeys = deleted
                delay(280)
                val remaining = recordRows.value.filterNot { it.key in deleted }
                recordRows.value = remaining
                selectedRecordKeys -= deleted
                deletingRecordKeys = emptySet()
                exitingRecordKeys = emptySet()
                recordsDeleting = false
                if (recordDeletionError) {
                    recordDeletionError = false
                    recordsSelecting = true
                } else exitRecordSelection()
                refresh()
            }
        }
        val blurSupported = remember { isRuntimeShaderSupported() }
        val recordBackdrop = !coui && themeConfig.needsPageBackdrop(blurSupported)
        val surface = modulePageBackgroundColor()
        // Bars sample page bodies; popups sample the current route, outside the popup host.
        val pageBackdrops = List(TAB_TITLE_RES.size) { rememberLayerBackdrop() }
        val routeBackdrop = rememberLayerBackdrop(backgroundColor = surface)
        val aboutState = rememberLazyListState()
        val aboutMotion = com.reamicro.fix.ui.effect.rememberAboutBrandMotion(aboutState)
        val aboutEffectState = remember(routeBackdrop) { com.reamicro.fix.ui.effect.BgEffectState() }
        // Compile the About shader before the pager starts a transition. The page can be retained
        // off-screen, so waiting until its first visible frame made the foreground title briefly
        // fall back to the empty backdrop path.
        com.reamicro.fix.ui.effect.PrepareBgEffect(aboutEffectState, recordBackdrop)
        val recordsState = rememberLazyListState()
        val tasksListState = rememberLazyListState()
        val configListState = rememberLazyListState()
        val bottomBackdrop = rememberLayerBackdrop()
        val visiblePageIndices = remember(pagerState) {
            computedStateOf { pagerState.layoutInfo.visiblePagesInfo.map { it.index }.sorted() }
        }
        val visiblePages = remember(pagerState, visiblePageIndices) {
            {
                // Sampling must follow every movement frame even while the same two pages stay
                // visible. The index list itself stays cached and is shared by all consumers.
                pagerState.currentPageOffsetFraction
                visiblePageIndices.value
            }
        }
        val backdrop = rememberModulePageBackdrops(pageBackdrops, visiblePages)

        var selectedPage by remember { mutableIntStateOf(tab.intValue.coerceIn(0, TAB_TITLE_RES.lastIndex)) }
        var isNavigating by remember { mutableStateOf(false) }
        var navJob by remember { mutableStateOf<Job?>(null) }

        LaunchedEffect(pagerState) {
            snapshotFlow { pagerState.currentPage }.collect { page ->
                if (!isNavigating && selectedPage != page) selectedPage = page
            }
        }
        LaunchedEffect(recordsNavigationRequest.intValue) {
            if (recordsNavigationRequest.intValue > 0) {
                while (backStack.size > 1) backStack.removeLastOrNull()
                navJob?.cancel()
                navJob = null
                isNavigating = false
                selectedPage = TAB_RECORDS
                pagerState.scrollToPage(TAB_RECORDS)
            }
        }
        LaunchedEffect(homeNavigationRequest.intValue) {
            if (homeNavigationRequest.intValue > 0) {
                while (backStack.size > 1) backStack.removeLastOrNull()
                if (openNotificationRecords) backStack.add(ModuleRoute.NotificationRecords)
                openNotificationRecords = false
            }
        }
        val currentPage = selectedPage.coerceIn(0, TAB_TITLE_RES.lastIndex)

        val animateToTab: (Int) -> Unit = { index ->
            if (index != selectedPage && !taskDragging && !recordsDeleting && !overlayOpen) {
                navJob?.cancel()
                selectedPage = index
                isNavigating = true
                navJob = scope.launch {
                    val myJob = coroutineContext.job
                    try {
                        pagerState.springAnimateToPage(index)
                    } finally {
                        if (navJob == myJob) {
                            isNavigating = false
                            if (pagerState.currentPage != index) selectedPage = pagerState.currentPage
                        }
                    }
                }
            }
        }
        val scene = if (themeConfig.effectiveShowNavigation && isMainRoute) {
            rememberCombinedBackdrop(routeBackdrop, bottomBackdrop)
        } else routeBackdrop
        val systemCornerRadius = rememberNavSystemCornerRadius()
        val navCornerRadius = if (isInMultiWindowMode) 0.dp else systemCornerRadius
        val couiTransition = if (coui) themeConfig.coui.transitionStyle else null
        val aosp = if (coui) couiTransition == CouiTransitionStyle.Aosp else settings.transitionStyle == ModuleTransitionStyle.Aosp
        val transition = when (couiTransition) {
            CouiTransitionStyle.ChatGpt -> CouiChatGptTransition
            CouiTransitionStyle.Aosp -> {
                val radius = with(LocalDensity.current) { navCornerRadius.toPx() }
                remember(radius) { couiAospTransition(radius) }
            }
            null -> when (settings.transitionStyle) {
                ModuleTransitionStyle.Miuix -> NavTransitions.MiuixDefault
                ModuleTransitionStyle.Aosp -> ModuleAospBackTransition
                ModuleTransitionStyle.Expansion -> NavTransitions.Expansion
            }
        }
        val swipeBackDirection = if (swipeBack.value) {
            if (LocalLayoutDirection.current == LayoutDirection.Rtl) NavSwipeDirection.RightToLeft
            else NavSwipeDirection.LeftToRight
        } else NavSwipeDirection.None
        val couiOutlinedIcons = if (coui) listOf(
            CouiIcons.Outlined.CloudData,
            ImageVector.vectorResource(R.drawable.ic_coui_tasks_outlined),
            CouiIcons.Outlined.Setting,
            CouiIcons.Outlined.Info,
        ) else emptyList()
        val couiFilledIcons = if (coui) listOf(
            CouiIcons.Filled.CloudData,
            CouiIcons.Filled.Grid,
            CouiIcons.Filled.Setting,
            CouiIcons.Filled.Info,
        ) else emptyList()
        val mainBottomBar: @Composable () -> Unit = {
            ModuleBottomBarTransition(
                selectionActive = currentPage == TAB_RECORDS && recordsSelecting,
                hasNavigationBar = themeConfig.effectiveShowNavigation,
                canDelete = selectedRecordKeys.isNotEmpty() && !recordsDeleting,
                backdrop = if (recordBackdrop) backdrop else null,
                onDelete = { recordsDeleteConfirmation = true },
            ) { navVisible ->
                if (coui) {
                    Box(modifier = Modifier.fillMaxWidth().moduleBottomNavShowHide(navVisible)) {
                        CouiModuleBottomBar(
                            titles = tabTitles,
                            outlinedIcons = couiOutlinedIcons,
                            filledIcons = couiFilledIcons,
                            selectedIndex = currentPage,
                            onSelect = { if (navVisible) animateToTab(it) },
                        )
                    }
                } else {
                    ModuleBottomBar(
                        titles = tabTitles,
                        icons = TAB_ICONS,
                        selectedIndex = currentPage,
                        onSelect = animateToTab,
                        config = themeConfig,
                        backdrop = backdrop,
                        visible = navVisible,
                    )
                }
            }
        }
        val mainContent: @Composable (PaddingValues) -> Unit = { padding ->
            val pagerFling = flingBehavior(
                state = pagerState,
                snapAnimationSpec = PagerNavigationSpringSpec,
            )
            val pagerModifier = Modifier.modulePagerGestureOverride(
                pagerState = pagerState,
                flingBehavior = pagerFling,
                mode = pagerMode,
                enabled = userScrollEnabled,
                isExcluded = { false },
            )
                .fillMaxSize()
                .background(surface)
                .padding(rememberModuleHorizontalPadding(padding))
            HorizontalPager(
                modifier = pagerModifier,
                state = pagerState,
                beyondViewportPageCount = 1,
                userScrollEnabled = userScrollEnabled && !interceptPager,
                overscrollEffect = null,
                pageNestedScrollConnection = if (interceptPager) {
                    PagerGestureNestedScrollConnection
                } else {
                    pageNestedScrollConnection(pagerState, Orientation.Horizontal)
                },
                flingBehavior = pagerFling,
            ) { page ->
                val pageScroll = scrollBehaviors[page]
                val pageBackdrop = pageBackdrops[page]
                val pageVisible = remember(pagerState, page) {
                    computedStateOf { pagerState.layoutInfo.visiblePagesInfo.any { it.index == page } }
                }
                val pageTitle = if (page == TAB_RECORDS && recordsSelecting) {
                    uiQuantity(R.plurals.records_selected_count, selectedRecordKeys.size)
                } else tabTitles[page]
                val pageListState = when (page) {
                    TAB_TASKS -> tasksListState
                    TAB_RECORDS -> recordsState
                    else -> configListState
                }
                val pageNavIcon: @Composable () -> Unit = {
                    if (page == TAB_RECORDS) {
                        ModuleSelectionActionSwap(
                            selecting = recordsSelecting,
                            label = "recordsSelectionNavIcon",
                        ) { selecting ->
                            if (selecting) {
                                ModuleToolbarAction(
                                    icon = ModuleActionIcon.Close,
                                    description = uiText(R.string.records_selection_exit),
                                    onClick = ::exitRecordSelection,
                                    enabled = !recordsDeleting,
                                )
                            }
                        }
                    }
                }
                val pageActions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                    if (page == TAB_RECORDS) {
                        ModuleSelectionActionSwap(
                            selecting = recordsSelecting,
                            label = "recordsSelectionActions",
                        ) { selecting ->
                            if (selecting) {
                                val visible = visibleRecords()
                                val allSelected = visible.isNotEmpty() && visible.all { it.key in selectedRecordKeys }
                                ModuleToolbarAction(
                                    icon = if (allSelected) ModuleActionIcon.Close else ModuleActionIcon.SelectAll,
                                    description = uiText(
                                        if (allSelected) R.string.records_deselect_all else R.string.records_select_all,
                                    ),
                                    onClick = {
                                        selectedRecordKeys = if (allSelected) emptySet()
                                        else visible.mapTo(linkedSetOf()) { it.key }
                                    },
                                    enabled = !recordsDeleting,
                                )
                            } else {
                                ModuleAccountFilterAction(
                                    accounts = accounts,
                                    selectedAccountId = recordsAccount,
                                    onSelectAccount = { id ->
                                        exitRecordSelection()
                                        recordsAccount = id
                                    },
                                    onManageAccounts = { accountsUi.show(AccountDialog.Manage) },
                                    enabled = !overlayOpen && !taskDragging && !pullRefreshing,
                                    canActivate = page == currentPage && pagerState.settledPage == page &&
                                        !isNavigating && !pagerState.isScrollInProgress &&
                                        !overlayOpen && !taskDragging && !pullRefreshing,
                                    onExpandedChange = { accountFilterPopupOpen = it },
                                )
                            }
                        }
                    } else if (page == TAB_TASKS) {
                        ModuleAccountFilterAction(
                            accounts = accounts,
                            selectedAccountId = tasksAccount,
                            onSelectAccount = { id -> tasksAccount = id },
                            onManageAccounts = { accountsUi.show(AccountDialog.Manage) },
                            enabled = !overlayOpen && !taskDragging && !pullRefreshing,
                            canActivate = page == currentPage && pagerState.settledPage == page &&
                                !isNavigating && !pagerState.isScrollInProgress &&
                                !overlayOpen && !taskDragging && !pullRefreshing,
                            onExpandedChange = { accountFilterPopupOpen = it },
                        )
                        ModuleTaskSortAction(
                            mode = taskOrder.mode,
                            onSelect = ::setTaskSortMode,
                            enabled = taskRows.value.isNotEmpty() &&
                                !overlayOpen && !taskDragging && !pullRefreshing,
                            canActivate = page == currentPage && pagerState.settledPage == TAB_TASKS &&
                                !isNavigating && !pagerState.isScrollInProgress &&
                                !overlayOpen && !taskDragging && !pullRefreshing,
                            onExpandedChange = { taskSortPopupOpen = it },
                        )
                    }
                }
                if (page == TAB_ABOUT && coui) {
                    // Reserve the title's original space as scrollable padding, without a toolbar.
                    val titleHeight = if (themeConfig.coui.topBarStyle == CouiTopBarStyle.Large) {
                        CouiTopAppBarDefaults.expandedHeight
                    } else CouiTopAppBarDefaults.height
                    val insets = CouiTopAppBarDefaults.windowInsets.add(WindowInsets(top = titleHeight))
                    CouiAboutPage(
                        contentPadding = rememberModulePagePadding(insets.asPaddingValues(), padding),
                        listState = aboutState,
                        overscrollEffect = rememberCouiOverscrollEffect(),
                        onOpenAcknowledgements = { backStack.add(ModuleRoute.Acknowledgements) },
                    )
                } else if (page == TAB_ABOUT) {
                    val aboutPlaying by remember(pagerState, isNavigating, blurSupported, recordBackdrop, isMainRoute) {
                        computedStateOf {
                            isMainRoute && recordBackdrop && aboutEffectResumed.value &&
                                pagerState.currentPage == TAB_ABOUT && !isNavigating &&
                                !pagerState.isScrollInProgress && pagerState.settledPage == TAB_ABOUT
                        }
                    }
                    Box(
                        Modifier.fillMaxSize()
                            .then(if (recordBackdrop && pageVisible.value) Modifier.layerBackdrop(pageBackdrop) else Modifier)
                            .background(surface),
                    ) {
                        AboutPage(
                            playing = aboutPlaying,
                            bottomPadding = padding.calculateBottomPadding(),
                            listState = aboutState,
                            motion = aboutMotion,
                            effectState = aboutEffectState,
                            onOpenAcknowledgements = { backStack.add(ModuleRoute.Acknowledgements) },
                        )
                    }
                } else if (coui) {
                    ModulePageScaffold(
                        title = pageTitle,
                        config = themeConfig,
                        bottomPadding = padding,
                        listState = pageListState,
                        navigationIcon = pageNavIcon,
                        actions = pageActions,
                    ) { listPadding, listModifier, overscrollEffect ->
                        Box(modifier = listModifier) {
                            if (page == TAB_TASKS) {
                                PullToRefresh(
                                    isRefreshing = pullRefreshing,
                                    pullToRefreshState = pullState,
                                    onRefresh = {
                                        if (!taskDragging) {
                                            pullRefreshing = true
                                            recomputeSchedule { pullRefreshing = false }
                                        }
                                    },
                                    refreshTexts = listOf(uiText(R.string.refresh_pull), uiText(R.string.refresh_release), uiText(R.string.refresh_running), uiText(R.string.refresh_success)),
                                    contentPadding = listPadding,
                                    topAppBarScrollBehavior = null,
                                ) {
                                    TasksPage(
                                        contentPadding = listPadding,
                                        listState = tasksListState,
                                        scrollBehavior = null,
                                        overscrollEffect = overscrollEffect,
                                        canStartDrag = {
                                            currentPage == TAB_TASKS && pagerState.settledPage == TAB_TASKS &&
                                                !pagerState.isScrollInProgress && !isNavigating && !overlayOpen &&
                                                !pullRefreshing && !taskSortPopupOpen && !accountFilterPopupOpen && !recordsDeleting &&
                                                pullState.refreshState == RefreshState.Idle &&
                                                kotlin.math.abs(pullState.dragOffset) < 0.5f
                                        },
                                    )
                                }
                            } else if (page == TAB_RECORDS) {
                                RecordsPage(
                                    contentPadding = listPadding,
                                    scrollBehavior = null,
                                    overscrollEffect = overscrollEffect,
                                    listState = recordsState,
                                )
                            } else {
                                ConfigPage(
                                    contentPadding = listPadding,
                                    scrollBehavior = null,
                                    overscrollEffect = overscrollEffect,
                                    listState = configListState,
                                    onOpenThemeSettings = { backStack.add(ModuleRoute.ThemeSettings) },
                                    onOpenPersonalization = { backStack.add(ModuleRoute.Personalization) },
                                    onOpenNotificationSettings = {
                                        notificationCapabilities = NotificationStyleStore.inspectCapabilities(applicationContext)
                                        backStack.add(ModuleRoute.NotificationSettings)
                                    },
                                    onOpenNotifications = {
                                        refresh()
                                        backStack.add(ModuleRoute.NotificationRecords)
                                    },
                                    onOpenLogs = {
                                        refresh()
                                        backStack.add(ModuleRoute.ModuleLogs)
                                    },
                                )
                            }
                        }
                    }
                } else {
                    // A local Scaffold owns only page chrome. All popups stay in the global host.
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = Color.Transparent,
                        contentWindowInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal),
                        popupHost = {},
                        topBar = {
                            ModuleTopBar(
                                title = pageTitle,
                                scrollBehavior = pageScroll,
                                isContentScrolled = pageListState.canScrollBackward,
                                config = themeConfig,
                                backdrop = pageBackdrop,
                                navigationIcon = pageNavIcon,
                                actions = pageActions,
                            )
                        },
                    ) { pagePadding ->
                        val listPadding = rememberModulePagePadding(pagePadding, padding)
                        Box(
                            Modifier.fillMaxSize()
                                .then(if (recordBackdrop && pageVisible.value) Modifier.layerBackdrop(pageBackdrop) else Modifier)
                                .background(surface)
                                .padding(rememberModuleHorizontalPadding(pagePadding)),
                        ) {
                            if (page == TAB_TASKS) {
                                PullToRefresh(
                                    isRefreshing = pullRefreshing,
                                    pullToRefreshState = pullState,
                                    onRefresh = {
                                        if (!taskDragging) {
                                            pullRefreshing = true
                                            recomputeSchedule { pullRefreshing = false }
                                        }
                                    },
                                    refreshTexts = listOf(uiText(R.string.refresh_pull), uiText(R.string.refresh_release), uiText(R.string.refresh_running), uiText(R.string.refresh_success)),
                                    contentPadding = pagePadding,
                                    topAppBarScrollBehavior = pageScroll,
                                ) {
                                    TasksPage(
                                        contentPadding = listPadding,
                                        listState = tasksListState,
                                        scrollBehavior = pageScroll,
                                        overscrollEffect = null,
                                        canStartDrag = {
                                            currentPage == TAB_TASKS && pagerState.settledPage == TAB_TASKS &&
                                                !pagerState.isScrollInProgress && !isNavigating && !overlayOpen &&
                                                !pullRefreshing && !taskSortPopupOpen && !accountFilterPopupOpen && !recordsDeleting &&
                                                pullState.refreshState == RefreshState.Idle &&
                                                kotlin.math.abs(pullState.dragOffset) < 0.5f
                                        },
                                    )
                                }
                            } else if (page == TAB_RECORDS) {
                                RecordsPage(
                                    contentPadding = listPadding,
                                    scrollBehavior = pageScroll,
                                    overscrollEffect = null,
                                    listState = recordsState,
                                )
                            } else {
                                ConfigPage(
                                    contentPadding = listPadding,
                                    scrollBehavior = pageScroll,
                                    overscrollEffect = null,
                                    listState = configListState,
                                    onOpenThemeSettings = { backStack.add(ModuleRoute.ThemeSettings) },
                                    onOpenPersonalization = { backStack.add(ModuleRoute.Personalization) },
                                    onOpenNotificationSettings = {
                                        notificationCapabilities = NotificationStyleStore.inspectCapabilities(applicationContext)
                                        backStack.add(ModuleRoute.NotificationSettings)
                                    },
                                    onOpenNotifications = {
                                        refresh()
                                        backStack.add(ModuleRoute.NotificationRecords)
                                    },
                                    onOpenLogs = {
                                        refresh()
                                        backStack.add(ModuleRoute.ModuleLogs)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        val chatGpt = couiTransition == CouiTransitionStyle.ChatGpt
        val couiInsets = if (coui) {
            WindowInsets.navigationBars.union(WindowInsets.captionBar).only(WindowInsetsSides.Bottom)
        } else WindowInsets(0)
        val hostContent: @Composable (PaddingValues) -> Unit = { padding ->
            NavDisplay(
                backStack = backStack,
                modifier = Modifier.fillMaxSize()
                    .then(couiBodyModifier)
                    .then(if (recordBackdrop) Modifier.layerBackdrop(routeBackdrop) else Modifier)
                    .background(surface),
                onBack = {
                    cancelLauncherIconReturn()
                    if (backStack.size > 1) backStack.removeLastOrNull()
                },
                transition = transition,
                effects = NavDisplayEffects(
                    enableCornerClip = themeConfig.effectiveCornerClip,
                    cornerClipRadius = if (aosp && navCornerRadius <= 0.dp) {
                        if (coui) 24.dp else 32.dp
                    } else navCornerRadius,
                    cornerClipMode = if (aosp) NavCornerClipMode.All else NavCornerClipMode.Leading,
                    dimAmount = when {
                        !themeConfig.effectiveDimBehind -> 0f
                        chatGpt -> 0.16f
                        aosp -> if (themeConfig.isDark(isNightMode())) 0.8f else 0.2f
                        else -> 0.5f
                    },
                    blockInputDuringTransition = themeConfig.effectiveBlockInputDuringTransition,
                    backdropColor = surface,
                ),
            ) {
                entry<ModuleRoute.Main> {
                    if (chatGpt) {
                        // Keep the glass bar and its padding on the moving page throughout a back gesture.
                        CouiScaffold(
                            containerColor = surface,
                            windowInsets = couiInsets,
                            bottomBar = mainBottomBar,
                            content = mainContent,
                        )
                    } else {
                        mainContent(padding)
                    }
                }
                entry<ModuleRoute.ThemeSettings>(swipeDismiss = swipeBackDirection) {
                    ThemeSettingsScreen(
                        config = themeConfig,
                        bottomPadding = padding,
                        onChange = ::updateThemeConfig,
                        predictiveBack = predictiveBack,
                        swipeBack = swipeBack.value,
                        onPredictiveBackChange = ::changePredictiveBack,
                        onSwipeBackChange = ::toggleSwipeBack,
                        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                    )
                }
                entry<ModuleRoute.Personalization>(swipeDismiss = swipeBackDirection) {
                    PersonalizationScreen(
                        config = themeConfig,
                        bottomPadding = padding,
                        selectedIcon = launcherIconStyle.value,
                        iconChangeRequest = launcherIconHomeRequest,
                        onIconAnimationFinished = ::onLauncherIconAnimationFinished,
                        hideRecentTask = hideRecentTask.value,
                        hideLauncherIcon = hideLauncherIcon.value,
                        onSelectIcon = ::selectLauncherIcon,
                        onToggleHideRecentTask = ::toggleHideRecentTask,
                        onToggleHideLauncherIcon = ::toggleHideLauncherIcon,
                        onBack = {
                            cancelLauncherIconReturn()
                            if (backStack.size > 1) backStack.removeLastOrNull()
                        },
                    )
                }
                entry<ModuleRoute.Acknowledgements>(swipeDismiss = swipeBackDirection) {
                    AcknowledgementsScreen(
                        config = themeConfig,
                        bottomPadding = padding,
                        onOpenLicense = { credit -> backStack.add(ModuleRoute.LicenseDocument(credit)) },
                        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                    )
                }
                entry<ModuleRoute.LicenseDocument>(swipeDismiss = swipeBackDirection) { route ->
                    LicenseDocumentScreen(
                        credit = route.credit,
                        config = themeConfig,
                        bottomPadding = padding,
                        onOpenUrl = ::openUrl,
                        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                    )
                }
                entry<ModuleRoute.NotificationSettings>(swipeDismiss = swipeBackDirection) {
                    NotificationSettingsScreen(
                        themeConfig = themeConfig,
                        bottomPadding = padding,
                        styleConfig = notificationStyleConfig,
                        capabilities = notificationCapabilities,
                        launcherIconStyle = launcherIconStyle.value,
                        onUpdateStyleConfig = ::updateNotificationStyleConfig,
                        onUnsupportedStyleClick = ::notifyUnsupportedNotificationStyle,
                        onOpenSystemNotificationSettings = { requestNotificationPermission() },
                        onOpenPromotedSettings = ::openPromotedNotificationSettings,
                        onSendProgressPreview = ::sendProgressPreviewNotification,
                        onSendResultPreview = ::sendResultPreviewNotification,
                        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                    )
                }
                entry<ModuleRoute.NotificationRecords>(swipeDismiss = swipeBackDirection) {
                    NotificationRecordsScreen(
                        records = notificationRecords.value,
                        config = themeConfig,
                        bottomPadding = padding,
                        formatTime = ::formatDateTime,
                        onDeleteSelected = ::deleteNotificationRecords,
                        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                    )
                }
                entry<ModuleRoute.ModuleLogs>(swipeDismiss = swipeBackDirection) {
                    ModuleLogsScreen(
                        logs = moduleLogs.value,
                        logFilePath = moduleLogPath.value,
                        config = themeConfig,
                        bottomPadding = padding,
                        formatTime = ::formatDateTime,
                        onExport = ::launchLogExport,
                        onCopy = ::copyModuleLogs,
                        onDeleteSelected = ::deleteModuleLogs,
                        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
                    )
                }
            }
            Dialogs()
            if (swipeBack.value && (textDialog.value != null || editorDialog.value != null)) {
                Box(Modifier.fillMaxSize().swipeBack { dismissTopOverlay() })
            }
        }
        CompositionLocalProvider(LocalModuleSceneBackdrop provides if (recordBackdrop) scene else null) {
            if (chatGpt) {
                hostContent(couiInsets.asPaddingValues())
            } else if (coui) {
                CouiScaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = surface,
                    windowInsets = couiInsets,
                    bottomBar = { if (isMainRoute) mainBottomBar() },
                    content = hostContent,
                )
            } else {
                Scaffold(
                    // The pager pages own their top bars and insets; only the bottom bar is global.
                    contentWindowInsets = WindowInsets.navigationBars.union(WindowInsets.captionBar)
                        .only(WindowInsetsSides.Bottom),
                    bottomBar = {
                        if (isMainRoute) {
                            Box(Modifier.then(if (recordBackdrop) Modifier.layerBackdrop(bottomBackdrop) else Modifier)) {
                                mainBottomBar()
                            }
                        }
                    },
                    content = hostContent,
                )
            }
        }
    }

    @Composable
    private fun RecordsPage(
        contentPadding: PaddingValues,
        scrollBehavior: ScrollBehavior?,
        overscrollEffect: OverscrollEffect? = null,
        listState: LazyListState,
    ) {
        val list = visibleRecords()
        val selectionProgress by rememberSelectionModeProgress(
            selecting = recordsSelecting,
            enterDelayMs = if (themeConfig.effectiveShowNavigation) ModuleSelectionMotion.NAV_HANDOFF_DELAY_MS else 0L,
        )
        LaunchedEffect(recordsAccount, scrollBehavior) {
            listState.scrollToItem(0)
            scrollBehavior?.state?.heightOffset = 0f
            scrollBehavior?.state?.contentOffset = 0f
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(if (scrollBehavior != null) Modifier.modulePageScroll(scrollBehavior) else Modifier),
            overscrollEffect = overscrollEffect,
            contentPadding = contentPadding,
        ) {
            item(key = "account-scope", contentType = "summary") {
                Text(recordsAccount?.let(::accountLabel) ?: uiText(R.string.accounts_all),
                    modifier = Modifier.padding(horizontal = moduleGroupTextHorizontalPadding()),
                    style = moduleFieldHintTextStyle(),
                    color = moduleSecondaryTextColor())
            }
            if (list.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    SectionCard(
                        title = uiText(R.string.records_empty_title),
                        description = uiText(R.string.records_empty_description),
                    )
                }
                return@LazyColumn
            }
            item(key = "summary", contentType = "summary") {
                Text(
                    uiText(R.string.record_summary, list.size, list.count { it.record.result != "success" }),
                    modifier = Modifier.padding(horizontal = moduleGroupTextHorizontalPadding()),
                    style = moduleFootnoteTextStyle(),
                    color = moduleSecondaryTextColor(),
                )
                Spacer(Modifier.height(2.dp))
            }
            itemsIndexed(
                items = list,

                key = { _, row -> row.key },
                contentType = { _, _ -> "record" },
            ) { index, row ->

                CapturedAnimatedVisibility(
                    visible = row.key !in exitingRecordKeys,
                    modifier = if (recordsDeleting) Modifier else Modifier.animateItem(),
                    exit = fadeOut(tween(220)) + shrinkVertically(tween(260)),
                ) {
                    Column {
                        val day = dayLabel(row.record.at)
                        if (index == 0 || dayLabel(list[index - 1].record.at) != day) {
                            GroupTitle(day)
                        }
                        RecordCard(row, selectionProgress = { selectionProgress })
                    }
                }
            }
        }
    }

    @Composable
    private fun RecordCard(
        row: ModuleRecordRow,
        selectionProgress: () -> Float,
    ) {
        val record = row.record
        val failed = record.result != "success"
        val selected = row.key in selectedRecordKeys
        val deleting = row.key in deletingRecordKeys
        val coui = isModuleCouiStyle()
        val colors = MiuixTheme.colorScheme
        val dangerColor = moduleDangerColor()
        val targetBackground = when {
            deleting -> if (coui) dangerColor.copy(alpha = 0.14f) else colors.errorContainer
            selected -> moduleSelectionRowColor()
            else -> moduleCardColor()
        }
        val background by animateColorAsState(
            targetValue = targetBackground,
            animationSpec = tween(ModuleSelectionMotion.BOTTOM_MENU_FADE_MS),
            label = "recordSelectionSurface",
        )
        val haptic = LocalHapticFeedback.current
        val selectRecord = {
            if (!recordsDeleting) {
                recordsSelecting = true
                selectedRecordKeys = selectedRecordKeys + row.key
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
        ModuleRecordCard(
            title = if (failed) uiText(R.string.record_failed_title, taskTitle(record.taskType), resultLabel(record.result))
            else taskTitle(record.taskType),
            titleColor = when {
                deleting -> if (coui) dangerColor else colors.onErrorContainer
                failed -> if (coui) dangerColor else DangerRed
                else -> moduleOnSurfaceColor()
            },
            containerColor = background,
            enabled = !recordsDeleting,
            modifier = Modifier.semantics {
                this.selected = selected
                if (!recordsSelecting) {
                    customActions = listOf(CustomAccessibilityAction(uiText(R.string.records_selection_enter)) {
                        selectRecord()
                        true
                    })
                }
            },
            trailing = {
                ModuleSelectionTrailingSlot(
                    selecting = recordsSelecting,
                    progress = selectionProgress,
                    checked = selected,
                    enabled = !recordsDeleting,
                    onCheckedChange = { toggleRecordSelection(row.key) },
                    checkboxModifier = Modifier.semantics {
                        contentDescription = "${accountLabel(row.accountId)} ${taskTitle(record.taskType)} ${formatDateTime(record.at)}"
                    },
                ) {
                    if (coui) {
                        CouiText(
                            text = formatClock(record.at),
                            kind = CouiTextKind.ItemSummary,
                            color = moduleSecondaryTextColor(),
                            maxLines = 1,
                        )
                    } else {
                        Text(
                            formatClock(record.at),
                            fontSize = 12.sp,
                            fontWeight = FontWeight(550),
                            color = moduleSecondaryTextColor(),
                        )
                    }
                }
            },
            description = accountLabel(row.accountId) + record.message.takeIf { it.isNotBlank() }?.let { "\n$it" }.orEmpty(),
            onClick = {
                if (!recordsDeleting) {
                    if (recordsSelecting) toggleRecordSelection(row.key)
                    else showRecordDetail(row.accountId, record)
                }
            },
            onLongPress = if (recordsSelecting) null else selectRecord,
        )
    }

    @Composable
    private fun TasksPage(
        contentPadding: PaddingValues, listState: LazyListState,
        scrollBehavior: ScrollBehavior?,
        overscrollEffect: OverscrollEffect? = null,
        canStartDrag: () -> Boolean,
    ) {
        val sourceRows = taskRows.value.filter { tasksAccount == null || it.accountId == tasksAccount }
        LaunchedEffect(tasksAccount, scrollBehavior) {
            listState.scrollToItem(0)
            scrollBehavior?.state?.heightOffset = 0f
            scrollBehavior?.state?.contentOffset = 0f
        }
        val scopedOverview = if (tasksAccount == null) overviewText.value else {
            val now = System.currentTimeMillis()
            val next = sourceRows.filter { it.task.enabled && it.effectiveNextRunAt > now }
                .minOfOrNull { it.effectiveNextRunAt }?.let(::formatTime) ?: uiText(R.string.common_none)
            uiText(R.string.task_overview_body, accounts.count { it.id == tasksAccount }, sourceRows.count { it.task.enabled }, next) +
                if (rootEnhancementEnabled.value) "" else "\n" + uiText(R.string.root_manual_only)
        }
        val rows = remember(sourceRows, taskOrder) {
            val keyed = sourceRows.associateBy { moduleTaskOrderKey(it.accountId, it.task.taskType) }
            orderedModuleTaskKeys(taskOrder, sourceRows.map {
                ModuleTaskOrderEntry(moduleTaskOrderKey(it.accountId, it.task.taskType), it.task.enabled)
            }).map(keyed::getValue)
        }
        val orderedKeys = remember(rows) { rows.map { moduleTaskOrderKey(it.accountId, it.task.taskType) } }
        val haptic = LocalHapticFeedback.current
        var lastSwapTick by remember { mutableLongStateOf(0L) }
        val reorderState = rememberModuleTaskReorderState(
            listState = listState,
            orderedKeys = orderedKeys,
            onMove = { from, target ->
                taskOrder = taskOrder.move(from, target)
                // Fast drags and edge scrolling can swap on consecutive frames; spaced ticks stay
                // distinct instead of blurring into a buzz.
                val now = SystemClock.uptimeMillis()
                if (now - lastSwapTick >= 45L) {
                    lastSwapTick = now
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            },
            onDragStateChange = { active ->
                taskDragging = active
                if (active) {
                    taskSortPopupOpen = false
                    taskOrder = taskOrder.startManual(orderedKeys)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                } else {
                    haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                }
            },
            onDragFinished = ::persistTaskOrder,
            enabled = canStartDrag,
        )
        DisposableEffect(Unit) { onDispose { taskDragging = false; taskSortPopupOpen = false } }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                .taskReorderContainer(reorderState)
                // PullToRefresh already forwards this page's top-bar scroll connection.
                .then(
                    if (scrollBehavior != null) Modifier.modulePageScroll(scrollBehavior, connectNestedScroll = false)
                    else Modifier,
                ),
            overscrollEffect = overscrollEffect,
            contentPadding = contentPadding,
        ) {
            item(key = "overview", contentType = "overview") {
                val showOverviewAction = accounts.isEmpty()
                SectionCard(
                    title = uiText(R.string.task_overview_title),
                    subtitle = tasksAccount?.let(::accountLabel) ?: uiText(R.string.accounts_all),
                    description = scopedOverview,
                    showActionDivider = showOverviewAction,
                    actions = if (showOverviewAction) {
                        {
                            CapsuleButton(
                                ModuleActionIcon.Accounts,
                                uiText(R.string.accounts_import),
                            ) {
                                accountsUi.show(AccountDialog.Import)
                            }
                        }
                    } else null,
                )
            }
            if (rows.isEmpty()) {
                item(key = "empty", contentType = "empty") {
                    SectionCard(
                        title = uiText(R.string.tasks_empty_title),
                        description = uiText(R.string.tasks_empty_description),
                    )
                }
            } else {
                itemsIndexed(rows, key = { _, row -> moduleTaskOrderKey(row.accountId, row.task.taskType) }, contentType = { _, _ -> "task" }) { index, row ->
                    val orderKey = moduleTaskOrderKey(row.accountId, row.task.taskType)
                    val moveUp = uiText(R.string.task_move_up)
                    val moveDown = uiText(R.string.task_move_down)
                    Box(
                        Modifier
                            .taskReorderItem(reorderState, orderKey)
                            .animateItem(
                                placementSpec = if (reorderState.isLifted(orderKey)) null
                                else androidx.compose.animation.core.spring(
                                    stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow,
                                ),
                            )
                            .semantics {
                                customActions = buildList {
                                    if (index > 0) add(CustomAccessibilityAction(moveUp) {
                                        moveTaskForAccessibility(orderedKeys, orderKey, orderedKeys[index - 1])
                                        true
                                    })
                                    if (index < orderedKeys.lastIndex) add(CustomAccessibilityAction(moveDown) {
                                        moveTaskForAccessibility(orderedKeys, orderKey, orderedKeys[index + 1])
                                        true
                                    })
                                }
                            },
                    ) {
                        TaskCard(row, Modifier.moduleTaskShadow { reorderState.lift(orderKey) })
                    }
                }
            }
            item(key = "sync-note", contentType = "note") {
                Text(
                    uiText(R.string.tasks_sync_note),
                    modifier = Modifier.padding(horizontal = moduleGroupTextHorizontalPadding()),
                    style = moduleFootnoteTextStyle(),
                    color = moduleSecondaryTextColor(),
                )
            }
        }
    }

    @Composable
    private fun ConfigPage(
        contentPadding: PaddingValues,
        scrollBehavior: ScrollBehavior?,
        overscrollEffect: OverscrollEffect? = null,
        listState: LazyListState,
        onOpenThemeSettings: () -> Unit,
        onOpenPersonalization: () -> Unit,
        onOpenNotificationSettings: () -> Unit,
        onOpenNotifications: () -> Unit,
        onOpenLogs: () -> Unit,
    ) {
        val couiSupported = remember { isCouiUiSupported() }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(if (scrollBehavior != null) Modifier.modulePageScroll(scrollBehavior) else Modifier),
            overscrollEffect = overscrollEffect,
            contentPadding = contentPadding,
        ) {
            item(key = "interface.title", contentType = "group-title") {
                GroupTitle(stringResource(R.string.section_interface))
            }
            modulePreferenceGroup("interface", listOf("language", "ui-style", "theme", "personalization"), { it },
                destination = { row -> when (row) {
                    "theme" -> ModuleRoute.ThemeSettings
                    "personalization" -> ModuleRoute.Personalization
                    else -> null
                } },
            ) { row ->
                when (row) {
                    "language" -> ModuleDropdownPreference(
                        title = stringResource(R.string.pref_app_language_title),
                        summary = stringResource(R.string.pref_app_language_summary),
                        items = listOf(
                            stringResource(R.string.language_system),
                            stringResource(R.string.language_zh),
                            stringResource(R.string.language_en),
                        ),
                        selectedIndex = appLanguage.intValue.coerceIn(0, 2),
                        onSelectedIndexChange = ::setAppLanguage,
                    )
                    "ui-style" -> ModuleDropdownPreference(
                        title = stringResource(R.string.pref_ui_style_title),
                        summary = if (couiSupported) stringResource(R.string.pref_ui_style_summary)
                            else stringResource(R.string.pref_ui_style_coui_unsupported),
                        items = listOf(
                            stringResource(R.string.ui_style_miuix),
                            stringResource(R.string.ui_style_coui),
                        ),
                        selectedIndex = if (themeConfig.useCouiStyle) 1 else 0,
                        enabled = couiSupported,
                        onSelectedIndexChange = { index ->
                            if (couiSupported) {
                                updateThemeConfig(
                                    themeConfig.copy(
                                        uiStyle = if (index == 1) ModuleUiStyle.Coui else ModuleUiStyle.Miuix,
                                    ),
                                )
                            }
                        },
                    )
                    "theme" -> ModuleArrowPreference(
                        title = stringResource(R.string.pref_theme_title),
                        summary = stringResource(R.string.pref_theme_summary),
                        onClick = onOpenThemeSettings,
                    )
                    "personalization" -> ModuleArrowPreference(
                        title = stringResource(R.string.pref_personalization_entry_title),
                        summary = stringResource(R.string.pref_personalization_entry_summary),
                        onClick = onOpenPersonalization,
                    )
                }
            }
            item(key = "root.title", contentType = "group-title") {
                GroupTitle(uiText(R.string.root_enhancement_title))
            }
            item(key = "root.card", contentType = "root-card") {
                RootEnhancementCard(
                    enabled = rootEnhancementEnabled.value, busy = rootBusy.value, status = rootUi.value,
                    checking = rootChecking.value, syncing = rootSyncing.value,
                    syncedAt = rootSyncedAt.value, syncError = rootSyncError.value,
                    onToggle = { enable -> rootConfirmation.value =
                        if (enable) RootEnhancementAction.ENABLE else RootEnhancementAction.DISABLE },
                    onInspect = ::inspectRoot,
                    onManage = { rootModuleDialog.value = true },
                    onSync = ::syncRootTasks,
                )
            }
            item(key = "notifications-logs.title", contentType = "group-title") {
                GroupTitle(uiText(R.string.section_notifications_logs))
            }
            modulePreferenceGroup(
                "diagnostics",
                listOf("notification-settings", "notifications", "logs"),
                { it },
                destination = { row -> when (row) {
                    "notification-settings" -> ModuleRoute.NotificationSettings
                    "notifications" -> ModuleRoute.NotificationRecords
                    "logs" -> ModuleRoute.ModuleLogs
                    else -> null
                } },
            ) { row ->
                when (row) {
                    "notification-settings" -> NotificationSettingsEntryRow(
                        styleConfig = notificationStyleConfig,
                        capabilities = notificationCapabilities,
                        onClick = onOpenNotificationSettings,
                    )
                    "notifications" -> ModuleArrowPreference(
                        title = uiText(R.string.notification_records_title),
                        summary = notificationSummary.value,
                        onClick = onOpenNotifications,
                    )
                    "logs" -> ModuleArrowPreference(
                        title = uiText(R.string.module_logs_title),
                        summary = logSummary.value,
                        onClick = onOpenLogs,
                    )
                }
            }
        }
    }

    @Composable
    private fun TaskCard(row: TaskRow, modifier: Modifier = Modifier) {
        SectionCard(
            title = taskTitle(row.task.taskType),
            bodyModifier = modifier,
            showActionDivider = true,
            titleColor = if (row.task.enabled) moduleOnSurfaceColor()
            else moduleSecondaryTextColor(),
            description = accountLabel(row.accountId) + "\n" + row.subtitle,
            trailing = {
                ModuleSwitch(
                    checked = row.task.enabled,
                    modifier = Modifier.semantics {
                        contentDescription = uiText(R.string.task_toggle_description, accountLabel(row.accountId), taskTitle(row.task.taskType))
                    },
                    enabled = (row.accountId to row.task.taskType) !in taskMutations.value,
                    onCheckedChange = { enabled -> setTaskEnabled(row.accountId, row.task, enabled) },
                )
            },
        ) {
            CapsuleButton(ModuleActionIcon.Play, uiText(R.string.action_run)) { runSingleTask(row.accountId, row.task) }
            Spacer(Modifier.weight(1f))
            CapsuleButton(ModuleActionIcon.Settings, uiText(R.string.action_configure)) { openTaskEditor(row.accountId, row.task, row.spec) }
        }
    }

    private fun importAccounts(read: () -> String) {
        if (accountsUi.busy) return
        accountsUi.show(AccountDialog.Import)
        accountsUi.busy = true
        runBg(work = {
            runCatching {
                val imported = LocalTaskCredentials.parse(read())
                LocalTaskStore { applicationContext }.importCredentials(imported)
                imported.map { it.account.id }
            }
        }, then = { result ->
            accountsUi.busy = false
            result.onSuccess { importedIds ->
                importedIds.forEach { nicknameRefreshAttempts.remove(it) }
                accountsUi.credential = TextFieldState()
                accountsUi.show(AccountDialog.Manage)
                toast(uiText(R.string.accounts_imported, importedIds.size))
                refresh()
            }.onFailure { accountsUi.error = it.message ?: uiText(R.string.accounts_import_failed) }
        })
    }

    private fun saveAccountRemark(account: LocalTaskAccount, remark: String) {
        if (accountsUi.busy) return
        accountsUi.busy = true
        runBg(work = { runCatching { LocalTaskStore { applicationContext }.setAccountRemark(account.id, remark) } }, then = { result ->
            accountsUi.busy = false
            result.onSuccess {
                if (remark.isBlank()) nicknameRefreshAttempts.remove(account.id)
                accountsUi.show(AccountDialog.Manage)
                refresh()
            }.onFailure { accountsUi.error = it.message.orEmpty() }
        })
    }

    private fun deleteAccount(account: LocalTaskAccount) {
        if (accountsUi.busy) return
        accountsUi.busy = true
        runBg(work = { runCatching { LocalTaskRunner.deleteAccount(applicationContext, account.id) } }, then = { result ->
            accountsUi.busy = false
            result.onSuccess { syncError ->
                accountsUi.editing = null
                accountsUi.show(AccountDialog.Manage)
                if (recordsAccount == account.id) { exitRecordSelection(); recordsAccount = null }
                if (tasksAccount == account.id) tasksAccount = null
                accounts = accounts.filterNot { it.id == account.id }
                taskRows.value = taskRows.value.filterNot { it.accountId == account.id }
                recordRows.value = recordRows.value.filterNot { it.accountId == account.id }
                if (editorDialog.value?.accountId == account.id) editorDialog.value = null
                toast(uiText(R.string.accounts_deleted, account.label))
                if (syncError != null) accountsUi.error = uiText(R.string.accounts_delete_sync_failed, syncError)
                refresh()
            }.onFailure { accountsUi.error = it.message ?: uiText(R.string.accounts_delete_failed) }
        })
    }

    private fun inspectRoot() {
        if (rootBusy.value) return
        rootBusy.value = true
        rootChecking.value = true
        runBg(
            work = { runCatching { RootTaskBridge.inspect(applicationContext) } },
            then = { result ->
                rootChecking.value = false
                rootBusy.value = false
                result.onSuccess { rootUi.value = it }
                    .onFailure { toast(it.message ?: it.javaClass.simpleName) }
                refresh()
            },
        )
    }

    private fun syncRootTasks() {
        if (rootBusy.value) return
        rootBusy.value = true
        rootSyncing.value = true
        rootSyncError.value = ""
        runBg(
            work = {
                val result = runCatching {
                    check(RootTaskBridge.isEnabled(applicationContext)) {
                        applicationContext.getString(R.string.root_sync_disabled)
                    }
                    RootTaskBridge.synchronize(applicationContext)
                }
                result to inspectAfterRootAction(result.exceptionOrNull())
            },
            then = { (result, status) ->
                rootSyncing.value = false
                rootBusy.value = false
                rootUi.value = status
                result.onSuccess { active ->
                    rootSyncedAt.value = if (active) System.currentTimeMillis() else 0L
                    toast(uiText(if (active) R.string.root_sync_success else R.string.root_sync_stopped))
                }.onFailure {
                    rootSyncError.value = it.message ?: it.javaClass.simpleName
                    toast(uiText(R.string.root_sync_failed, rootSyncError.value))
                }
                refresh()
            },
        )
    }

    private fun recomputeSchedule(onFinish: () -> Unit = {}) {
        runBg(
            work = {
                val updated = LocalTaskStore { applicationContext }.rescheduleEnabledTasks()
                if (updated > 0) uiText(R.string.toast_schedule_recomputed, updated) else uiText(R.string.toast_schedule_unchanged)
            },
            then = { message ->
                toast(message)
                refresh()
            },
            onFinish = onFinish,
        )
    }

    private fun runSingleTask(accountId: String, task: LocalTask) {
        runBg(
            work = { LocalTaskRunner.runTaskNow(applicationContext, accountId, task.taskType, task.accountGeneration) },
            then = { message ->
                toast(message)
                refresh()
            },
        )
    }

    private fun setTaskEnabled(accountId: String, task: LocalTask, enabled: Boolean) {
        val key = accountId to task.taskType
        if (key in taskMutations.value) return
        taskMutations.value = taskMutations.value + key
        runBg(work = {
            runCatching {
                val store = LocalTaskStore { applicationContext }
                check(store.get(accountId, task.taskType) != null) { "任务不存在，请刷新后重试" }
                store.setEnabled(accountId, task.taskType, enabled, expected = task)
                readTaskRow(store, accountId, task.taskType)
            }
        }, then = { result ->
            taskMutations.value = taskMutations.value - key
            result.onSuccess { saved ->
                applySavedTask(saved)
                toast(uiText(if (enabled) R.string.toast_task_enabled else R.string.toast_task_disabled, taskTitle(task.taskType)))
            }.onFailure { toast(it.message ?: "任务保存失败") }
            refresh()
        })
    }

    private fun toggleHideRecentTask() {
        val enabled = !hideRecentTask.value
        writeUiPref(KEY_HIDE_RECENT_TASK, enabled)

        setTaskExcludedFromRecents(enabled)
        hideRecentTask.value = enabled
        toast(if (enabled) uiText(R.string.toast_recents_hidden) else uiText(R.string.toast_recents_shown))
    }

    private fun toggleHideLauncherIcon(enabled: Boolean) {
        requestLauncherIcon(LauncherIconChoice(launcherIconStyle.value.key, enabled), visibilityChanged = true)
    }

    private fun selectLauncherIcon(style: ModuleIconStyle) {
        if (style == launcherIconStyle.value && launcherIconIssue.value == null) return
        requestLauncherIcon(LauncherIconChoice(style.key, hideLauncherIcon.value), visibilityChanged = false)
    }

    private fun requestLauncherIcon(choice: LauncherIconChoice, visibilityChanged: Boolean) {
        cancelLauncherIconReturn()
        val homeRequest = if (!visibilityChanged && !choice.hidden) launcherIconReturn.begin(choice.key) else null
        launcherIconHomeRequest = homeRequest
        launcherIconStyle.value = ModuleIconStyle.fromKey(choice.key)
        hideLauncherIcon.value = choice.hidden
        launcherIconWriteJob?.cancel()
        val update = launcherIcons.setChoice(choice)
        launcherIconWriteJob = uiRefreshScope.launch {
            val result = update.await() ?: return@launch
            applyLauncherIconResult(result, notify = false)
            when {
                !result.success -> {
                    cancelLauncherIconReturn()
                    toast(uiText(R.string.toast_icon_switch_failed))
                }
                visibilityChanged -> toast(uiText(
                    if (result.view.choice.hidden) R.string.toast_launcher_hidden else R.string.toast_launcher_shown,
                ))
                !result.view.choice.hidden -> {
                    toast(uiText(
                        R.string.toast_icon_switched, uiText(ModuleIconStyle.fromKey(result.view.choice.key).labelRes),
                    ))
                    if (homeRequest != null && launcherIconReturn.applied(homeRequest)) returnToHomeAfterIconChange()
                }
            }
        }
    }

    private fun onLauncherIconAnimationFinished(request: LauncherIconReturnToHome.Request) {
        if (launcherIconReturn.animated(request)) returnToHomeAfterIconChange()
    }

    private fun cancelLauncherIconReturn() {
        launcherIconReturn.cancel()
        launcherIconHomeRequest = null
    }

    private fun returnToHomeAfterIconChange() {
        launcherIconHomeRequest = null
        // The write can finish after the user leaves; do not redirect a background Activity.
        if (isFinishing || isDestroyed || !hasWindowFocus() ||
            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) return
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(home) }
            .onFailure {
                ModuleAndroidLog.error(LOG_TAG, "桌面图标已切换，但打开桌面失败", it)
                moveTaskToBack(true)
            }
    }

    private fun applyLauncherIconResult(result: LauncherIconResult, notify: Boolean = true) {
        val view = result.view
        launcherIconStyle.value = ModuleIconStyle.fromKey(view.choice.key)
        hideLauncherIcon.value = view.choice.hidden
        launcherIconIssue.value = view.issue
        view.issue?.let { ModuleAndroidLog.error(LOG_TAG, "桌面图标状态异常：$it", result.error) }
        if (notify) {
            when (view.issue) {
                LauncherIconIssue.MULTIPLE ->
                    toast(uiText(R.string.toast_icon_multiple))
                LauncherIconIssue.RECOVERY_FAILED, LauncherIconIssue.SAVE_FAILED, LauncherIconIssue.APPLY_FAILED ->
                    toast(uiText(R.string.toast_icon_switch_failed))
                else -> Unit
            }
        }
    }

    private fun setAppLanguage(index: Int) {
        if (index !in 0..2 || index == currentAppLanguageIndex()) return
        runCatching { ModuleLanguage.setSelection(this, index) }
            .onSuccess {
                updateLanguageContext()
                refresh()
            }
            .onFailure {
                ModuleAndroidLog.error(LOG_TAG, "Failed to change app language", it)
                toast(uiText(R.string.error_language_change))
            }
    }

    private fun currentAppLanguageIndex(): Int = ModuleLanguage.selection(this)

    private fun updateLanguageContext() {
        appLanguage.intValue = currentAppLanguageIndex()
        languageContext.value = ModuleLanguage.localizedContext(this, appLanguage.intValue)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateLanguageContext()
        refresh()
        window.setBackgroundDrawable(ColorDrawable(windowThemeSurface()))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle(STATE_TASK_EDITOR, editorDialog.value?.saveDraft() ?: pendingEditorState)
        outState.putInt(STATE_TAB, tab.intValue)
        outState.putString(STATE_RECORD_ACCOUNT, recordsAccount)
        outState.putString(STATE_TASK_ACCOUNT, tasksAccount)
        outState.putBoolean(STATE_RECORD_SELECTION, recordsSelecting && !recordsDeleting)
        outState.putStringArrayList(STATE_SELECTED_RECORDS, ArrayList(if (recordsDeleting) emptySet() else selectedRecordKeys))
        super.onSaveInstanceState(outState)
    }

    private fun updateThemeConfig(config: ModuleThemeConfig) {
        val value = config
        val modeChanged = themeConfig.nightMode != value.nightMode
        themePreferences.write(value)
        themeConfig = value
        if (modeChanged) syncApplicationNightMode(value.nightMode)
    }

    private fun syncApplicationNightMode(mode: ModuleNightMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val nightMode = when (mode) {
            ModuleNightMode.Light -> UiModeManager.MODE_NIGHT_NO
            ModuleNightMode.Dark -> UiModeManager.MODE_NIGHT_YES
            else -> UiModeManager.MODE_NIGHT_AUTO
        }
        runCatching {
            getSystemService(UiModeManager::class.java)?.setApplicationNightMode(nightMode)
        }.onFailure { error ->

            ModuleAndroidLog.legacy(LOG_TAG, "splash night mode sync failed: ${error.javaClass.simpleName}")
        }
    }

    private fun toggleSwipeBack(enabled: Boolean) {
        writeUiPref(KEY_SWIPE_BACK, enabled)
        swipeBack.value = enabled
    }

    private fun changePredictiveBack(enabled: Boolean) {
        if (enabled == predictiveBack) return
        getSharedPreferences(UI_PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_PREDICTIVE_BACK, enabled)
            .remove("predictiveBackMode")
            .apply()
        predictiveBack = enabled
    }

    @Composable
    private fun Modifier.swipeBack(onDismiss: () -> Unit): Modifier {
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        val callback by rememberUpdatedState(onDismiss)
        return pointerInput(rtl) {
            val edge = 28.dp.toPx()
            val threshold = 96.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val atEdge = if (rtl) down.position.x >= size.width - edge else down.position.x <= edge
                if (!atEdge) return@awaitEachGesture
                down.consume()
                var total = 0f
                horizontalDrag(down.id) { change ->
                    val delta = change.positionChange().x
                    total += if (rtl) -delta else delta
                    change.consume()
                }
                if (total >= threshold) callback()
            }
        }
    }

    private fun dismissTopOverlay() {
        val editor = editorDialog.value
        when {
            accountsUi.open -> accountsUi.close()
            recordsDeleteConfirmation -> if (!recordsDeleting) recordsDeleteConfirmation = false
            rootConfirmation.value != null -> rootConfirmation.value = null
            rootModuleDialog.value -> rootModuleDialog.value = false
            suPathDialog.value != null -> suPathDialog.value = null
            editor?.multiOpenLabel != null -> editor.multiOpenLabel = null
            editor != null -> editorDialog.value = null
            textDialog.value != null -> textDialog.value = null
        }
    }

    private fun toggleRecordSelection(key: String) {
        if (recordsDeleting) return
        selectedRecordKeys = if (key in selectedRecordKeys) selectedRecordKeys - key else selectedRecordKeys + key
    }

    private fun exitRecordSelection() {
        if (recordsDeleting) return
        recordsSelecting = false
        selectedRecordKeys = emptySet()
        recordsDeleteConfirmation = false
    }

    private fun deleteSelectedRecords() {
        if (recordsDeleting) return
        val chosen = recordRows.value.filter { it.key in selectedRecordKeys }
        if (chosen.isEmpty()) {
            recordsDeleteConfirmation = false
            return
        }
        recordsDeleting = true
        runBg(
            work = {
                val deleted = mutableSetOf<String>()
                var count = 0
                val result = runCatching {
                    val store = LocalTaskStore { applicationContext }
                    chosen.groupBy { it.accountId }.forEach { (account, rows) ->
                        count += store.deleteRecords(account, rows.map { it.record })
                        deleted += rows.map { it.key }
                    }
                }
                RecordDeletionResult(deleted, count, result.exceptionOrNull())
            },
            then = { result ->
                recordsDeleteConfirmation = false
                if (result.deletedKeys.isNotEmpty()) {
                    deletingRecordKeys = result.deletedKeys
                    if (result.count > 0) toast(uiQuantity(R.plurals.records_deleted, result.count))
                } else {
                    recordsDeleting = false
                }
                result.error?.let {
                    recordDeletionError = result.deletedKeys.isNotEmpty()
                    toast(uiText(R.string.records_delete_failed))
                }
                refresh()
            },
        )
    }

    private fun setTaskSortMode(mode: ModuleTaskSort) {
        if (taskDragging || taskOrder.mode == mode) return
        taskOrder = taskOrder.copy(mode = mode)
        persistTaskOrder()
    }

    private fun moveTaskForAccessibility(keys: List<String>, key: String, target: String) {
        if (taskDragging) return
        taskOrder = taskOrder.startManual(keys).move(key, target)
        persistTaskOrder()
    }

    private fun persistTaskOrder() {
        taskOrderPreferences.writeAsync(taskOrder) {
            runOnUiThread {
                if (!isDestroyed && !isFinishing) toast(uiText(R.string.task_order_save_failed))
            }
        }
    }

    private fun setTaskExcludedFromRecents(excluded: Boolean) {
        runCatching {

            val tasks = getSystemService(ActivityManager::class.java)?.appTasks.orEmpty()
            tasks.forEach { appTask ->
                runCatching { appTask.setExcludeFromRecents(excluded) }
                    .onFailure { ModuleAndroidLog.error(LOG_TAG, "更新后台卡片可见性失败", it) }
            }
        }.onFailure { ModuleAndroidLog.error(LOG_TAG, "读取后台任务失败", it) }
    }

    private fun restoreTaskEditor(rows: List<TaskRow>) {
        val state = pendingEditorState
        pendingEditorState = null
        val editor = editorDialog.value
        if (editor != null) {
            if (rows.none { it.accountId == editor.accountId && it.task.taskType == editor.task.taskType &&
                    it.task.accountGeneration == editor.task.accountGeneration }) {
                editorDialog.value = null
                toast(uiText(R.string.task_draft_unavailable))
            }
            return
        }
        if (state == null) return
        val row = rows.firstOrNull {
            it.accountId == state.getString("account") && it.task.taskType == state.getString("task") &&
                it.task.accountGeneration == state.getString("generation") &&
                state.getLong("configuration", it.task.configUpdatedAt) == it.task.configUpdatedAt
        }
        if (row == null) {
            toast(uiText(R.string.task_draft_unavailable))
        } else {
            openTaskEditor(row.accountId, row.task, row.spec, state)
        }
    }

    private fun openTaskEditor(accountId: String, task: LocalTask, spec: CloudAutomationTaskSpec?, restored: Bundle? = null) {
        val editor = TaskEditor(accountId, task, spec)
        fun put(label: String, value: String) {
            editor.values[label] = value
            if (label in setOf(FIELD_DURATION, FIELD_READ_MIN, FIELD_READ_MAX, AutoReadGoal.MINUTES, FIELD_DRAW_LIMIT)) {
                editor.textFields[label] = TextFieldState(initialText = value)
            }
        }
        if (spec?.merchant != true) put(FIELD_TIME, task.timeOfDay)
        if (spec?.autoRead == true) {
            put(FIELD_DURATION, task.durationMinutes.toString())
            put(FIELD_READ_RANDOM, task.randomReadDuration.toString())
            put(FIELD_READ_MIN, task.minReadDurationMinutes.toString())
            put(FIELD_READ_MAX, task.maxReadDurationMinutes.toString())
            put(AutoReadGoal.ENABLED, task.stopAtReadGoal.toString())
            put(AutoReadGoal.MINUTES, task.dailyReadGoalMinutes.toString())
        }
        if (spec?.rewardTriggered == true) {
            put(FIELD_DRAW_LIMIT, task.dailyDrawLimit.toString())
            put(FIELD_DRAW_CUSTOM_TIME, task.drawAtCustomTime.toString())
        }
        if (spec?.taskType == "courtyard_care") {
            put(FIELD_COURTYARD_WATERING, task.courtyardWateringEnabled.toString())
            put(FIELD_COURTYARD_FEEDING, task.courtyardFeedingEnabled.toString())
            put(FIELD_COURTYARD_RENEW_FLOWERS, task.courtyardRenewFlowers.toString())
            put(FIELD_COURTYARD_RENEW_FISH, task.courtyardRenewFish.toString())
        }
        if (spec?.taskType == "pawn") {
            put(FIELD_PAWN, task.forbiddenPawnPropIds.sorted().joinToString(","))
            editor.pawnOptions = pawnOptionsFromState(accountId)
        }
        if (spec?.merchant == true) {
            put(FIELD_CITY, task.merchantCityCode)
            put(FIELD_PRINCIPAL, task.merchantPrincipal.takeIf { it > 0L }?.toString().orEmpty())
            put(FIELD_TRANSPORT, task.merchantTransportId.toString())

            editor.merchantLoading = true
            runBg(work = { runCatching { fetchMerchantChoices(accountId, task) } }, then = { result ->
                if (editorDialog.value !== editor) return@runBg
                editor.merchantLoading = false
                val choices = result.getOrNull()
                if (choices == null) {
                    toast(result.exceptionOrNull()?.message ?: uiText(R.string.error_merchant_load))
                } else {
                    val (fetched, previous) = choices
                    editor.merchantOptions = fetched
                    if (previous != null && restored == null && !editor.saving) {
                        editor.values[FIELD_CITY] = previous.cityCode
                        editor.values[FIELD_TRANSPORT] = previous.transportId.toString()
                        editor.values[FIELD_PRINCIPAL] = previous.principal.toString()
                        editor.restoredTransport = previous.transportId.toString()
                    }
                }
            })
        }
        if (spec != null && spec.blessingOptions.isNotEmpty()) {
            put(FIELD_BLESSING, spec.resolveBlessingChoice(task.blessingType))
        }
        restored?.getBundle("fields")?.let { fields ->
            editor.values.keys.toList().forEach { key ->
                fields.getString(key)?.let { value ->
                    editor.values[key] = value
                    if (key in editor.textFields) editor.textFields[key] = TextFieldState(initialText = value)
                }
            }
        }
        if (restored?.getBoolean("pawnOpen") == true && task.taskType == "pawn") {
            editor.selectionDraft.addAll(restored.getStringArrayList("pawnSelection").orEmpty())
            editor.multiOpenLabel = FIELD_PAWN
        }
        // Recover in-progress input saved by the previous two-dialog editor.
        if (spec?.autoRead == true && restored != null) {
            val open = restored.getString("multiOpen")
            if (open == FIELD_DURATION) {
                restored.getString("durationFixedDraft")?.let { put(FIELD_DURATION, it) }
                restored.getString("durationMinDraft")?.let { put(FIELD_READ_MIN, it) }
                restored.getString("durationMaxDraft")?.let { put(FIELD_READ_MAX, it) }
            }
            val legacy = restored.getString("booksDraft")?.takeIf { open == FIELD_BOOKS }
                ?: restored.getBundle("fields")?.getString(FIELD_BOOKS)
            if (legacy != null) {
                editor.books = legacyBookDraft(legacy) ?: task.books
            }
            restored.getString("selectedBooks")?.let(::savedBookDraft)?.let { editor.books = it }
            restored.getString("bookSelection")?.let(::savedBookDraft)?.let(editor::openBooks)
        }
        editorDialog.value = editor
    }

    private fun fetchRecentBooks(editor: TaskEditor): List<LocalTaskBook> {
        val store = LocalTaskStore { applicationContext }
        val generation = editor.task.accountGeneration
        val books = store.requestAccountData(editor.accountId, generation) {
            val token = store.token(editor.accountId)
            check(token.isNotBlank()) { uiText(R.string.error_credential_invalid) }
            CloudTaskLocalRunner.fetchRecentBooks(token)
        }
        check(store.accountGeneration(editor.accountId) == generation) { uiText(R.string.task_draft_unavailable) }
        return books
    }

    private fun pawnOptionsFromState(accountId: String): List<MultiSelectOption> {
        val state = LocalTaskStore { applicationContext }.runtimeState(accountId, "pawn")
        return CloudTaskLocalRunner.pawnPropChoices(state).map {
            MultiSelectOption(it.propId, it.name, cloudTaskQualityColor(it.quality), it.hint)
        }
    }

    private fun fetchPawnOptions(accountId: String, generation: String): Pair<List<MultiSelectOption>, String?> {
        val pawnStore = LocalTaskStore { applicationContext }
        val fetched = pawnStore.requestAccountData(accountId, generation) {
            val token = pawnStore.token(accountId)
            check(token.isNotBlank()) { uiText(R.string.error_credential_invalid) }
            val known = CloudTaskLocalRunner.pawnPropCatalog(pawnStore.runtimeState(accountId, "pawn"))
            CloudTaskLocalRunner.fetchPawnPropCatalog(token, known = known)
        }
        val patch = JSONObject().put(CloudTaskLocalRunner.KEY_PAWN_PROP_CATALOG, fetched.catalog)
            .put(com.reamicro.fix.cloud.local.LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, generation)
        pawnStore.recordState(accountId, "pawn", patch)
        check(pawnStore.accountGeneration(accountId) == generation) { "账号已变更，请重新打开配置" }
        return pawnOptionsFromState(accountId) to fetched.error
    }

    private fun fetchMerchantChoices(
        accountId: String,
        task: LocalTask,
    ): Pair<CloudTaskLocalRunner.MerchantOptionsFetch, CloudTaskLocalRunner.MerchantConfig?> {
        val store = LocalTaskStore { applicationContext }
        val options = store.requestAccountData(accountId, task.accountGeneration) {
            CloudTaskLocalRunner.fetchMerchantOptions(store.token(accountId))
        }
        val state = store.runtimeState(accountId, task.taskType)
        check(store.accountGeneration(accountId) == task.accountGeneration) { "账号已变更，请重新打开配置" }
        val selected = options.transport(task.merchantTransportId)
        val exhausted = selected?.rentalUses == 0L || selected == null &&
            MerchantTransport.rental(state, task.merchantTransportId)?.optLong("rentalUses") == 0L
        val previous = if (exhausted) MerchantTransport.beforeRental(state, options) else null
        return options to previous?.takeIf { options.departureError(it) == null }
    }

    private fun saveTaskEdits(editor: TaskEditor) {
        if (editor.saving || editor.multiOpenLabel != null || editorDialog.value !== editor) return
        val values = editor.values.mapValues { (key, value) -> editor.textFields[key]?.text?.toString() ?: value }
        val fields = values.mapValues { (_, value) -> { value } }
        val draft = applyModuleTaskEdits(editor.task, editor.spec, fields, editor.merchantOptions?.transports, editor.books)
        if (draft == null) {
            toast(uiText(R.string.error_invalid_fields))
            return
        }
        val updated = if (editor.spec?.merchant == true) {
            draft.copy(merchantPrincipal = editor.principalScale().clamp(draft.merchantPrincipal))
        } else draft
        editor.saving = true
        runBg(work = {
            runCatching {
                val store = LocalTaskStore { applicationContext }
                store.saveEditedTask(editor.accountId, updated, "", editor.task)
                readTaskRow(store, editor.accountId, updated.taskType)
            }
        }, then = { result ->
            result.onSuccess { saved ->
                applySavedTask(saved)
                toast(uiText(R.string.toast_config_saved))
                if (editorDialog.value === editor) editorDialog.value = null
            }.onFailure {
                editor.saving = false
                toast(it.message ?: "任务保存失败")
            }
            refresh()
        })
    }

    private fun showRecordDetail(accountId: String, record: LocalTaskRecord) {
        textDialog.value = TextDialogUi(
            title = { uiText(R.string.record_detail_title, taskTitle(record.taskType)) },
            content = { accountLabel(accountId) + "\n\n" + moduleRecordDetailText(uiContext, accountId, record, taskTitle(record.taskType), resultLabel(record.result)) },
        )
    }

    private fun deleteNotificationRecords(targets: List<NotificationRecord>) {
        val removed = NotificationRecordStore { applicationContext }.delete(targets)
        if (removed > 0) toast(uiQuantity(R.plurals.notification_deleted, removed))
        refresh()
    }

    private fun deleteModuleLogs(targets: List<ModuleLogEntry>) {
        val removed = ModuleLogBuffer.delete(targets)
        if (removed > 0) toast(uiQuantity(R.plurals.logs_deleted, removed))
        refresh()
    }

    private fun buildModuleLogText(selected: List<ModuleLogEntry>? = null): String {
        if (selected != null) {
            return selected.asReversed()
                .joinToString("\n") { "${formatDateTime(it.at)} ${it.level}/${it.tag}: ${it.message}" }
        }
        val fileText = ModuleLogBuffer.filePath()?.let { path ->
            runCatching { java.io.File(path).readText() }.getOrNull()?.takeIf { it.isNotBlank() }
        }
        if (!fileText.isNullOrBlank()) return fileText
        return ModuleLogBuffer.snapshot()
            .asReversed()
            .joinToString("\n") { "${formatDateTime(it.at)} ${it.level}/${it.tag}: ${it.message}" }
    }

    private fun copyModuleLogs(selected: List<ModuleLogEntry>? = null) {
        val content = buildModuleLogText(selected)
        if (content.isBlank()) {
            toast(uiText(R.string.logs_empty))
            return
        }
        val manager = getSystemService(ClipboardManager::class.java)
        manager?.setPrimaryClip(ClipData.newPlainText(uiText(R.string.module_logs_title), content))
        toast(
            if (selected != null) uiQuantity(R.plurals.logs_copied_selected, selected.size)
            else uiText(R.string.toast_logs_copied),
        )
    }

    private fun launchLogExport(selected: List<ModuleLogEntry>? = null) {
        if (selected != null) {
            if (selected.isEmpty()) {
                toast(uiText(R.string.logs_empty))
                return
            }
        } else if (ModuleLogBuffer.snapshot().isEmpty() && ModuleLogBuffer.filePath() == null) {
            toast(uiText(R.string.logs_empty))
            return
        }
        if (!logExport.begin(selected)) return
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        runCatching {
            exportLogsLauncher.launch("reamicro_module_log_$stamp.txt")
        }.onFailure {
            logExport.consume()
            toast(uiText(R.string.toast_logs_export_failed))
        }
    }

    private fun writeExportedLogs(uri: Uri, selected: List<ModuleLogEntry>?) {
        runBg(
            work = {
                val content = buildModuleLogText(selected)
                check(content.isNotBlank()) { uiText(R.string.logs_empty) }
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                    writer.write(content)
                } ?: error(uiText(R.string.toast_logs_export_failed))
            },
            then = {
                toast(
                    if (selected != null) uiQuantity(R.plurals.logs_exported_selected, selected.size)
                    else uiText(R.string.toast_logs_exported),
                )
            },
        )
    }

    @Composable
    private fun CouiAboutPage(
        contentPadding: PaddingValues,
        listState: LazyListState,
        overscrollEffect: OverscrollEffect?,
        onOpenAcknowledgements: () -> Unit,
    ) {
        val icon = launcherIconStyle.value
        val colors = CouiTheme.colorScheme
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().windowInsetsPadding(
                WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
            ),
            contentPadding = contentPadding,
            overscrollEffect = overscrollEffect,
        ) {
            item(key = "about.header") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 32.dp, end = 12.dp, bottom = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.size(80.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(colorResource(icon.background)),
                    ) {
                        Image(
                            painter = painterResource(icon.foreground),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize().scale(1.5f),
                        )
                    }
                    BasicText(
                        text = stringResource(R.string.module_name),
                        modifier = Modifier.padding(top = 12.dp),
                        style = CouiTheme.typography.body.copy(
                            color = colors.onSurface, fontSize = 28.sp, fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                        ),
                    )
                    BasicText(
                        text = versionLine(),
                        style = CouiTheme.typography.body.copy(
                            color = colors.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center,
                        ),
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            modulePreferenceGroup(
                groupKey = "about",
                rows = listOf(
                    R.string.about_source, R.string.about_releases, R.string.about_feedback,
                    R.string.about_join_group, R.string.about_acknowledgements,
                ),
                rowKey = { it.toString() },
                destination = { if (it == R.string.about_acknowledgements) ModuleRoute.Acknowledgements else null },
            ) { label ->
                ModuleBasicRow(
                    title = stringResource(label),
                    onClick = {
                        when (label) {
                            R.string.about_source -> openUrl(GITHUB_REPO_URL)
                            R.string.about_releases -> openUrl("$GITHUB_REPO_URL/releases")
                            R.string.about_feedback -> openUrl("$GITHUB_REPO_URL/issues")
                            R.string.about_join_group -> openUrl(QQ_GROUP_URL)
                            R.string.about_acknowledgements -> onOpenAcknowledgements()
                        }
                    },
                )
            }
            item(key = "about.build") {
                CouiText(
                    text = uiText(R.string.about_build_time, buildTimeText()),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                    kind = CouiTextKind.GroupFooter,
                    textAlign = TextAlign.Center,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }

    @Composable
    private fun AboutPage(
        playing: Boolean,
        bottomPadding: Dp,
        listState: LazyListState,
        motion: com.reamicro.fix.ui.effect.AboutBrandMotion,
        effectState: com.reamicro.fix.ui.effect.BgEffectState,
        onOpenAcknowledgements: () -> Unit,
    ) {
        val iconStyle = launcherIconStyle.value
        val coui = isModuleCouiStyle()
        val cardHorizontalMargin = if (coui) CouiPageDefaults.horizontalMargin else 12.dp
        val cardBottomSpacing = if (coui) CouiPageDefaults.groupSpacing else 12.dp
        com.reamicro.fix.ui.effect.AboutScrollLayout(
            playing = playing,
            bottomPadding = bottomPadding,
            listState = listState,
            motion = motion,
            effectState = effectState,
            header = { motion ->
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    com.reamicro.fix.ui.effect.AboutEffectLogo(
                        foreground = iconStyle.foreground,
                        background = iconStyle.background,
                        modifier = motion.logoModifier(),
                    )
                    com.reamicro.fix.ui.effect.AboutEffectBrandText(
                        text = uiText(R.string.module_name),
                        modifier = Modifier.padding(top = 12.dp, bottom = 5.dp)
                            .then(motion.nameModifier()),
                        fontSize = 35.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Text(
                        text = versionLine(),
                        modifier = Modifier.fillMaxWidth().then(motion.versionModifier()),
                        style = moduleBodyTextStyle(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        color = moduleSecondaryTextColor(),
                    )
                }
            },
            content = {
                com.reamicro.fix.ui.effect.AboutEffectCard(
                    modifier = Modifier.padding(horizontal = cardHorizontalMargin).padding(bottom = cardBottomSpacing),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    ModuleArrowPreference(
                        title = uiText(R.string.about_source),
                        summary = "GitHub · YGHFv/ReaMicro-Extend",
                        onClick = { openUrl(GITHUB_REPO_URL) },
                    )
                    if (coui) CouiDivider()
                    ModuleArrowPreference(
                        title = uiText(R.string.about_releases),
                        onClick = { openUrl("$GITHUB_REPO_URL/releases") },
                    )
                    if (coui) CouiDivider()
                    ModuleArrowPreference(
                        title = uiText(R.string.about_feedback),
                        onClick = { openUrl("$GITHUB_REPO_URL/issues") },
                    )
                }
                com.reamicro.fix.ui.effect.AboutEffectCard(
                    modifier = Modifier.padding(horizontal = cardHorizontalMargin).padding(bottom = cardBottomSpacing),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    ModuleArrowPreference(
                        title = uiText(R.string.about_join_group),
                        summary = uiText(R.string.about_join_group_summary),
                        onClick = { openUrl(QQ_GROUP_URL) },
                    )
                    if (coui) CouiDivider()
                    ModuleArrowPreference(
                        title = uiText(R.string.about_acknowledgements),
                        summary = uiText(R.string.about_acknowledgements_entry_summary),
                        modifier = Modifier.navTransitionSource(
                            ModuleRoute.Acknowledgements,
                            containerColor = moduleCardColor(),
                            corners = NavTransitionCorners(0.dp, 0.dp, 16.dp, 16.dp),
                            sourceKey = "about.acknowledgements",
                        ),
                        onClick = onOpenAcknowledgements,
                    )
                }

                Text(
                    text = uiText(R.string.about_build_time, buildTimeText()),
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(top = 4.dp, bottom = 12.dp),
                    style = moduleFootnoteTextStyle(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = moduleSecondaryTextColor(),
                )
            },
        )
    }
    private fun inspectAfterRootAction(failure: Throwable?): RootModuleStatus {
        if (failure is com.reamicro.fix.cloud.root.RootAccessException) {
            return RootModuleStatus(access = failure.report, error = failure.report.detail)
        }
        return runCatching {
            RootTaskBridge.inspect(applicationContext, authorizationTimeoutSeconds = 15)
        }.getOrElse { error ->
            (RootTaskBridge.lastInspection ?: RootModuleStatus()).copy(
                inspectionComplete = false,
                error = error.message ?: error.javaClass.simpleName,
            )
        }
    }

    private fun rootAction(block: () -> String) {
        if (rootBusy.value) {
            toast(uiText(R.string.execution_operation_pending))
            return
        }
        rootBusy.value = true
        runBg(
            work = {
                val result = runCatching(block)
                val status = inspectAfterRootAction(result.exceptionOrNull())
                result to status
            },
            then = { (result, status) ->
                rootBusy.value = false
                toast(result.getOrElse { it.message ?: it.javaClass.simpleName })
                rootUi.value = status
                if (result.isSuccess) {
                    rootSyncError.value = ""
                    rootSyncedAt.value = 0L
                    if (!status.inspectionComplete) toast(status.error)
                }
                refresh()
            },
        )
    }

    @Composable
    private fun Dialogs() {
        ModuleTaskAccountDialogs(
            ui = accountsUi, accounts = accounts,
            onImport = { raw -> importAccounts { raw } },
            onChooseFile = { importCredentialFile.launch(arrayOf("*/*")) },
            onSaveRemark = ::saveAccountRemark,
            onDelete = ::deleteAccount,
        )
        AppWindowDialog(
            show = recordsDeleteConfirmation,
            title = uiText(R.string.records_delete_title),
            onClose = { if (!recordsDeleting) recordsDeleteConfirmation = false },
            primaryLabel = uiText(R.string.records_delete_action),
            onPrimary = ::deleteSelectedRecords,
            primaryEnabled = selectedRecordKeys.isNotEmpty() && !recordsDeleting,
            dangerous = true,
            dismissEnabled = !recordsDeleting,
        ) {
            Text(
                uiQuantity(R.plurals.records_delete_confirm, selectedRecordKeys.size),
                style = if (isModuleCouiStyle()) moduleBodyTextStyle() else MiuixTheme.textStyles.main,
                color = if (isModuleCouiStyle()) moduleSecondaryTextColor() else moduleOnSurfaceColor(),
            )
        }
        RootModuleDialog(
            show = rootModuleDialog.value, busy = rootBusy.value, status = rootUi.value,
            lastError = RootTaskBridge.lastOperationError(applicationContext),
            customSuPath = RootTaskBridge.customSuPath(applicationContext),
            onClose = { rootModuleDialog.value = false },
            onInstall = { rootModuleDialog.value = false; rootAction { RootTaskBridge.installOrUpdate(uiContext) } },
            onSuPath = { rootModuleDialog.value = false; suPathDialog.value = TextFieldState(RootTaskBridge.customSuPath(applicationContext)) },
            onUninstall = { rootModuleDialog.value = false; rootConfirmation.value = RootEnhancementAction.UNINSTALL },
        )
        RetainedWindowContent(rootConfirmation.value) { action, show, onDismissFinished ->
            RootEnhancementDialog(
                show = show, title = uiText(R.string.root_enhancement_title),
                onDismissFinished = onDismissFinished,
                onClose = { rootConfirmation.value = null },
                primaryLabel = uiText(when (action) {
                    RootEnhancementAction.ENABLE -> R.string.root_enable_action
                    RootEnhancementAction.DISABLE -> R.string.root_disable_action
                    RootEnhancementAction.UNINSTALL -> R.string.root_uninstall
                }),
                primaryEnabled = !rootBusy.value, dangerous = action == RootEnhancementAction.UNINSTALL,
                onPrimary = {
                    rootConfirmation.value = null
                    rootAction {
                        when (action) {
                            RootEnhancementAction.ENABLE -> RootTaskBridge.enable(uiContext)
                            RootEnhancementAction.DISABLE -> RootTaskBridge.disable(uiContext, remove = false)
                            RootEnhancementAction.UNINSTALL -> RootTaskBridge.disable(uiContext, remove = true)
                        }
                    }
                },
            ) {
                Column {
                    ModuleBasicRow(
                        title = uiText(R.string.root_confirmation_title),
                        summary = uiText(when (action) {
                            RootEnhancementAction.ENABLE -> R.string.root_confirm_enable
                            RootEnhancementAction.DISABLE -> R.string.root_confirm_disable
                            RootEnhancementAction.UNINSTALL -> R.string.root_confirm_uninstall
                        }),
                    )
                }
            }
        }
        RetainedWindowContent(suPathDialog.value) { path, show, onDismissFinished ->
            RootEnhancementDialog(
                show = show, title = uiText(R.string.execution_su_path),
                onDismissFinished = onDismissFinished,
                onClose = { suPathDialog.value = null },
                primaryLabel = uiText(R.string.action_save), primaryEnabled = !rootBusy.value,
                onPrimary = {
                    if (!rootBusy.value) {
                        val requestedPath = path.text.toString()
                        rootBusy.value = true
                        runBg(
                            work = { runCatching { RootTaskBridge.setCustomSuPath(applicationContext, requestedPath) } },
                            then = { result ->
                                rootBusy.value = false
                                result.onSuccess {
                                    suPathDialog.value = null
                                    rootUi.value = null
                                    rootSyncError.value = ""
                                    rootSyncedAt.value = 0L
                                }.onFailure { toast(it.message.orEmpty()) }
                            },
                        )
                    }
                },
            ) {
                EditorField(label = uiText(R.string.execution_su_path), hint = uiText(R.string.execution_su_path_hint),
                    state = path)
                Text(
                    uiText(R.string.execution_su_path_description),
                    style = moduleBodyTextStyle(),
                    color = moduleSecondaryTextColor(),
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
        RetainedWindowContent(textDialog.value) { dialog, show, onDismissFinished ->
            val primary = dialog.actions.singleOrNull()
            val coui = isModuleCouiStyle()
            AppWindowDialog(
                show = show, title = dialog.title(), onClose = { textDialog.value = null },
                onDismissFinished = onDismissFinished,
                primaryLabel = primary?.let { uiText(it.first) }, onPrimary = primary?.second,
            ) {
                Text(
                    dialog.content(),
                    style = moduleBodyTextStyle(),
                    color = moduleOnSurfaceColor(),
                )
                if (dialog.actions.size > 1) {
                    ModuleDialogCard {
                        dialog.actions.forEachIndexed { index, (label, action) ->
                            if (coui && index > 0) CouiDivider()
                            ModuleArrowPreference(title = uiText(label), onClick = action)
                        }
                    }
                }
            }
        }
        RetainedWindowContent(editorDialog.value) { editor, show, onDismissFinished ->
            key(editor) { TaskEditorDialog(editor, show, onDismissFinished) }
        }
    }

    @Composable
    private fun TaskEditorDialog(editor: TaskEditor, show: Boolean, onDismissFinished: () -> Unit) {
        val spec = editor.spec
        val autoRead = remember(editor) { if (spec?.autoRead == true) editor.autoReadDrafts() else null }
        val randomRead = editor.values[FIELD_READ_RANDOM] == "true"
        val stopAtGoal = editor.values[AutoReadGoal.ENABLED] == "true"
        val valid = autoRead == null || (autoRead.validDuration(randomRead) &&
            (!stopAtGoal || autoRead.goalMinutes != null))
        val taskTextStyles = MiuixTheme.textStyles.copy(
            body2 = MiuixTheme.textStyles.body2.copy(fontSize = 14.sp, lineHeight = 20.sp),
        )
        val coui = isModuleCouiStyle()
        MiuixTheme(colors = MiuixTheme.colorScheme, textStyles = taskTextStyles) {
            val fields: @Composable () -> Unit = {
                val hintModifier = if (coui) Modifier else Modifier.padding(bottom = 12.dp)
                Text(accountLabel(editor.accountId), style = moduleBodyTextStyle(),
                    color = moduleSecondaryTextColor(), modifier = hintModifier)
                val customDrawTime = editor.values[FIELD_DRAW_CUSTOM_TIME] == "true"
                if (spec?.taskType == "courtyard_care") {
                    Text(
                        text = uiText(R.string.task_courtyard_hint),
                        style = moduleBodyTextStyle(),
                        color = moduleSecondaryTextColor(),
                        modifier = hintModifier,
                    )
                }
                if (spec?.taskType == "yeshe_checkin") {
                    Text(
                        text = uiText(R.string.task_daily_lore_hint),
                        style = moduleBodyTextStyle(),
                        color = moduleSecondaryTextColor(),
                        modifier = hintModifier,
                    )
                }
                if (spec?.rewardTriggered == true) {
                    ModuleSwitchPreference(
                        title = uiText(R.string.task_wish_custom_time),
                        summary = if (customDrawTime) uiText(R.string.task_wish_custom_time_hint)
                            else uiText(R.string.task_wish_trigger),
                        checked = customDrawTime,
                        enabled = !editor.saving,
                        onCheckedChange = { if (!editor.saving) editor.values[FIELD_DRAW_CUSTOM_TIME] = it.toString() },
                        insideMargin = taskEditorRowPadding(),
                    )
                }
                if (autoRead != null) {
                    AutoReadTaskEditor(
                        randomRead = randomRead,
                        stopAtGoal = stopAtGoal,
                        onStopAtGoalChange = { if (!editor.saving) editor.values[AutoReadGoal.ENABLED] = it.toString() },
                        fallbackFixedMinutes = editor.task.durationMinutes,
                        timeOfDay = editor.values[FIELD_TIME].orEmpty(),
                        drafts = autoRead,
                        enabled = !editor.saving,
                        inputTransformation = editor.textInput,
                        onRandomChange = { if (!editor.saving) editor.values[FIELD_READ_RANDOM] = it.toString() },
                        onTimeChange = { if (!editor.saving) editor.values[FIELD_TIME] = it },
                    )
                    ModuleArrowPreference(
                        title = uiText(R.string.auto_read_section_books),
                        summary = if (editor.books.isEmpty()) uiText(R.string.auto_read_books_recent_summary)
                            else editor.books.take(2).joinToString(
                                if (uiContext.resources.configuration.locales[0].language == "zh") "、" else ", ",
                            ) { it.choiceLabel() },
                        insideMargin = taskEditorRowPadding(),
                        enabled = !editor.saving,
                        endActions = {
                            if (editor.books.isNotEmpty()) {
                                ModuleRowValueText(
                                    text = uiText(R.string.auto_read_books_expanded_summary, editor.books.size),
                                    enabled = !editor.saving,
                                )
                            }
                        },
                        onClick = { if (!editor.saving) editor.openBooks() },
                    )
                }
                if (autoRead == null && spec?.merchant != true && (spec?.rewardTriggered != true || customDrawTime)) {
                    TaskTimePicker(
                        label = uiText(R.string.field_time),
                        value = editor.values[FIELD_TIME].orEmpty(),
                        enabled = !editor.saving,
                        onValueChange = { if (!editor.saving) editor.values[FIELD_TIME] = it },
                        minMinutes = when {
                            spec?.taskType == CourtyardCare.TASK_TYPE -> CourtyardCare.MIN_MINUTES
                            else -> 0
                        },
                    )
                }
                if (spec?.taskType == "courtyard_care") {
                    @Composable
                    fun option(field: String, title: Int, hint: Int) {
                        ModuleSwitchPreference(
                            title = uiText(title),
                            summary = uiText(hint),
                            checked = editor.values[field] == "true",
                            enabled = !editor.saving,
                            onCheckedChange = { if (!editor.saving) editor.values[field] = it.toString() },
                            insideMargin = taskEditorRowPadding(),
                        )
                    }
                    option(FIELD_COURTYARD_WATERING, R.string.task_courtyard_watering, R.string.task_courtyard_watering_hint)
                    option(FIELD_COURTYARD_FEEDING, R.string.task_courtyard_feeding, R.string.task_courtyard_feeding_hint)
                    option(FIELD_COURTYARD_RENEW_FLOWERS, R.string.task_courtyard_renew_flowers, R.string.task_courtyard_renew_flowers_hint)
                    option(FIELD_COURTYARD_RENEW_FISH, R.string.task_courtyard_renew_fish, R.string.task_courtyard_renew_fish_hint)
                }
                if (spec?.rewardTriggered == true) {
                    Text(
                        text = uiText(R.string.task_wish_schedule_hint),
                        style = moduleBodyTextStyle(),
                        color = moduleSecondaryTextColor(),
                        modifier = hintModifier,
                    )
                    EditorField(
                        label = uiText(R.string.field_draw_limit),
                        hint = uiText(R.string.field_draw_limit_hint),
                        state = editor.textFields.getValue(FIELD_DRAW_LIMIT),
                        enabled = !editor.saving,
                        inputTransformation = editor.textInput,
                    )
                }
                if (spec?.taskType == "pawn") {
                    PawnMultiSelectEntry(editor)
                }
                if (spec?.merchant == true) {
                    CityDropdown(editor, editor.merchantLoading)
                    TransportDropdown(editor, editor.merchantLoading)
                }
                if (spec != null && spec.blessingOptions.isNotEmpty()) {
                    BlessingChooser(editor, spec)
                }
                if (spec?.merchant == true) {
                    PrincipalSlider(editor)
                }
            }
            AppWindowDialog(
                show = show, title = taskTitle(editor.task.taskType),
                onDismissFinished = onDismissFinished,
                onClose = { if (!editor.saving) editorDialog.value = null },
                dismissEnabled = !editor.saving,
                primaryLabel = uiText(R.string.action_save),
                primaryEnabled = !editor.saving && valid,
                onPrimary = { saveTaskEdits(editor) },
            ) {
                if (coui) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(CouiTaskFieldSpacing),
                    ) { fields() }
                } else {
                    fields()
                }
                RetainedWindowContent(editor.multiOpenLabel.takeIf { show }) { label, pickerShown, pickerDismissed ->
                    key(label) { MultiSelectOverlay(editor, label, pickerShown, pickerDismissed) }
                }
            }
        }
    }

    @Composable
    private fun EditorField(
        label: String,
        hint: String,
        state: TextFieldState,
        maxLines: Int = 1,
        enabled: Boolean = true,
        inputTransformation: InputTransformation? = null,
    ) {
        val coui = isModuleCouiStyle()
        if (!coui) {
            Text(label, style = moduleTitleTextStyle(), color = moduleOnSurfaceColor())
            Spacer(Modifier.height(6.dp))
        }
        ModuleDialogTextField(
            state = state,
            label = hint,
            couiTitle = label,
            enabled = enabled,
            inputTransformation = inputTransformation,
            modifier = Modifier.fillMaxWidth(),
            lineLimits = if (maxLines == 1) TextFieldLineLimits.SingleLine
                else TextFieldLineLimits.MultiLine(maxHeightInLines = maxLines),
        )
        if (!coui) Spacer(Modifier.height(12.dp))
    }

    @Composable
    private fun PawnMultiSelectEntry(editor: TaskEditor) {
        val options = editor.pawnOptions
        val picked = CloudTaskLocalRunner.parseForbiddenPawnPropIds(editor.values[FIELD_PAWN].orEmpty())
        ModuleArrowPreference(
            title = uiText(R.string.field_pawn),
            summary = uiText(R.string.field_pawn_hint),
            insideMargin = taskEditorRowPadding(),
            enabled = !editor.saving,
            endActions = {
                ModuleRowValueText(
                    text = modulePawnSelectionSummary(uiContext, options, picked),
                    enabled = !editor.saving,
                )
            },
            onClick = {
                if (!editor.saving) {
                    editor.selectionDraft.clear()
                    editor.selectionDraft.addAll(picked)
                    editor.multiOpenLabel = FIELD_PAWN
                }
            },
        )
    }

    @Composable
    private fun ChoiceDropdownField(
        title: String,
        summary: String,
        value: String,

        emptyLabel: String,
        choices: List<DropdownChoice>,
        enabled: Boolean,
        unknownLabel: String = value.ifBlank { emptyLabel },
        onSelect: (String) -> Unit,
    ) {
        val focusManager = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val known = choices.any { it.value == value }
        if (isModuleCouiStyle()) {
            val anchor = rememberCouiMenuAnchor()
            var expanded by remember { mutableStateOf(false) }
            val canOpen = enabled && choices.isNotEmpty()
            val couiColors = CouiPageDefaults.themeColors()
            val selectedLabel = choices.firstOrNull { it.value == value }?.label ?: unknownLabel
            val menuItems = remember(choices, value, unknownLabel, known, enabled) {
                buildList {
                    if (!known) {
                        add(
                            CouiMenuItem<String?>(
                                value = null,
                                text = unknownLabel,
                                selected = true,
                                enabled = false,
                            ),
                        )
                    }
                    choices.forEach { choice ->
                        add(
                            CouiMenuItem<String?>(
                                value = choice.value,
                                text = choice.label,
                                selected = choice.value == value,
                                enabled = enabled,
                            ),
                        )
                    }
                }
            }
            Box(Modifier.fillMaxWidth()) {
                CouiItem(
                    modifier = Modifier.couiMenuAnchor(anchor),
                    enabled = canOpen,
                    contentPadding = CouiDialogRowPadding,
                    title = {
                        CouiText(
                            text = title,
                            kind = CouiTextKind.ItemTitle,
                            color = if (canOpen) couiColors.title else couiColors.disabled,
                        )
                    },
                    summary = summary.takeIf(String::isNotBlank)?.let { text ->
                        {
                            CouiText(
                                text = text,
                                kind = CouiTextKind.ItemSummary,
                                color = if (canOpen) couiColors.summary else couiColors.disabled,
                            )
                        }
                    },
                    onClick = if (canOpen) {
                        {
                            focusManager.clearFocus()
                            keyboard?.hide()
                            anchor.open { expanded = true }
                        }
                    } else null,
                    trailing = { CouiDropdownValue(selectedLabel, canOpen) },
                )
                CouiMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    items = menuItems,
                    onItemClick = { item ->
                        expanded = false
                        item.value?.let(onSelect)
                    },
                    anchor = anchor,
                )
            }
            return
        }
        val entry = DropdownEntry(buildList {
            if (!known) add(DropdownItem(text = unknownLabel, enabled = false, selected = true))
            choices.forEach { choice ->
                add(DropdownItem(text = choice.label, enabled = enabled, selected = choice.value == value, onClick = { onSelect(choice.value) }))
            }
        })
        MiuixTheme(
            colors = MiuixTheme.colorScheme.copy(
                onSurfaceVariantActions = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            ),
            textStyles = MiuixTheme.textStyles,
        ) {
            top.yukonga.miuix.kmp.integration.EntryGlassDropdownPreference(
                entry = entry,
                title = title,
                summary = summary,
                backdrop = LocalModuleSceneBackdrop.current,
                enabled = enabled && choices.isNotEmpty(),
                insideMargin = PaddingValues(vertical = 8.dp),
                sizing = top.yukonga.miuix.kmp.glass.GlassPopupSizing(maxHeight = 320.dp),
                onExpandedChange = { expanded ->
                    if (expanded) { focusManager.clearFocus(); keyboard?.hide() }
                },
            )
        }
        Spacer(Modifier.height(12.dp))
    }

    private fun cityAccepts(
        city: CloudTaskLocalRunner.MerchantCityOption,
        transport: CloudTaskLocalRunner.MerchantTransportOption?,
    ): Boolean = CloudTaskLocalRunner.merchantCityAccepts(city, transport)

    private fun merchantDurationMinutes(
        city: CloudTaskLocalRunner.MerchantCityOption,
        transport: CloudTaskLocalRunner.MerchantTransportOption?,
    ): Long {
        val speed = transport?.speedPercent ?: 0L
        return kotlin.math.ceil(city.baseDurationMinutes * (100.0 - speed) / 100.0).toLong()
    }

    private fun formatMerchantDuration(
        city: CloudTaskLocalRunner.MerchantCityOption,
        transport: CloudTaskLocalRunner.MerchantTransportOption?,
    ): String {
        val minutes = merchantDurationMinutes(city, transport)
        if (minutes < 60L) return uiText(R.string.duration_minutes, minutes)
        val hours = String.format(Locale.US, "%.1f", minutes / 60.0).removeSuffix(".0")
        return uiText(R.string.duration_hours, hours)
    }

    @Composable
    private fun CityDropdown(editor: TaskEditor, loading: Boolean) {

        val selectedTransport = editor.values[FIELD_TRANSPORT].orEmpty()
            .takeIf { it.isNotBlank() && it != MERCHANT_NO_TRANSPORT }
            ?.let { id -> editor.merchantTransports.firstOrNull { it.id == id } }
        val compatible = editor.merchantCities.filter { cityAccepts(it, selectedTransport) }
        val selectedCity = compatible.firstOrNull { it.code == editor.values[FIELD_CITY].orEmpty() }
        ChoiceDropdownField(
            title = uiText(R.string.field_city),
            summary = when {
                loading -> uiText(R.string.merchant_cities_loading)
                selectedCity != null && selectedTransport?.available != false ->
                    uiText(R.string.merchant_estimate, formatMerchantDuration(selectedCity, selectedTransport))
                else -> uiText(R.string.merchant_cities_count, compatible.size)
            },
            value = editor.values[FIELD_CITY].orEmpty(),
            emptyLabel = uiText(R.string.selection_none),
            choices = compatible.map { DropdownChoice(it.code, it.label) },
            enabled = !editor.saving,
            onSelect = { code ->
                if (editor.saving) return@ChoiceDropdownField
                editor.values[FIELD_CITY] = code
                val city = compatible.firstOrNull { it.code == code } ?: return@ChoiceDropdownField
                val current = editor.merchantTransports.firstOrNull {
                    it.id == editor.values[FIELD_TRANSPORT].orEmpty()
                }

                if (current != null && !cityAccepts(city, current)) {
                    editor.values[FIELD_TRANSPORT] = ""
                }
            },
        )
    }

    @Composable
    private fun TransportDropdown(editor: TaskEditor, loading: Boolean) {
        val selectedCity = editor.merchantCities.firstOrNull {
            it.code == editor.values[FIELD_CITY].orEmpty()
        }
        // 车马列表始终展示全部已拥有项，否则陆路配置会隐藏海船，玩家无法切换到海路。
        // 选择与当前城池不兼容的车马后，下面的 onSelect 会清空城池并重新展示兼容城池。
        val compatible = CloudTaskLocalRunner.merchantTransportChoices(editor.merchantTransports, selectedCity)

        val id = editor.values[FIELD_TRANSPORT].orEmpty().ifBlank { MERCHANT_NO_TRANSPORT }
        val selected = editor.merchantTransports.firstOrNull { it.id == id }
        fun label(option: CloudTaskLocalRunner.MerchantTransportOption): String =
            option.rentalUses?.let { uiText(R.string.merchant_rental_remaining, option.label, it) } ?: option.label
        ChoiceDropdownField(
            title = uiText(R.string.field_transport),
            summary = when {
                loading -> uiText(R.string.merchant_transports_loading)
                editor.restoredTransport == id -> uiText(R.string.merchant_rental_fallback,
                    selected?.label ?: uiText(R.string.merchant_on_foot), editor.principalScale().upper)
                selected?.rentalUses == 0L -> uiText(R.string.merchant_rental_depleted)
                selected?.available == true -> uiText(R.string.merchant_transport_stats, selected.speedPercent, selected.carryingCapacity)
                id == MERCHANT_NO_TRANSPORT -> uiText(R.string.merchant_transport_capacity_only, editor.merchantNoTransportCapacity)
                else -> uiText(R.string.merchant_transports_count, compatible.size)
            },
            value = id,
            unknownLabel = selected?.let(::label) ?: id,
            emptyLabel = uiText(R.string.merchant_transport_none),
            choices = listOf(DropdownChoice(MERCHANT_NO_TRANSPORT, uiText(R.string.merchant_transport_none))) +
                compatible.map { DropdownChoice(it.id, label(it)) },
            enabled = !editor.saving && !loading && editor.merchantOptions != null,
            onSelect = { newId ->
                if (editor.saving || newId == id) return@ChoiceDropdownField
                val options = editor.merchantOptions ?: return@ChoiceDropdownField
                editor.restoredTransport = null
                selectMerchantTransport(editor.values, options, newId.toLong())
            },
        )
    }

    @Composable
    private fun PrincipalSlider(editor: TaskEditor) {
        val scale = editor.principalScale()
        val amount = scale.clamp(editor.values[FIELD_PRINCIPAL]?.toLongOrNull() ?: 0L)
        val muted = moduleSecondaryTextColor()
        val coui = isModuleCouiStyle()
        val enabled = !editor.saving && scale.enabled
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(if (coui) CouiDialogRowPadding else PaddingValues(vertical = 6.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    uiText(R.string.field_principal),
                    style = moduleTitleTextStyle(),
                    color = if (coui && !enabled) moduleDisabledTextColor() else moduleOnSurfaceColor(),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    when {
                        !scale.enabled && amount <= 0L -> uiText(R.string.merchant_capacity_unknown)
                        amount <= 0L -> uiText(R.string.merchant_reuse_previous)
                        else -> amount.toString()
                    },
                    style = if (coui) rememberCouiTextStyle(CouiTextKind.ItemValue) else moduleBodyTextStyle(),
                    color = if (coui && !enabled) moduleDisabledTextColor() else muted,
                )
            }
            ModuleSlider(
                value = scale.fractionFor(amount),
                onValueChange = { fraction ->
                    if (enabled) editor.values[FIELD_PRINCIPAL] = scale.amountFor(fraction).toString()
                },
                valueRange = 0f..1f,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().semantics {
                    contentDescription = uiText(R.string.field_principal)
                    stateDescription = when {
                        !scale.enabled && amount <= 0L -> uiText(R.string.merchant_capacity_unknown)
                        amount <= 0L -> uiText(R.string.merchant_reuse_previous)
                        else -> uiText(R.string.merchant_principal_amount, amount)
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (scale.enabled) uiText(R.string.merchant_principal_limit, scale.upper, scale.lower)
                else uiText(R.string.merchant_capacity_hint),
                style = moduleFieldHintTextStyle(),
                color = muted,
            )
        }
        if (!coui) Spacer(Modifier.height(12.dp))
    }

    @Composable
    private fun BlessingChooser(editor: TaskEditor, spec: CloudAutomationTaskSpec) {
        val options = spec.blessingOptions
        val selected = editor.values[FIELD_BLESSING].orEmpty()
        ChoiceDropdownField(
            title = uiText(R.string.field_blessing),
            summary = if (spec.merchant && selected.isNotBlank()) {
                uiText(R.string.merchant_blessing_hint)
            } else options.joinToString("/") { blessingLabel(it) },
            value = selected,
            emptyLabel = blessingLabel(""),
            choices = options.map { DropdownChoice(it, blessingLabel(it)) },
            enabled = !editor.saving,
            onSelect = { if (!editor.saving) editor.values[FIELD_BLESSING] = it },
        )
    }

    @Composable
    private fun MultiSelectOverlay(editor: TaskEditor, label: String, show: Boolean, onDismissFinished: () -> Unit) {
        val books = label == FIELD_BOOKS
        val picked = editor.selectionDraft
        LaunchedEffect(editor, label) {
            if (books || editor.pawnLoading || editor.pawnLoaded) return@LaunchedEffect
            editor.pawnLoading = true
            runBg(
                work = { fetchPawnOptions(editor.accountId, editor.task.accountGeneration) },
                then = { (updated, error) ->
                    if (editorDialog.value !== editor) return@runBg
                    editor.pawnOptions = updated
                    editor.pawnLoaded = error == null
                    if (error != null) toast(uiText(R.string.toast_pawn_partial, error))
                },
                onFinish = { editor.pawnLoading = false },
            )
        }

        AppWindowDialog(
            title = uiText(if (books) R.string.auto_read_section_books else R.string.field_pawn),
            show = show,
            onDismissFinished = onDismissFinished,
            dismissEnabled = !editor.saving,
            onClose = { if (!editor.saving) editor.multiOpenLabel = null },
            primaryLabel = uiText(R.string.action_done),
            primaryEnabled = !editor.saving,
            onPrimary = {
                if (!editor.saving && editor.multiOpenLabel == label) {
                    if (books) {
                        editor.confirmBooks()
                    } else {
                        editor.values[label] = picked.sortedWith(compareBy({ it.toLongOrNull() ?: Long.MAX_VALUE }, { it }))
                            .joinToString(",")
                        editor.multiOpenLabel = null
                    }
                }
            },
        ) {
            if (books) {
                ReadingBookList(editor, show)
            } else {
                val options = editor.pawnOptions
                val count = options.count { it.value in picked }
                val status = when {
                    options.isEmpty() && editor.pawnLoading -> uiText(R.string.pawn_loading)
                    options.isEmpty() -> uiText(R.string.pawn_empty)
                    editor.pawnLoading -> uiText(R.string.pawn_status_count_syncing, count, options.size)
                    else -> uiText(R.string.pawn_status_count, count, options.size)
                }
                MultiSelectDialogBody(
                    options = options,
                    picked = picked,
                    enabled = !editor.saving,
                    hint = uiText(R.string.pawn_protection_hint),
                    statusText = status,
                    emptyText = uiText(if (editor.pawnLoading) R.string.pawn_loading else R.string.pawn_empty_detail),
                    optionHint = { modulePawnOptionHint(uiContext, it) },
                )
            }
        }
    }

    @Composable
    private fun ReadingBookList(editor: TaskEditor, show: Boolean) {
        var reload by remember { mutableStateOf(0) }
        var status by remember { mutableStateOf<Int?>(R.string.auto_read_books_loading) }
        val cancellation = remember(editor, show, reload) { TaskCancellation() }
        DisposableEffect(cancellation) { onDispose { cancellation.cancel() } }
        LaunchedEffect(cancellation) {
            if (!show) return@LaunchedEffect
            status = R.string.auto_read_books_loading
            val result = withContext(Dispatchers.IO) {
                runCatching { cancellation.run { fetchRecentBooks(editor) } }
            }
            if (editorDialog.value !== editor || editor.multiOpenLabel != FIELD_BOOKS) return@LaunchedEffect
            status = result.fold(
                onSuccess = { recent ->
                    editor.choices = ReadingBookChoices(recent, editor.books + editor.draftBooks())
                    if (recent.isEmpty()) R.string.auto_read_books_empty else null
                },
                onFailure = { R.string.auto_read_books_error },
            )
        }
        val picked = editor.selectionDraft
        val canReload = status == R.string.auto_read_books_empty || status == R.string.auto_read_books_error
        MultiSelectDialogBody(
            options = editor.choices?.options.orEmpty(),
            picked = picked,
            enabled = show && !editor.saving,
            hint = uiText(R.string.auto_read_books_hint, RECENT_BOOK_COUNT),
            statusText = status?.let { uiText(it) } ?: uiText(R.string.auto_read_books_expanded_summary, picked.size),
            emptyText = "",
            onRetry = if (canReload) ({ reload++ }) else null,
        )
    }

    private fun showPendingNotificationPermission() {
        if (hasOpenOverlay()) return
        val channelId = com.reamicro.fix.notification.ModuleNotificationPermission.takePendingChannel(this) ?: return
        textDialog.value = TextDialogUi(
            title = { uiText(R.string.notification_permission_title) },
            content = { uiText(R.string.notification_permission_explanation) },
            actions = listOf(R.string.notification_permission_enable to {
                textDialog.value = null
                requestNotificationPermission(channelId)
            }),
        )
    }

    private fun hasOpenOverlay(): Boolean =
        textDialog.value != null || editorDialog.value != null || suPathDialog.value != null ||
            rootModuleDialog.value || rootConfirmation.value != null || recordsDeleteConfirmation || accountsUi.open

    private fun updateNotificationStyleConfig(next: NotificationStyleConfig) {
        notificationStyleConfig = next
        NotificationStyleStore.write(applicationContext, next)
        notificationCapabilities = NotificationStyleStore.inspectCapabilities(applicationContext)
    }

    private fun notifyUnsupportedNotificationStyle(style: NotificationStyle) {
        val messageRes = when (style) {
            NotificationStyle.LIVE_ACTIVITY -> R.string.toast_notification_live_unsupported
            NotificationStyle.MI_ISLAND -> R.string.toast_notification_island_unsupported
            NotificationStyle.STANDARD -> return
        }
        toast(uiText(messageRes))
    }

    private fun openPromotedNotificationSettings() {
        val intent = LiveNotificationRenderer.promotionSettingsIntent(this)
        if (intent == null) {
            toast(uiText(R.string.toast_notification_live_unsupported))
            return
        }
        runCatching { startActivity(intent) }.onFailure { requestNotificationPermission() }
    }

    private fun sendProgressPreviewNotification(taskType: String?, transport: MerchantTransport) {
        val sent = if (taskType == null) LiveNotificationRenderer.sendProgressPreview(applicationContext)
            else LiveNotificationRenderer.sendTaskProgressPreview(applicationContext, taskType, transport)
        if (sent) {
            toast(uiText(R.string.toast_notification_test_sent))
        } else {
            toast(uiText(R.string.permission_notification_denied))
        }
    }

    private fun sendResultPreviewNotification(taskType: String?, merchantResult: MerchantPreviewResult) {
        runBg(work = {
            LiveNotificationRenderer.sendResultPreview(applicationContext, taskType ?: WishResultPreview.TASK_TYPE, merchantResult)
        }, then = { sent ->
            toast(uiText(if (sent) R.string.toast_notification_test_sent else R.string.permission_notification_denied))
        })
    }

    private fun requestNotificationPermission(channelId: String? = null) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            (!uiPrefBoolean(KEY_NOTIFICATION_PERMISSION_REQUESTED) ||
                shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            writeUiPref(KEY_NOTIFICATION_PERMISSION_REQUESTED, true)
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            runCatching {
                val channelSettings = channelId != null && CloudTaskNotifications.hasPermission(this) &&
                    getSystemService(android.app.NotificationManager::class.java)?.areNotificationsEnabled() == true
                startActivity(Intent(if (channelSettings) android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                    else android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
                    .apply { if (channelSettings) putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, channelId) })
            }.onFailure { toast(uiText(R.string.error_open_settings)) }
        }
    }

    private fun hideRecentTaskEnabled(): Boolean = uiPrefBoolean(KEY_HIDE_RECENT_TASK)

    private fun uiPrefBoolean(key: String, defValue: Boolean = false): Boolean =
        getSharedPreferences(UI_PREFS, MODE_PRIVATE).getBoolean(key, defValue)

    private fun writeUiPref(key: String, value: Boolean) {
        getSharedPreferences(UI_PREFS, MODE_PRIVATE).edit().putBoolean(key, value).apply()
    }

    private fun buildTimeText(): String =
        runCatching {
            SimpleDateFormat("yyyy-MM-dd HH:mm", uiContext.resources.configuration.locales[0]).format(Date(BuildConfig.BUILD_TIME))
        }.getOrDefault(uiText(R.string.status_unknown))

    private fun openUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(intent) }
            .onFailure { toast(uiText(R.string.error_open_link)) }
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(applicationContext, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun <T> runBg(work: () -> T, then: (T) -> Unit, onFinish: () -> Unit = {}) {
        uiRefreshScope.launch {
            runModuleOperation(
                work = { withContext(Dispatchers.IO) { work() } },
                onSuccess = then,
                onFailure = { error -> toast(error.message ?: error.javaClass.simpleName) },
                onFinish = onFinish,
            )
        }
    }

    private fun resultLabel(result: String): String = when (result) {
        "success" -> uiText(R.string.result_success)
        "failed" -> uiText(R.string.result_failed)
        "paused" -> uiText(R.string.result_paused)
        "skipped" -> uiText(R.string.result_skipped)
        "" -> uiText(R.string.status_unknown)
        else -> result
    }

    private fun taskTitle(taskType: String): String = when (taskType) {
            "yeshe_checkin" -> uiText(R.string.task_daily_lore)
            "yeshe_draw_card" -> uiText(R.string.task_auto_wish)
            "cloud_auto_read" -> uiText(R.string.task_auto_read)
            "traveling_merchant" -> uiText(R.string.task_merchant)
            "pawn" -> uiText(R.string.task_pawn)
            "courtyard_care" -> uiText(R.string.task_courtyard)
            else -> taskType
        }

    private fun blessingLabel(type: String): String = when (type.trim().uppercase(Locale.ROOT)) {
        "LUCK" -> uiText(R.string.blessing_luck)
        "SAFETY" -> uiText(R.string.blessing_safety)
        "WEALTH" -> uiText(R.string.blessing_wealth)
        "" -> uiText(R.string.blessing_none)
        else -> type
    }

    private fun specOf(taskType: String): CloudAutomationTaskSpec? =
        LOCAL_AUTOMATION_TASKS.firstOrNull { it.taskType == taskType }

    private fun versionLine(): String =
        "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    private fun formatTime(at: Long): String =
        if (at <= 0L) uiText(R.string.status_unscheduled) else SimpleDateFormat("MM-dd HH:mm", uiContext.resources.configuration.locales[0]).format(Date(at))

    private fun formatDateTime(at: Long): String =
        SimpleDateFormat("MM-dd HH:mm:ss", uiContext.resources.configuration.locales[0]).format(Date(at))

    private fun dayLabel(at: Long): String {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { timeInMillis = at }
        if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR)) {
            when (now.get(Calendar.DAY_OF_YEAR) - target.get(Calendar.DAY_OF_YEAR)) {
                0 -> return uiText(R.string.day_today)
                1 -> return uiText(R.string.day_yesterday)
            }
            return SimpleDateFormat("MM-dd", uiContext.resources.configuration.locales[0]).format(Date(at))
        }
        return SimpleDateFormat("yyyy-MM-dd", uiContext.resources.configuration.locales[0]).format(Date(at))
    }

    private fun formatClock(at: Long): String =
        SimpleDateFormat("HH:mm", uiContext.resources.configuration.locales[0]).format(Date(at))

    private data class TaskRow(
        val accountId: String,
        val task: LocalTask,
        val spec: CloudAutomationTaskSpec?,
        val subtitle: String,
        val effectiveNextRunAt: Long,
    )

    private data class RecordDeletionResult(val deletedKeys: Set<String>, val count: Int, val error: Throwable?)

    private data class UiData(
        val records: List<Pair<String, LocalTaskRecord>>,
        val tasks: List<TaskRow>,
        val accounts: List<LocalTaskAccount>,
        val rootEnabled: Boolean,
        val overview: String,
        val notifications: String,
        val logs: String,
        val notificationRecords: List<NotificationRecord>,
        val moduleLogs: List<ModuleLogEntry>,
        val logFilePath: String?,
    )

    private data class TextDialogUi(
        val title: () -> String,
        val content: () -> String,
        val actions: List<Pair<Int, () -> Unit>> = emptyList(),
    )

    private class TaskEditor(
        val accountId: String,
        val task: LocalTask,
        val spec: CloudAutomationTaskSpec?,
    ) {
        var saving by mutableStateOf(false)
        val values = mutableStateMapOf<String, String>()
        val textInput = InputTransformation { if (saving) revertAllChanges() }

        val textFields = mutableStateMapOf<String, TextFieldState>()
        var pawnOptions by mutableStateOf(emptyList<MultiSelectOption>())
        var pawnLoading by mutableStateOf(false)
        var pawnLoaded = false

        var merchantOptions by mutableStateOf<CloudTaskLocalRunner.MerchantOptionsFetch?>(null)
        val merchantCities get() = merchantOptions?.cities.orEmpty()
        val merchantTransports get() = merchantOptions?.transports.orEmpty()
        val merchantNoTransportCapacity get() = merchantOptions?.noTransportCapacity ?: 0L
        var restoredTransport: String? by mutableStateOf(null)

        fun principalScale(): MerchantPrincipalScale {
            val id = values[FIELD_TRANSPORT]?.toLongOrNull() ?: 0L
            val capacity = merchantOptions?.capacityFor(id) ?: 0L
            return MerchantPrincipalScale(MerchantTransport.MIN_PRINCIPAL, capacity)
        }

        var merchantLoading: Boolean by mutableStateOf(false)

        val selectionDraft = mutableStateListOf<String>()
        var multiOpenLabel: String? by mutableStateOf(null)
        var books by mutableStateOf(task.books)
        var choices by mutableStateOf<ReadingBookChoices?>(null)

        fun openBooks(draft: List<LocalTaskBook> = books) {
            choices = ReadingBookChoices(emptyList(), if (books === draft) books else books + draft)
            selectionDraft.clear()
            selectionDraft.addAll(draft.choiceIds())
            multiOpenLabel = FIELD_BOOKS
        }

        fun draftBooks(): List<LocalTaskBook> = checkNotNull(choices).selected(selectionDraft)

        fun confirmBooks() {
            books = draftBooks()
            multiOpenLabel = null
        }

        fun autoReadDrafts(): AutoReadEditorDrafts = AutoReadEditorDrafts(
            fixedState = textFields.getValue(FIELD_DURATION),
            minState = textFields.getValue(FIELD_READ_MIN),
            maxState = textFields.getValue(FIELD_READ_MAX),
            goalState = textFields.getValue(AutoReadGoal.MINUTES),
        )

        fun saveDraft(): Bundle = Bundle().apply {
            putString("account", accountId)
            putString("task", task.taskType)
            putString("generation", task.accountGeneration)
            putLong("configuration", task.configUpdatedAt)
            putBundle("fields", Bundle().apply {
                values.forEach { (key, value) -> putString(key, textFields[key]?.text?.toString() ?: value) }
            })
            if (spec?.autoRead == true) {
                putString("selectedBooks", books.toTaskBooksJson().toString())
                if (multiOpenLabel == FIELD_BOOKS) putString("bookSelection", draftBooks().toTaskBooksJson().toString())
            }
            if (multiOpenLabel == FIELD_PAWN) {
                putBoolean("pawnOpen", true)
                putStringArrayList("pawnSelection", ArrayList(selectionDraft))
            }
        }
    }

    private data class DropdownChoice(val value: String, val label: String)

    private companion object {
        const val LOG_TAG = "ReaMicroMain"
        const val STATE_TAB = "selectedTab"
        const val STATE_TASK_EDITOR = "taskEditorDraft"
        const val STATE_RECORD_ACCOUNT = "recordsAccount"
        const val STATE_TASK_ACCOUNT = "tasksAccount"
        const val STATE_RECORD_SELECTION = "recordSelectionActive"
        const val STATE_SELECTED_RECORDS = "selectedRecordKeys"
        const val KEY_NOTIFICATION_PERMISSION_REQUESTED = "notification_permission_requested"

        const val KEY_HIDE_RECENT_TASK = "hideRecentTask"

        const val KEY_SWIPE_BACK = "swipeBack"
        const val KEY_PREDICTIVE_BACK = "predictiveBack"

        const val MODULE_PACKAGE = "com.reamicro.fix"
        const val MAIN_ACTIVITY_CLASS = "com.reamicro.fix.ui.ModuleMainActivity"

        const val GITHUB_REPO_URL = "https://github.com/YGHFv/ReaMicro-Extend"
        const val QQ_GROUP_URL = "https://qm.qq.com/q/6yhxHOVvzy"

        const val TAB_RECORDS = 0
        const val TAB_TASKS = 1
        const val TAB_CONFIG = 2
        const val TAB_ABOUT = 3
        val TAB_TITLE_RES = listOf(R.string.tab_records, R.string.tab_tasks, R.string.tab_settings, R.string.tab_about)
        // Solid symbols preserve a consistent weight across the main navigation bar.
        val TAB_ICONS = listOf(MiuixIcons.Symbol.Recent, MiuixIcons.Symbol.Tasks, MiuixIcons.Symbol.AppSettings, ModuleInfoFillSymbol)
            .map { it.toImageVector() }

        val LIGHT_WINDOW_BG = lightColorScheme().surface.toArgb()
        val DARK_WINDOW_BG = darkColorScheme().surface.toArgb()

        const val FIELD_TIME = "timeOfDay"
        const val FIELD_DURATION = "durationMinutes"
        const val FIELD_READ_RANDOM = AutoReadDuration.RANDOM
        const val FIELD_READ_MIN = AutoReadDuration.MIN
        const val FIELD_READ_MAX = AutoReadDuration.MAX
        const val FIELD_BOOKS = "books"
        const val FIELD_DRAW_LIMIT = "dailyDrawLimit"
        const val FIELD_DRAW_CUSTOM_TIME = "drawAtCustomTime"
        const val FIELD_COURTYARD_WATERING = LocalTaskStore.KEY_COURTYARD_WATERING
        const val FIELD_COURTYARD_FEEDING = LocalTaskStore.KEY_COURTYARD_FEEDING
        const val FIELD_COURTYARD_RENEW_FLOWERS = LocalTaskStore.KEY_COURTYARD_RENEW_FLOWERS
        const val FIELD_COURTYARD_RENEW_FISH = LocalTaskStore.KEY_COURTYARD_RENEW_FISH
        const val FIELD_PAWN = "forbiddenPawnPropIds"
        const val FIELD_CITY = "merchantCityCode"
        const val FIELD_PRINCIPAL = "merchantPrincipal"
        const val FIELD_TRANSPORT = "merchantTransportId"

        const val MERCHANT_NO_TRANSPORT = "0"

        const val FIELD_BLESSING = "blessingType"
    }
}
