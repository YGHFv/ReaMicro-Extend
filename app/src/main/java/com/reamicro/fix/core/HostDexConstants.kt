package com.reamicro.fix.core

import org.luckypray.dexkit.annotations.DexKitExperimentalApi
import org.luckypray.dexkit.result.MethodData

@OptIn(DexKitExperimentalApi::class)
internal fun MethodData.numericOperands(opcode: (Int) -> Boolean = { true }): Sequence<Long> =
    usingNumbers.asSequence().filter { opcode(it.opCode) }.map { it.longValue() }

internal fun MethodData.constValues(): List<Long> = numericOperands { it in 0x12..0x19 }.distinct().toList()
