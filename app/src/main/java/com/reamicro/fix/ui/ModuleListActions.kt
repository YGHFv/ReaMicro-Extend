package com.reamicro.fix.ui

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiNavigationFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.menu.CouiMenuAnchor
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu as CouiMenu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.TopAppBarButton as CouiTopAppBarButton
import com.reamicro.fix.R
import com.reamicro.fix.cloud.local.LocalTaskAccount
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.integration.ScaffoldGlassIconMenu
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CouiToolbarButton(
    onClick: () -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val renderer = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching { CouiFloatingRenderer() }.getOrNull()
        } else {
            null
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && renderer != null) {
        CouiTopAppBarButton(
            modifier = modifier.semantics {
                role = Role.Button
                contentDescription = description
                if (!enabled) disabled()
            },
            onClick = onClick,
            enabled = enabled,
            renderer = renderer,
        ) {
            content()
        }
    } else {
        val source = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .size(40.dp)
                .clip(CircleShape)
                .couiNavigationFeedback(dark = CouiTheme.isDark, interactionSource = source)
                .clickable(
                    enabled = enabled,
                    interactionSource = source,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = description,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

@Composable
internal fun OpticallyAlignedToolbarIcon(
    symbol: VariableSymbol,
    opticalSpec: SymbolOpticalSpec,
    description: String,
    iconSize: Dp,
    tint: Color,
    mirrorRtl: Boolean = false,
    extraModifier: Modifier = Modifier,
) {
    Icon(
        painter = rememberSymbolPainter(symbol, weight = opticalSpec.weight, defaultSize = iconSize),
        contentDescription = description.takeIf { it.isNotBlank() },
        modifier = Modifier
            .size(iconSize)
            .then(extraModifier)
            .graphicsLayer {
                val mirror = if (mirrorRtl) -1f else 1f
                scaleX = mirror * opticalSpec.scale
                scaleY = opticalSpec.scale
                translationX = size.width * opticalSpec.offsetXFraction * mirror
                translationY = size.height * opticalSpec.offsetYFraction
            },
        tint = tint,
    )
}

@Composable
internal fun ModuleToolbarAction(
    icon: ModuleActionIcon,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    canActivate: Boolean = enabled,
    tint: Color = Color.Unspecified,
    popupAnchor: GlassPopupAnchor? = null,
    couiAnchor: CouiMenuAnchor? = null,
) {
    val active = enabled && canActivate
    if (isModuleCouiToolbarStyle()) {
        val scheme = CouiTheme.colorScheme
        val resolvedTint = when {
            !active -> scheme.onSurface.copy(alpha = 0.34f)
            tint != Color.Unspecified -> tint
            else -> scheme.onSurface
        }
        val couiVector = icon.couiImageVectorOrNull()
        CouiToolbarButton(
            onClick = { if (active) onClick() },
            description = description,
            enabled = active,
            modifier = modifier.then(if (couiAnchor != null) Modifier.couiMenuAnchor(couiAnchor) else Modifier),
        ) {
            if (couiVector != null) {
                CouiIcon(
                    imageVector = couiVector,
                    contentDescription = description,
                    modifier = Modifier.size(24.dp),
                    tint = resolvedTint,
                )
            } else {
                OpticallyAlignedToolbarIcon(
                    symbol = icon.symbol,
                    opticalSpec = icon.opticalSpec,
                    description = description,
                    iconSize = 26.dp,
                    tint = resolvedTint,
                )
            }
        }
        return
    }
    val resolvedTint = if (tint != Color.Unspecified) tint else MiuixTheme.colorScheme.onSurface
    val glass = useModuleGlassTopBar()
    // Match DeskClock bottom bar & delete bar icons (28.dp box / ~21.dp visual glyph) across both top bar styles.
    val iconSize = ModuleDeskClockBarSpec.IconSize
    val buttonSize = GlassTopAppBarDefaults.ButtonSize
    val disabledGlass = glass && !active
    val actionModifier = modifier.semantics {
        role = Role.Button
        if (!active) disabled()
    }
    val guardedClick = { if (active) onClick() }
    val content = @Composable {
        OpticallyAlignedToolbarIcon(
            symbol = icon.symbol,
            opticalSpec = icon.opticalSpec,
            description = description,
            iconSize = iconSize,
            tint = if (active) resolvedTint else MiuixTheme.colorScheme.disabledOnSurface,
            extraModifier = popupAnchor?.let { Modifier.glassPopupAnchorContent(it) } ?: Modifier,
        )
    }
    // Share identical 44.dp alignment wrapper with SubpageBackButton so left/right icons align cleanly.
    Box(
        modifier = Modifier.sizeIn(minWidth = buttonSize, minHeight = buttonSize).then(
            if (disabledGlass) Modifier
                .focusProperties { canFocus = false }
                .onPreviewKeyEvent { true }
                .clearAndSetSemantics {
                    role = Role.Button
                    contentDescription = description
                    disabled()
                }
            else Modifier,
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (glass) {
            // RC6 GlassIconButton always installs an enabled clickable. Cancel an existing
            // press when disabling and keep its anchor modifier on the actual button surface.
            key(disabledGlass) {
                GlassIconButton(
                    onClick = guardedClick,
                    modifier = actionModifier.then(
                        popupAnchor?.let { Modifier.glassPopupAnchor(it, cornerRadius = buttonSize / 2) } ?: Modifier,
                    ),
                    size = buttonSize,
                    content = content,
                )
            }
            if (disabledGlass) {
                // The last sibling takes the hit path away from the upstream clickable.
                // Unconsumed events still allow the parent page to scroll.
                Box(Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent()
                    }
                })
            }
        } else {
            IconButton(
                onClick = guardedClick,
                modifier = actionModifier,
                enabled = active,
                content = content,
            )
        }
    }
}

@Composable
internal fun ModuleTaskSortAction(
    mode: ModuleTaskSort,
    onSelect: (ModuleTaskSort) -> Unit,
    enabled: Boolean,
    canActivate: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(enabled, canActivate) { if (!enabled || !canActivate) expanded = false }
    LaunchedEffect(expanded) { onExpandedChange(expanded) }
    val select: (ModuleTaskSort) -> Unit = {
        expanded = false
        onSelect(it)
    }
    val manual = stringResource(R.string.task_sort_manual)
    val enabledFirst = stringResource(R.string.task_sort_enabled_first)
    if (isModuleCouiToolbarStyle()) {
        val couiAnchor = rememberCouiMenuAnchor()
        val items = remember(manual, enabledFirst, mode) {
            listOf(
                CouiMenuItem(ModuleTaskSort.Manual, manual, selected = mode == ModuleTaskSort.Manual),
                CouiMenuItem(ModuleTaskSort.EnabledFirst, enabledFirst, selected = mode == ModuleTaskSort.EnabledFirst),
            )
        }
        Box {
            ModuleToolbarAction(
                icon = ModuleActionIcon.Sort,
                description = stringResource(R.string.task_sort_title),
                onClick = { couiAnchor.open { expanded = true } },
                couiAnchor = couiAnchor,
                enabled = enabled,
                canActivate = canActivate,
            )
            CouiMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                items = items,
                anchor = couiAnchor,
                onItemClick = { select(it.value) },
            )
        }
        return
    }
    val anchor = rememberGlassPopupAnchor()
    val glass = useModuleGlassTopBar()
    Box {
        ModuleToolbarAction(
            icon = ModuleActionIcon.Sort,
            description = stringResource(R.string.task_sort_title),
            onClick = { expanded = !expanded },
            popupAnchor = if (glass) anchor else null,
            enabled = enabled,
            canActivate = canActivate,
        )
        if (!glass) {
            OverlayListPopup(
                show = expanded,
                alignment = PopupPositionProvider.Align.End,
                onDismissRequest = { expanded = false },
            ) {
                ListPopupColumn {
                    DropdownImpl(
                        text = manual,
                        optionSize = 2,
                        index = 0,
                        isSelected = mode == ModuleTaskSort.Manual,
                        onSelectedIndexChange = { select(ModuleTaskSort.Manual) },
                    )
                    DropdownImpl(
                        text = enabledFirst,
                        optionSize = 2,
                        index = 1,
                        isSelected = mode == ModuleTaskSort.EnabledFirst,
                        onSelectedIndexChange = { select(ModuleTaskSort.EnabledFirst) },
                    )
                }
            }
        }
    }
    if (glass) {
        val entries = listOf(
            DropdownEntry(
                items = listOf(
                    DropdownItem(
                        text = manual,
                        selected = mode == ModuleTaskSort.Manual,
                        onClick = { select(ModuleTaskSort.Manual) },
                    ),
                    DropdownItem(
                        text = enabledFirst,
                        selected = mode == ModuleTaskSort.EnabledFirst,
                        onClick = { select(ModuleTaskSort.EnabledFirst) },
                    ),
                ),
            ),
        )
        ScaffoldGlassIconMenu(
            show = expanded,
            anchor = anchor,
            onDismissRequest = { expanded = false },
            backdrop = LocalModuleSceneBackdrop.current,
            entries = entries,
            anchorContent = {
                OpticallyAlignedToolbarIcon(
                    symbol = ModuleActionIcon.Sort.symbol,
                    opticalSpec = ModuleActionIcon.Sort.opticalSpec,
                    description = "",
                    iconSize = ModuleDeskClockBarSpec.IconSize,
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            },
        )
    }
}

@Composable
internal fun ModuleAccountFilterAction(
    accounts: List<LocalTaskAccount>,
    selectedAccountId: String?,
    onSelectAccount: (String?) -> Unit,
    onManageAccounts: () -> Unit,
    enabled: Boolean,
    canActivate: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(enabled, canActivate) { if (!enabled || !canActivate) expanded = false }
    LaunchedEffect(expanded) { onExpandedChange(expanded) }
    val allLabel = stringResource(R.string.accounts_all)
    val manageLabel = stringResource(R.string.accounts_manage)
    val select: (String?) -> Unit = { id ->
        expanded = false
        onSelectAccount(id)
    }
    if (isModuleCouiToolbarStyle()) {
        val couiAnchor = rememberCouiMenuAnchor()
        val manageSentinel = "__manage__"
        val items = remember(accounts, selectedAccountId, allLabel, manageLabel) {
            buildList {
                add(CouiMenuItem<String?>(null, allLabel, selected = selectedAccountId == null))
                accounts.forEach { account ->
                    add(CouiMenuItem<String?>(account.id, account.label, selected = selectedAccountId == account.id))
                }
                add(CouiMenuItem<String?>(manageSentinel, manageLabel, dividerBefore = true))
            }
        }
        Box {
            ModuleToolbarAction(
                icon = ModuleActionIcon.Accounts,
                description = stringResource(R.string.accounts_filter),
                onClick = { couiAnchor.open { expanded = true } },
                couiAnchor = couiAnchor,
                enabled = enabled,
                canActivate = canActivate,
            )
            CouiMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                items = items,
                anchor = couiAnchor,
                onItemClick = { item ->
                    if (item.value == manageSentinel) {
                        expanded = false
                        onManageAccounts()
                    } else {
                        select(item.value)
                    }
                },
            )
        }
        return
    }
    val anchor = rememberGlassPopupAnchor()
    val glass = useModuleGlassTopBar()
    Box {
        ModuleToolbarAction(
            icon = ModuleActionIcon.Accounts,
            description = stringResource(R.string.accounts_filter),
            onClick = { expanded = !expanded },
            popupAnchor = if (glass) anchor else null,
            enabled = enabled,
            canActivate = canActivate,
        )
        if (!glass) {
            val optionCount = accounts.size + 2
            OverlayListPopup(
                show = expanded,
                alignment = PopupPositionProvider.Align.End,
                onDismissRequest = { expanded = false },
            ) {
                ListPopupColumn {
                    DropdownImpl(
                        text = allLabel,
                        optionSize = optionCount,
                        index = 0,
                        isSelected = selectedAccountId == null,
                        onSelectedIndexChange = { select(null) },
                    )
                    accounts.forEachIndexed { idx, account ->
                        DropdownImpl(
                            text = account.label,
                            optionSize = optionCount,
                            index = idx + 1,
                            isSelected = selectedAccountId == account.id,
                            onSelectedIndexChange = { select(account.id) },
                        )
                    }
                    DropdownImpl(
                        text = manageLabel,
                        optionSize = optionCount,
                        index = optionCount - 1,
                        isSelected = false,
                        onSelectedIndexChange = {
                            expanded = false
                            onManageAccounts()
                        },
                    )
                }
            }
        }
    }
    if (glass) {
        val filterItems = buildList {
            add(
                DropdownItem(
                    text = allLabel,
                    selected = selectedAccountId == null,
                    onClick = { select(null) },
                ),
            )
            accounts.forEach { account ->
                add(
                    DropdownItem(
                        text = account.label,
                        selected = selectedAccountId == account.id,
                        onClick = { select(account.id) },
                    ),
                )
            }
        }
        val entries = listOf(
            DropdownEntry(items = filterItems),
            DropdownEntry(
                items = listOf(
                    DropdownItem(
                        text = manageLabel,
                        onClick = {
                            expanded = false
                            onManageAccounts()
                        },
                    ),
                ),
            ),
        )
        ScaffoldGlassIconMenu(
            show = expanded,
            anchor = anchor,
            onDismissRequest = { expanded = false },
            backdrop = LocalModuleSceneBackdrop.current,
            entries = entries,
            anchorContent = {
                OpticallyAlignedToolbarIcon(
                    symbol = ModuleActionIcon.Accounts.symbol,
                    opticalSpec = ModuleActionIcon.Accounts.opticalSpec,
                    description = "",
                    iconSize = ModuleDeskClockBarSpec.IconSize,
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            },
        )
    }
}
