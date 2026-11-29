package com.reamicro.fix.ui

internal fun readPredictiveBack(values: Map<String, *>): Boolean =
    values["predictiveBack"] as? Boolean ?: when (values["predictiveBackMode"]) {
        "Miuix", "Aosp" -> true
        else -> false
    }
