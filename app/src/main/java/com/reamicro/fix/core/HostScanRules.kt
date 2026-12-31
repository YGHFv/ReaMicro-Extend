package com.reamicro.fix.core

/**
 * 自动扫描的纯数据约束。扫描只接受唯一候选，不用排序第一名代替唯一性。
 * 版本参数变化不在本层修补，交给对应 ABI 适配明确处理。
 */
object HostScanRules {
    private val stablePrefixes = listOf("Ljava/", "Ljavax/", "Landroid/", "Ldalvik/")

    fun compatibleSignature(expected: String, actual: String): Boolean =
        normalizedSignature(expected) == normalizedSignature(actual)

    internal fun normalizedSignature(descriptor: String): String {
        val signature = if (descriptor.any(Char::isWhitespace)) descriptor.filterNot(Char::isWhitespace) else descriptor
        // Keep primitives, array dimensions and platform types. Most catalog signatures already use L*;.
        var result: StringBuilder? = null
        var copied = 0
        var start = signature.indexOf('L')
        while (start >= 0) {
            val end = signature.indexOf(';', start + 1)
            if (end < 0) break
            if (end > start + 1 && !signature.startsWith("L*;", start) &&
                stablePrefixes.none { signature.startsWith(it, start) }) {
                if (result == null) result = StringBuilder(signature.length)
                result.append(signature, copied, start).append("L*;")
                copied = end + 1
            }
            start = signature.indexOf('L', end + 1)
        }
        return result?.append(signature, copied, signature.length)?.toString() ?: signature
    }
}
