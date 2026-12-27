package com.reamicro.fix.cloud.local

import com.reamicro.fix.cloud.local.CloudTaskLocalRunner.MerchantConfig
import com.reamicro.fix.cloud.local.CloudTaskLocalRunner.MerchantOptionsFetch
import org.json.JSONArray
import org.json.JSONObject

internal enum class MerchantTransport {
    NONE, HORSE, SHIP;

    companion object {
        const val TYPE = "merchantTransportType"
        const val OBSERVED = "merchantTripTransport"
        const val RENTAL = "merchantRental"
        const val IS_RENTAL = "merchantTransportRental"
        const val BEFORE_RENTAL = "merchantBeforeRental"
        const val LAST_PERMANENT = "merchantLastPermanent"
        private const val RESTORE = "_restoreMerchantConfig"
        const val MIN_PRINCIPAL = 10L
        const val DEFAULT_CAPACITY = 30L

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
            if (!task.merchantAutoComplete || task.merchantTransportId <= 0L) return NONE
            if (rental(state, task.merchantTransportId)?.optLong("rentalUses") == 0L) return NONE
            return from(task.merchantTransportType)
        }

        fun remember(state: JSONObject, trip: CloudTaskLocalRunner.MerchantTrip) {
            state.put(OBSERVED, JSONObject().put("tripId", trip.tripId).put(TYPE, trip.transport.name))
        }

        fun rememberRental(state: JSONObject, option: CloudTaskLocalRunner.MerchantTransportOption) {
            val rental = JSONObject()
            if (option.rentalUses != null) {
                rental.put("id", option.id).put("name", option.label).put("rentalUses", option.rentalUses)
            }
            state.put(RENTAL, rental)
        }

        fun rental(state: JSONObject, id: Long): JSONObject? =
            state.optJSONObject(RENTAL)?.takeIf {
                id > 0L && it.optString("id") == id.toString() && it.optLong("rentalUses", -1L) >= 0L
            }

        // TravelingMerchantTrip requires transportId. Only an explicit zero denotes walking.
        fun reportedId(trip: JSONObject): Long? =
            trip.opt("transportId")?.toString()?.trim()?.toLongOrNull()?.takeIf { it >= 0L }

        fun savedConfig(value: JSONObject?): MerchantConfig? {
            if (value == null) return null
            return MerchantConfig(
                (value.opt("cityCode") as? String)?.trim() ?: return null,
                reportedId(value) ?: return null,
                value.opt("principal")?.toString()?.trim()?.toLongOrNull() ?: return null,
            ).takeIf { it.isComplete }
        }

        private fun MerchantConfig.toJson() = JSONObject()
            .put("cityCode", cityCode).put("transportId", transportId).put("principal", principal)

        fun lastTrip(state: JSONObject): MerchantConfig = MerchantConfig(
            (state.opt(LocalTaskStore.KEY_MERCHANT_LAST_CITY) as? String).orEmpty().trim(),
            state.opt(LocalTaskStore.KEY_MERCHANT_LAST_TRANSPORT)?.toString()?.trim()?.toLongOrNull() ?: -1L,
            state.opt(LocalTaskStore.KEY_MERCHANT_LAST_PRINCIPAL)?.toString()?.trim()?.toLongOrNull() ?: 0L,
        )

        // The saved preferences can differ from the trip still in progress. Freeze them before
        // a rental replaces both the route and the amount used by "reuse last trip".
        fun preservePrevious(current: JSONObject, incoming: JSONObject) {
            val oldId = current.optLong("merchantTransportId")
            val newId = incoming.optLong("merchantTransportId")
            val previous = when {
                newId == 0L -> null
                oldId == newId || current.optBoolean(IS_RENTAL) || rental(current, oldId) != null ->
                    current.optJSONObject(BEFORE_RENTAL)
                else -> CloudTaskLocalRunner.resolveStartConfig(current, lastTrip(current))
                    .takeIf { it.isComplete }?.toJson()
            }
            incoming.put(BEFORE_RENTAL, previous)
        }

        fun rememberPermanent(state: JSONObject, config: MerchantConfig, options: MerchantOptionsFetch) {
            if (canRestore(config, options)) {
                state.put(LAST_PERMANENT, config.toJson())
            }
        }

        private fun canRestore(config: MerchantConfig, options: MerchantOptionsFetch): Boolean =
            options.transport(config.transportId)?.rentalUses == null && options.departureError(config) == null

        fun beforeRental(
            state: JSONObject,
            options: MerchantOptionsFetch,
            history: Sequence<MerchantConfig> = emptySequence(),
        ): MerchantConfig? {
            val saved = sequenceOf(
                savedConfig(state.optJSONObject(BEFORE_RENTAL)),
                savedConfig(state.optJSONObject(LAST_PERMANENT)),
                lastTrip(state),
            ).filterNotNull()
            return (saved + history).firstOrNull { canRestore(it, options) }
        }

        // Only the final commit may replace preferences. A checkpoint must never invalidate
        // the configuration revision of an in-flight settlement or departure.
        fun stageRestore(state: JSONObject, config: MerchantConfig, options: MerchantOptionsFetch) {
            state.put(LAST_PERMANENT, config.toJson())
            state.put(RESTORE, config.toJson().put(TYPE, options.transport(config.transportId)?.transportType.orEmpty()))
        }

        fun applyRestore(current: JSONObject, state: JSONObject, task: LocalTask) {
            val value = state.optJSONObject(RESTORE) ?: return
            val restored = savedConfig(value) ?: return
            if (task.configUpdatedAt != current.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT) ||
                task.merchantTransportId != current.optLong("merchantTransportId") ||
                rental(state, task.merchantTransportId)?.optLong("rentalUses", -1L) != 0L) return
            current.put("merchantCityCode", restored.cityCode)
                .put("merchantTransportId", restored.transportId)
                .put("merchantPrincipal", restored.principal)
                .put(TYPE, value.optString(TYPE))
                .put(IS_RENTAL, false)
                .put(LocalTaskStore.KEY_CONFIG_UPDATED_AT, task.configUpdatedAt + 1L)
            current.remove(BEFORE_RENTAL)
        }
    }
}
