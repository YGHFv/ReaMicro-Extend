package com.itos.coui.icons

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.itos.coui.R as CouiR

/** COUI 的矢量图标，来源见 COUI-Kit 上游的 coui/ICON_SOURCES.md。 */
object CouiIcons {
    object Filled {
        val Grid: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_grid_filled)

        /** com.heytap.cloud:drawable/ic_homepage_tab_cloud_space_checked。 */
        val CloudData: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_cloud_data_filled)

        val UserCircle: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_user_circle_filled)

        val Info: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_info_filled)

        /** 保留账号页设置图标的外轮廓与中心孔。 */
        val Setting: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_setting_filled)
    }

    object Outlined {
        /** com.android.settings:drawable/coui_back_arrow_normal。 */
        val Back: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_back_filled)

        /** com.android.settings:drawable/coui_btn_next_normal。 */
        val Next: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_next_filled)

        /** 设置选择行使用的上下双箭头。颜色由调用方指定。 */
        val Popup: ImageVector
            @Composable get() = couiIconResource(CouiR.drawable.coui_pop_up_next)

        /** com.android.settings:drawable/ic_close。 */
        val Close: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_close_filled)

        /** com.heytap.cloud:drawable/ic_homepage_tab_cloud_space_normal。 */
        val CloudData: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_cloud_data_outlined)

        val Delete: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_delete_outlined)

        val Info: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_info_outlined)

        val Share: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_share_outlined)

        /** com.coloros.gallery3d:drawable/main_ic_segment_filter。 */
        val ListFilter: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_list_filter_outlined)

        /** com.oplus.account:drawable/menu_ic_setting_normal。 */
        val Setting: ImageVector
            @Composable get() = couiIconResource(R.drawable.coui_setting_outlined)
    }
}
