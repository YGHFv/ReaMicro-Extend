package com.reamicro.fix.cloud.local

import org.json.JSONArray
import org.json.JSONObject

internal enum class MerchantTransport {
    NONE, HORSE, SHIP;

    companion object {
        const val TYPE = "merchantTransportType"
        const val OBSERVED = "merchantTripTransport"

        fun from(value: String?) = when (value?.trim()?.uppercase()) {
            "HORSE" -> HORSE
            "SHIP" -> SHIP
            else -> NONE
        }

        fun match(id: Long, catalog: JSONArray?): MerchantTransport {
            if (id <= 0 || catalog == null) return NONE
            for (i in 0 until catalog.length()) {
                val item = catalog.optJSONObject(i) ?: continue
                if (item.opt("id")?.toString()?.toLongOrNull() == id) return from(item.optString("transportType"))
            }
            return NONE
        }

        fun beforeQuery(task: LocalTask, state: JSONObject): MerchantTransport {
            if (task.taskType != "traveling_merchant") return NONE
            val active = state.optLong(LocalTaskStore.KEY_MERCHANT_ACTIVE_TRIP)
            if (active > 0 && active != state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP)) {
                return from(state.optJSONObject(OBSERVED)?.takeIf { it.optLong("tripId") == active }?.optString(TYPE))
            }
            return if (task.merchantAutoComplete && task.merchantTransportId > 0) from(task.merchantTransportType) else NONE
        }

        fun remember(state: JSONObject, trip: CloudTaskLocalRunner.MerchantTrip) {
            state.put(OBSERVED, JSONObject().put("tripId", trip.tripId).put(TYPE, trip.transport.name))
        }
    }
}
