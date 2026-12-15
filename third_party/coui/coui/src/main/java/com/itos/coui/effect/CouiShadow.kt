package com.itos.coui.effect

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 普通投影配置; 长度使用 dp, 不包含材质、背景采样或 caustic。 */
@Immutable
data class CouiShadowStyle(
    val elevation: Dp,
    val color: Color,
    val lightY: Dp,
    val lightZ: Dp,
    val lightRadius: Dp,
) {
    init {
        require(elevation.value.isFinite() && elevation.value >= 0f) { "投影高度必须是有限的非负值" }
        require(lightY.value.isFinite()) { "光源 Y 必须是有限值" }
        require(lightZ.value.isFinite() && lightZ > elevation) { "光源 Z 必须是有限值且大于投影高度" }
        require(lightRadius.value.isFinite() && lightRadius.value >= 0f) { "光源半径必须是有限的非负值" }
    }
}

object CouiShadowDefaults {
    /** 菜单 LV4 普通投影; 深浅色由宿主指定。 */
    fun menu(dark: Boolean): CouiShadowStyle = CouiShadowStyle(
        elevation = if (dark) 36.dp else 180.dp,
        color = Color(if (dark) 0x96000000 else 0x30000000),
        lightY = if (dark) (-1500).dp else (-200).dp,
        lightZ = 10000.dp,
        lightRadius = if (dark) 12000.dp else 2000.dp,
    )
}
