package com.reamicro.fix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reamicro.fix.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Immutable
internal data class OpenSourceCredit(
    val id: String,
    val title: String,
    val summaryRes: Int,
    val licenseName: String,
    val assetPath: String,
    val url: String,
)

internal val OpenSourceCredits = listOf(
    OpenSourceCredit(
        id = "ksu",
        title = "KernelSU",
        summaryRes = R.string.about_ksu_credit,
        licenseName = "GPL-3.0",
        assetPath = "licenses/KernelSU-effect-LICENSE.txt",
        url = "https://github.com/tiann/KernelSU",
    ),
    OpenSourceCredit(
        id = "miuix",
        title = "Miuix",
        summaryRes = R.string.about_miuix_credit,
        licenseName = "Apache-2.0",
        assetPath = "licenses/Miuix-LICENSE.txt",
        url = "https://github.com/compose-miuix-ui/miuix",
    ),
    OpenSourceCredit(
        id = "scripta",
        title = "Scripta",
        summaryRes = R.string.about_scripta_credit,
        licenseName = "Apache-2.0",
        assetPath = "licenses/scripta-LICENSE.txt",
        url = "https://github.com/YuKongA/scripta",
    ),
    OpenSourceCredit(
        id = "dexkit",
        title = "DexKit",
        summaryRes = R.string.about_dexkit_credit,
        licenseName = "Apache-2.0",
        assetPath = "licenses/DexKit-LICENSE.txt",
        url = "https://github.com/LuckyPray/DexKit",
    ),
    OpenSourceCredit(
        id = "kavaref",
        title = "KavaRef",
        summaryRes = R.string.about_kavaref_credit,
        licenseName = "Apache-2.0",
        assetPath = "licenses/KavaRef-LICENSE.txt",
        url = "https://github.com/HighCapable/KavaRef",
    ),
    OpenSourceCredit(
        id = "qiji",
        title = "齊伋體 qiji-font",
        summaryRes = R.string.about_qiji_font_credit,
        licenseName = "SIL OFL-1.1",
        assetPath = "licenses/QIJI-OFL.txt",
        url = "https://github.com/LingDong-/qiji-font",
    ),
)

@Composable
internal fun AcknowledgementsScreen(
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    onOpenLicense: (OpenSourceCredit) -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val supported = isRuntimeShaderSupported()
    val recordBackdrop = config.needsPageBackdrop(supported)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        popupHost = {},
        topBar = {
            ModuleTopBar(
                title = stringResource(R.string.about_acknowledgements),
                scrollBehavior = scrollBehavior,
                config = config,
                backdrop = pageBackdrop,
                isContentScrolled = listState.canScrollBackward,
                navigationIcon = { SubpageBackButton(onClick = onBack) },
            )
        },
    ) { innerPadding ->
        val listPadding = rememberModulePagePadding(innerPadding, bottomPadding)
        Box(
            Modifier
                .fillMaxSize()
                .then(if (recordBackdrop) Modifier.layerBackdrop(pageBackdrop) else Modifier),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().modulePageScroll(scrollBehavior),
                overscrollEffect = null,
                contentPadding = listPadding,
            ) {
                item(key = "licenses-title") {
                    SmallTitle(text = stringResource(R.string.about_acknowledgements))
                }
                item(key = "licenses-card") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(0.dp),
                    ) {
                        OpenSourceCredits.forEachIndexed { index, credit ->
                            val top = if (index == 0) CardDefaults.CornerRadius else 0.dp
                            val bottom = if (index == OpenSourceCredits.lastIndex) CardDefaults.CornerRadius else 0.dp
                            ArrowPreference(
                                title = credit.title,
                                summary = "${stringResource(credit.summaryRes)} · ${credit.licenseName}",
                                modifier = Modifier.navTransitionSource(
                                    ModuleRoute.LicenseDocument(credit),
                                    containerColor = MiuixTheme.colorScheme.surfaceContainer,
                                    corners = NavTransitionCorners(top, top, bottom, bottom),
                                    sourceKey = "license.${credit.id}",
                                ),
                                onClick = { onOpenLicense(credit) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LicenseDocumentScreen(
    credit: OpenSourceCredit,
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val supported = isRuntimeShaderSupported()
    val recordBackdrop = config.needsPageBackdrop(supported)
    val context = LocalContext.current
    val emptyLabel = stringResource(R.string.licenses_empty)
    val licenseText by produceState(initialValue = "", credit.assetPath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(credit.assetPath).bufferedReader().use { it.readText() }
            }.getOrElse { emptyLabel }
                .replace("\r\n", "\n")
                .trim()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        popupHost = {},
        topBar = {
            ModuleTopBar(
                title = credit.title,
                scrollBehavior = scrollBehavior,
                config = config,
                backdrop = pageBackdrop,
                isContentScrolled = listState.canScrollBackward,
                navigationIcon = { SubpageBackButton(onClick = onBack) },
            )
        },
    ) { innerPadding ->
        val listPadding = rememberModulePagePadding(innerPadding, bottomPadding)
        Box(
            Modifier
                .fillMaxSize()
                .then(if (recordBackdrop) Modifier.layerBackdrop(pageBackdrop) else Modifier),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().modulePageScroll(scrollBehavior),
                overscrollEffect = null,
                contentPadding = listPadding,
            ) {
                item(key = "header") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(0.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "${credit.title} · ${credit.licenseName}",
                                style = MiuixTheme.textStyles.headline2,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(credit.summaryRes),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        ArrowPreference(
                            title = stringResource(R.string.license_repo_action),
                            summary = credit.url,
                            onClick = { onOpenUrl(credit.url) },
                        )
                    }
                }
                item(key = "license-file-title") {
                    SmallTitle(text = credit.assetPath.substringAfterLast('/'))
                }
                if (licenseText.isNotEmpty()) {
                    item(key = "license-body") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = licenseText,
                                    style = MiuixTheme.textStyles.footnote1.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                    ),
                                    color = MiuixTheme.colorScheme.onSurfaceContainer,
                                )
                            }
                        }
                    }
                }
                item(key = "spacer") {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}
