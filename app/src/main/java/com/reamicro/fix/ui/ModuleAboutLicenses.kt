package com.reamicro.fix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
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
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.reamicro.fix.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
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
        id = "yukihook",
        title = "YukiHook",
        summaryRes = R.string.about_yukihook_credit,
        licenseName = "Apache-2.0",
        assetPath = "licenses/YukiHook-LICENSE.txt",
        url = "https://github.com/HighCapable/YukiHook",
    ),
    OpenSourceCredit(
        id = "libxposed",
        title = "libxposed API",
        summaryRes = R.string.about_libxposed_credit,
        licenseName = "Apache-2.0",
        assetPath = "licenses/libxposed-API-LICENSE.txt",
        url = "https://github.com/libxposed/api",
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
        id = "coui",
        title = "COUI-Kit",
        summaryRes = R.string.about_coui_credit,
        licenseName = "MPL-2.0",
        assetPath = "licenses/COUI-Kit-LICENSE.txt",
        url = "https://github.com/ItosEO/COUI-Kit",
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
    val listState = rememberLazyListState()

    ModulePageScaffold(
        title = stringResource(R.string.about_acknowledgements),
        config = config,
        bottomPadding = bottomPadding,
        listState = listState,
        navigationIcon = { SubpageBackButton(onClick = onBack) },
    ) { listPadding, listModifier, overscrollEffect ->
        LazyColumn(
            state = listState,
            modifier = listModifier,
            overscrollEffect = overscrollEffect,
            contentPadding = listPadding,
        ) {
            modulePreferenceGroup(
                groupKey = "license",
                rows = OpenSourceCredits,
                rowKey = { it.id },
                destination = { ModuleRoute.LicenseDocument(it) },
            ) { credit ->
                ModuleArrowPreference(
                    title = credit.title,
                    summary = "${stringResource(credit.summaryRes)} · ${credit.licenseName}",
                    onClick = { onOpenLicense(credit) },
                )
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
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val emptyLabel = stringResource(R.string.licenses_empty)
    val coui = config.useCouiStyle
    val horizontalPad = if (coui) CouiPageDefaults.horizontalMargin else 12.dp
    val bottomGap = if (coui) CouiPageDefaults.groupSpacing else 12.dp
    val licenseText by produceState(initialValue = "", credit.assetPath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open(credit.assetPath).bufferedReader().use { it.readText() }
            }.getOrElse { emptyLabel }
                .replace("\r\n", "\n")
                .trim()
        }
    }

    ModulePageScaffold(
        title = credit.title,
        config = config,
        bottomPadding = bottomPadding,
        listState = listState,
        navigationIcon = { SubpageBackButton(onClick = onBack) },
    ) { listPadding, listModifier, overscrollEffect ->
        LazyColumn(
            state = listState,
            modifier = listModifier,
            overscrollEffect = overscrollEffect,
            contentPadding = listPadding,
        ) {
            item(key = "header") {
                ModuleCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = horizontalPad)
                        .padding(bottom = bottomGap),
                    insideMargin = PaddingValues(0.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (coui) {
                            CouiText(
                                text = "${credit.title} · ${credit.licenseName}",
                                kind = CouiTextKind.ItemTitle,
                                color = CouiTheme.colorScheme.onSurface,
                            )
                            CouiText(
                                text = stringResource(credit.summaryRes),
                                kind = CouiTextKind.ItemSummary,
                                color = CouiTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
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
                    }
                    if (coui) CouiDivider()
                    ModuleArrowPreference(
                        title = stringResource(R.string.license_repo_action),
                        summary = credit.url,
                        onClick = { onOpenUrl(credit.url) },
                    )
                }
            }
            item(key = "license-file-title") {
                GroupTitle(credit.assetPath.substringAfterLast('/'))
            }
            if (licenseText.isNotEmpty()) {
                item(key = "license-body") {
                    ModuleCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPad)
                            .padding(bottom = bottomGap),
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        SelectionContainer {
                            Text(
                                text = licenseText,
                                style = if (coui) moduleBodyTextStyle().copy(
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 19.sp,
                                ) else MiuixTheme.textStyles.footnote1.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                ),
                                color = moduleOnSurfaceColor(),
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
