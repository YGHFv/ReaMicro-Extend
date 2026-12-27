package com.reamicro.fix.notification

import android.graphics.drawable.Icon
import androidx.annotation.DrawableRes
import com.reamicro.fix.R
import com.reamicro.fix.cloud.local.CourtyardCare
import com.reamicro.fix.cloud.local.MerchantTransport

internal enum class IslandGlyphMotion(
    val loop: Boolean,
    @DrawableRes private val animation: Int,
    @DrawableRes val vectorRes: Int,
) {
    DOWNLOAD(true, R.drawable.island_motion_download, R.drawable.island_vector_download),
    RUN(true, R.drawable.island_motion_run, R.drawable.island_vector_run),
    MERCHANT_HORSE(true, R.drawable.island_motion_merchant_horse, R.drawable.island_vector_merchant_horse),
    MERCHANT_BOAT(true, R.drawable.island_motion_merchant_boat, R.drawable.island_vector_merchant_boat),
    BOOK(true, R.drawable.island_motion_book, R.drawable.island_vector_book),
    RELOAD(true, R.drawable.island_motion_reload, R.drawable.island_vector_reload),
    SUCCESS(false, R.drawable.island_motion_success, R.drawable.island_vector_success),
    GIFT(false, R.drawable.island_motion_gift, R.drawable.island_vector_gift),
    WORK(true, R.drawable.island_motion_work, R.drawable.island_vector_work),
    PAUSE(false, R.drawable.island_motion_pause, R.drawable.island_vector_pause),
    FAILURE(false, R.drawable.island_motion_failure, R.drawable.island_vector_failure),
    DRAW(true, R.drawable.island_motion_draw, R.drawable.island_vector_draw),
    DRAW_RESULT(false, R.drawable.island_motion_draw_result, R.drawable.island_vector_draw),
    COURTYARD(true, R.drawable.island_motion_courtyard, R.drawable.island_vector_courtyard),
    COURTYARD_RESULT(false, R.drawable.island_motion_courtyard_result, R.drawable.island_vector_courtyard),
    PAWN(true, R.drawable.island_motion_pawn, R.drawable.island_vector_pawn),
    PAWN_RESULT(false, R.drawable.island_motion_pawn_result, R.drawable.island_vector_pawn_result);

    fun createIcon(accentColor: Int, animate: Boolean = true): Icon =
        Icon.createWithResource(
            CloudTaskNotifications.MODULE_PACKAGE_NAME,
            if (animate) animation else vectorRes,
        ).setTint(accentColor)

    companion object {
        fun forMerchant(transport: MerchantTransport): IslandGlyphMotion = when (transport) {
            MerchantTransport.NONE -> RUN
            MerchantTransport.HORSE -> MERCHANT_HORSE
            MerchantTransport.SHIP -> MERCHANT_BOAT
        }

        fun forTaskProgress(
            taskType: String,
            merchantTransport: MerchantTransport = MerchantTransport.NONE,
            fallbackBadgeKind: NotificationBadgeKind = NotificationBadgeKind.TASK_RUN,
        ): IslandGlyphMotion = when (taskType) {
            "traveling_merchant" -> forMerchant(merchantTransport)
            "cloud_auto_read" -> BOOK
            "yeshe_draw_card" -> DRAW
            "courtyard_care" -> COURTYARD
            "pawn" -> PAWN
            "yeshe_checkin" -> WORK
            else -> forBadge(fallbackBadgeKind)
        }

        fun forTaskResult(
            taskType: String,
            deliveryResult: String,
            content: String,
            presented: IslandStatusCopy.TaskResultPresentation,
            badgeKind: NotificationBadgeKind,
            merchantTransport: MerchantTransport = MerchantTransport.NONE,
        ): IslandGlyphMotion {
            if (!deliveryResult.trim().equals("success", ignoreCase = true)) {
                return forBadge(badgeKind)
            }
            return when (taskType) {
                "traveling_merchant" -> when (presented.merchantJourney) {
                    IslandStatusCopy.MerchantJourney.ACTIVE -> forMerchant(merchantTransport)
                    IslandStatusCopy.MerchantJourney.UNCONFIRMED -> RUN
                    null -> when (merchantPrizeTag.find(presented.content)?.groupValues?.get(1)) {
                        "马" -> MERCHANT_HORSE
                        "船" -> MERCHANT_BOAT
                        else -> forBadge(badgeKind)
                    }
                }
                "yeshe_checkin" -> if (IslandStatusCopy.dailyLoreClaimed(content)) forBadge(badgeKind) else WORK
                "yeshe_draw_card" -> DRAW_RESULT
                CourtyardCare.TASK_TYPE -> if (CourtyardCare.hasSale(content)) PAWN_RESULT else COURTYARD_RESULT
                "pawn" -> if (IslandStatusCopy.pawnWasSkipped(content)) PAUSE else PAWN_RESULT
                else -> forBadge(badgeKind)
            }
        }

        fun forBadge(kind: NotificationBadgeKind): IslandGlyphMotion = when (kind) {
            NotificationBadgeKind.DOWNLOAD, NotificationBadgeKind.IMPORT -> DOWNLOAD
            NotificationBadgeKind.TOC, NotificationBadgeKind.BOOKSHELF -> BOOK
            NotificationBadgeKind.HOT_RELOAD -> RELOAD
            NotificationBadgeKind.SUCCESS -> SUCCESS
            NotificationBadgeKind.TASK_RUN -> WORK
            NotificationBadgeKind.REWARD -> GIFT
            NotificationBadgeKind.PAUSED -> PAUSE
            NotificationBadgeKind.ERROR -> FAILURE
        }
    }
}
