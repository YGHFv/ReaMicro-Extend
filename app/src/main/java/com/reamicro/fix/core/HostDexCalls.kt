package com.reamicro.fix.core

import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.*
import com.android.tools.smali.dexlib2.iface.reference.*
import java.lang.reflect.Modifier
import java.util.ArrayDeque
import org.luckypray.dexkit.DexKitBridge

internal fun dexRegisterWidth(type: CharSequence): Int = when (type.toString()) {
    "J", "D" -> 2
    else -> 1
}

/** Small, conservative reaching-value analysis for native API call arguments.
 * A value survives a control-flow merge only when every incoming path agrees.
 */
internal class HostDexCalls(apk: String) {
    sealed interface Value
    data class Parameter(val index: Int) : Value
    data class Literal(val value: Long) : Value
    data class Text(val value: String) : Value
    data class Type(val descriptor: String) : Value
    data class Field(val descriptor: String) : Value
    data class Call(val descriptor: String, val arguments: List<Value>) : Value
    data class Allocation(val type: String, val offset: Int) : Value
    data class Write(val field: String, val receiver: Value?, val value: Value)
    data class Cast(val type: String, val value: Value)
    data class EqualityText(val value: Value, val literal: Long, val text: String)
    data class BitMask(val parameter: Int, val bit: Int) : Value
    data class NullDefault(val parameter: Int, val maskParameter: Int, val bit: Int)
    data class Arithmetic(val operation: String, val left: Value, val right: Value) : Value
    data class Conversion(val operation: String, val value: Value) : Value
    data class Comparison(val operation: String, val left: Value, val right: Value)
    data object Unknown : Value

    private val index = HostQuerySession.dexIndex(apk)
    internal data class Analysis(val calls: List<Call>, val writes: List<Write>, val casts: List<Cast>,
        val equalityTexts: List<EqualityText>, val nullDefaults: List<NullDefault>, val comparisons: List<Comparison> = emptyList())
    private val cache = index.callAnalyses
    fun calls(descriptor: String): List<Call> = analysis(descriptor).calls
    fun calls(descriptor: String, parameters: Map<Int, Long>): List<Call> =
        analyze(index.method(descriptor), parameters).calls
    /** Only immutable fields of this callback may constrain a merged lambda branch. */
    fun callsWithFields(descriptor: String, fields: Map<String, Long>): List<Call> =
        analyze(index.method(descriptor), knownFields = fields).calls
    fun writes(descriptor: String): List<Write> = analysis(descriptor).writes
    fun capturedFields(bridge: DexKitBridge, construction: Call): Map<String, Value> =
        writes(construction.descriptor).filter { it.receiver == Parameter(0) }.groupBy { it.field }
            .mapNotNull { (descriptor, writes) ->
                val field = bridge.getFieldData(descriptor) ?: return@mapNotNull null
                if (!Modifier.isFinal(field.modifiers)) return@mapNotNull null
                val value = writes.map { write ->
                    val source = write.value
                    if (source is Parameter) construction.arguments.getOrNull(source.index) else source
                }.distinct().singleOrNull() ?: return@mapNotNull null
                descriptor to value
            }.toMap()
    fun writes(descriptor: String, parameters: Map<Int, Long>): List<Write> =
        analyze(index.method(descriptor), parameters).writes
    fun casts(descriptor: String): List<Cast> = analysis(descriptor).casts
    fun castsWithFields(descriptor: String, fields: Map<String, Long>): List<Cast> =
        analyze(index.method(descriptor), knownFields = fields).casts
    fun switchKeys(descriptor: String): List<Long> =
        (index.method(descriptor).implementation?.instructions ?: emptyList())
            .filterIsInstance<SwitchPayload>().flatMap { it.switchElements }.map { it.key.toLong() }.distinct()
    fun equalityTexts(descriptor: String): List<EqualityText> = analysis(descriptor).equalityTexts
    fun nullDefaults(descriptor: String): List<NullDefault> = analysis(descriptor).nullDefaults
    fun comparisons(descriptor: String): List<Comparison> = analysis(descriptor).comparisons
    private fun analysis(descriptor: String): Analysis = cache.getOrPut(descriptor) { analyze(index.method(descriptor)) }
    fun navigationCallers(bridge: DexKitBridge, route: String): List<String> = index.navigationCallers(bridge, route)
    fun typeReferenceCheck(caller: String): (String) -> Boolean = index.typeReferenceCheck(caller)
    private fun descriptor(f: FieldReference) = "${f.definingClass}->${f.name}:${f.type}"

    private fun invoke(instruction: Instruction, ref: MethodReference, state: Array<Value>): Call {
        val fixed = (instruction as? FiveRegisterInstruction)?.let {
            intArrayOf(it.registerC, it.registerD, it.registerE, it.registerF, it.registerG)
        }
        val count = (instruction as? VariableRegisterInstruction)?.registerCount ?: 0
        fun value(word: Int): Value = when {
            word >= count -> Unknown
            fixed != null -> state[fixed[word]]
            instruction is RegisterRangeInstruction -> state[instruction.startRegister + word]
            else -> Unknown
        }
        val types = ref.parameterTypes
        val args = ArrayList<Value>(types.size + 1)
        var word = 0
        if (!instruction.opcode.toString().startsWith("INVOKE_STATIC")) args.add(value(word++))
        val descriptor = buildString {
            append(ref.definingClass).append("->").append(ref.name).append('(')
            for (type in types) {
                append(type)
                args.add(value(word))
                word += dexRegisterWidth(type)
            }
            append(')').append(ref.returnType)
        }
        return Call(descriptor, args)
    }
    private fun bounded(v: Value, depth: Int = 0): Value = when {
        depth >= 5 -> Unknown
        v is Call -> Call(v.descriptor, v.arguments.map { bounded(it, depth + 1) })
        v is Arithmetic -> Arithmetic(v.operation, bounded(v.left, depth + 1), bounded(v.right, depth + 1))
        v is Conversion -> Conversion(v.operation, bounded(v.value, depth + 1))
        else -> v
    }
    private fun merge(left: Value, right: Value): Value = when {
        left == right -> left
        left is Call && right is Call && left.descriptor == right.descriptor && left.arguments.size == right.arguments.size ->
            Call(left.descriptor, left.arguments.zip(right.arguments, ::merge))
        else -> Unknown
    }
    private fun analyze(method: Method, knownParameters: Map<Int, Long> = emptyMap(),
        knownFields: Map<String, Long> = emptyMap()): Analysis {
        val body = method.implementation ?: return Analysis(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val code = body.instructions.toList()
        val offsets = IntArray(code.size)
        var offset = 0
        code.forEachIndexed { i, instruction -> offsets[i] = offset; offset += instruction.codeUnits }
        fun at(address: Int): Int? = offsets.binarySearch(address).takeIf { it >= 0 }
        val initial = Array<Value>(body.registerCount + 1) { Unknown }
        val parameters = (if (method.accessFlags and 8 == 0) listOf(method.definingClass) else emptyList()) + method.parameterTypes
        var register = body.registerCount - parameters.sumOf(::dexRegisterWidth)
        parameters.forEachIndexed { i, type ->
            initial[register] = knownParameters[i]?.let(::Literal) ?: Parameter(i)
            register += dexRegisterWidth(type)
        }
        val pending = ArrayDeque<Int>()
        val states = arrayOfNulls<Array<Value>>(code.size)
        val invocations = arrayOfNulls<Call>(code.size)
        val queued = BooleanArray(code.size)
        if (code.isEmpty()) return Analysis(emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        // Inputs are shared by branches. Only copy a merge if it actually changes a register.
        fun propagate(target: Int, incoming: Array<Value>) {
            val old = states[target]
            if (old == null) {
                states[target] = incoming
            } else {
                var merged: Array<Value>? = null
                for (slot in old.indices) {
                    if (old[slot] === Unknown || old[slot] === incoming[slot]) continue
                    val value = merge(old[slot], incoming[slot])
                    if (value == old[slot]) continue
                    if (merged == null) merged = old.copyOf()
                    merged[slot] = value
                }
                states[target] = merged ?: return
            }
            if (!queued[target]) {
                queued[target] = true
                pending.add(target)
            }
        }
        propagate(0, initial)
        fun bitMask(left: Value, right: Value): Value {
            if (left is Literal && right is Literal) return Literal(left.value and right.value)
            val parameter = (left as? Parameter) ?: (right as? Parameter) ?: return Unknown
            val literal = (left as? Literal) ?: (right as? Literal) ?: return Unknown
            val bit = literal.value.toInt()
            return if (bit > 0 && bit.countOneBits() == 1) BitMask(parameter.index, bit) else Unknown
        }
        val tryBlocks = body.tryBlocks
        val next = ArrayList<Int>(2)
        while (pending.isNotEmpty()) {
            val index = pending.removeFirst()
            queued[index] = false
            val instruction = code[index]
            val state = states[index]!!.copyOf()
            val op = instruction.opcode.toString()
            val one = instruction as? OneRegisterInstruction
            val two = instruction as? TwoRegisterInstruction
            val ref = (instruction as? ReferenceInstruction)?.reference
            when {
                (op == "CONST_STRING" || op == "CONST_STRING_JUMBO") && ref is StringReference -> state[one!!.registerA] = Text(ref.string)
                op == "CONST_CLASS" && ref is TypeReference -> state[one!!.registerA] = Type(ref.type)
                op.startsWith("CONST") && instruction is WideLiteralInstruction -> state[one!!.registerA] = Literal(instruction.wideLiteral)
                op.startsWith("MOVE_RESULT") -> state[one!!.registerA] = state.last()
                op.startsWith("MOVE") && two != null -> state[two.registerA] = state[two.registerB]
                (op.startsWith("SGET") || op.startsWith("IGET")) && ref is FieldReference -> {
                    val field = descriptor(ref)
                    val value = if (knownFields.isNotEmpty() && method.accessFlags and 8 == 0 && op.startsWith("IGET") &&
                        two != null && state[two.registerB] == Parameter(0)) knownFields[field] else null
                    state[one!!.registerA] = value?.let(::Literal) ?: Field(field)
                }
                op == "NEW_INSTANCE" -> state[one!!.registerA] = Allocation((ref as TypeReference).type, offsets[index])
                op == "CHECK_CAST" || op == "NOP" -> Unit
                (op == "AND_INT_LIT8" || op == "AND_INT_LIT16") && instruction is NarrowLiteralInstruction && two != null ->
                    state[two.registerA] = bitMask(state[two.registerB], Literal(instruction.narrowLiteral.toLong()))
                op == "AND_INT" && instruction is ThreeRegisterInstruction ->
                    state[instruction.registerA] = bitMask(state[instruction.registerB], state[instruction.registerC])
                op == "AND_INT_2ADDR" && two != null -> state[two.registerA] = bitMask(state[two.registerA], state[two.registerB])
                (op == "ADD_INT" || op == "SUB_INT") && instruction is ThreeRegisterInstruction ->
                    state[instruction.registerA] = bounded(Arithmetic(op.substringBefore('_'), state[instruction.registerB], state[instruction.registerC]))
                (op == "ADD_INT_2ADDR" || op == "SUB_INT_2ADDR") && two != null ->
                    state[two.registerA] = bounded(Arithmetic(op.substringBefore('_'), state[two.registerA], state[two.registerB]))
                op == "INT_TO_FLOAT" && two != null ->
                    state[two.registerA] = bounded(Conversion(op, state[two.registerB]))
                op.startsWith("INVOKE") -> {
                    // The last visit has the merged input. Keep its full arguments for consumers.
                    val call = if (ref is MethodReference) invoke(instruction, ref, state) else null
                    invocations[index] = call
                    state[state.lastIndex] = call?.let { bounded(it) } ?: Unknown
                }
                instruction.opcode.setsRegister() && one != null -> state[one.registerA] = Unknown
            }
            next.clear()
            val branch = if (op.startsWith("IF_") && one != null) {
                val left = state[one.registerA] as? Literal
                val right = if (two != null) state[two.registerB] as? Literal else Literal(0)
                if (left != null && right != null) when (op.removeSuffix("Z")) {
                    "IF_EQ" -> left.value == right.value; "IF_NE" -> left.value != right.value
                    "IF_LT" -> left.value < right.value; "IF_LE" -> left.value <= right.value
                    "IF_GT" -> left.value > right.value; "IF_GE" -> left.value >= right.value
                    else -> null
                } else null
            } else null
            if (!op.startsWith("RETURN") && op != "THROW" && !op.startsWith("GOTO") && branch != true && index + 1 < code.size) next += index + 1
            if (instruction is OffsetInstruction && (op.startsWith("IF_") || op.startsWith("GOTO"))) {
                if (branch != false) at(offsets[index] + instruction.codeOffset)?.let(next::add)
            } else if (instruction is OffsetInstruction && (op == "PACKED_SWITCH" || op == "SPARSE_SWITCH")) {
                val payload = at(offsets[index] + instruction.codeOffset)?.let { code[it] } as? SwitchPayload
                val key = one?.let { state[it.registerA] } as? Literal
                if (payload != null && key != null) {
                    val selected = payload.switchElements.singleOrNull { it.key.toLong() == key.value }
                    if (selected != null) {
                        next.clear()
                        at(offsets[index] + selected.offset)?.let(next::add)
                    }
                } else payload?.switchElements?.forEach { at(offsets[index] + it.offset)?.let(next::add) }
            }
            for (target in next) propagate(target, state)
            // A failed operation preserves unrelated registers. In particular, graphics setup
            // often computes viewport dimensions before a recoverable tint-resource lookup.
            // Merge the pre-instruction state and invalidate only the result/destination.
            if (instruction.opcode.canThrow()) for (block in tryBlocks) if (offsets[index] in block.startCodeAddress until block.startCodeAddress + block.codeUnitCount) {
                val exceptional = states[index]!!.copyOf()
                exceptional[exceptional.lastIndex] = Unknown
                if (instruction.opcode.setsRegister() && one != null) {
                    exceptional[one.registerA] = Unknown
                    if (instruction.opcode.setsWideRegister()) exceptional[one.registerA + 1] = Unknown
                }
                for (handler in block.exceptionHandlers) {
                    val target = at(handler.handlerCodeAddress) ?: continue
                    propagate(target, exceptional)
                }
            }
        }
        val calls = invocations.filterNotNull()
        val writes = code.mapIndexedNotNull { i, instruction ->
            val state = states[i] ?: return@mapIndexedNotNull null
            val op = instruction.opcode.toString()
            if (!op.startsWith("IPUT") && !op.startsWith("SPUT")) return@mapIndexedNotNull null
            val reference = (instruction as? ReferenceInstruction)?.reference as? FieldReference ?: return@mapIndexedNotNull null
            when {
                op.startsWith("IPUT") && instruction is TwoRegisterInstruction ->
                    Write(descriptor(reference), state[instruction.registerB], state[instruction.registerA])
                op.startsWith("SPUT") && instruction is OneRegisterInstruction ->
                    Write(descriptor(reference), null, state[instruction.registerA])
                else -> null
            }
        }
        val casts = code.mapIndexedNotNull { index, instruction ->
            if (instruction.opcode.toString() != "CHECK_CAST") return@mapIndexedNotNull null
            val type = ((instruction as? ReferenceInstruction)?.reference as? TypeReference)?.type ?: return@mapIndexedNotNull null
            val register = (instruction as? OneRegisterInstruction)?.registerA ?: return@mapIndexedNotNull null
            states[index]?.let { Cast(type, it[register]) }
        }
        // Recover inlined enum labels only when an equality edge reaches a string directly,
        // before another branch or call. No label is inferred across merged control flow.
        fun edgeText(start: Int): String? {
            var cursor = start
            val seen = hashSetOf<Int>()
            repeat(16) {
                if (cursor !in code.indices || !seen.add(cursor)) return null
                val instruction = code[cursor]
                val op = instruction.opcode.toString()
                val reference = (instruction as? ReferenceInstruction)?.reference
                if ((op == "CONST_STRING" || op == "CONST_STRING_JUMBO") && reference is StringReference) return reference.string
                if (op.startsWith("GOTO") && instruction is OffsetInstruction) {
                    cursor = at(offsets[cursor] + instruction.codeOffset) ?: return null
                } else if (op == "NOP" || op.startsWith("MOVE") || op.startsWith("CONST")) cursor++
                else return null
            }
            return null
        }
        val labels = code.mapIndexedNotNull { index, instruction ->
            val op = instruction.opcode.toString()
            if (op != "IF_EQ" && op != "IF_NE") return@mapIndexedNotNull null
            val state = states[index] ?: return@mapIndexedNotNull null
            val pair = instruction as? TwoRegisterInstruction ?: return@mapIndexedNotNull null
            val left = state[pair.registerA]; val right = state[pair.registerB]
            val literal = (left as? Literal) ?: (right as? Literal) ?: return@mapIndexedNotNull null
            val value = if (left is Literal) right else left
            if (value == Unknown || value is Literal) return@mapIndexedNotNull null
            val edge = if (op == "IF_EQ") at(offsets[index] + (instruction as OffsetInstruction).codeOffset) else index + 1
            val label = edge?.let(::edgeText) ?: return@mapIndexedNotNull null
            EqualityText(value, literal.value, label)
        }.distinct()
        val nullDefaults = code.flatMapIndexed { index, instruction ->
            val op = instruction.opcode.toString()
            if (op != "IF_EQZ" && op != "IF_NEZ") return@flatMapIndexed emptyList()
            val state = states[index] ?: return@flatMapIndexed emptyList()
            val mask = state[(instruction as OneRegisterInstruction).registerA] as? BitMask ?: return@flatMapIndexed emptyList()
            var cursor = if (op == "IF_NEZ") at(offsets[index] + (instruction as OffsetInstruction).codeOffset)
                ?: return@flatMapIndexed emptyList() else index + 1
            val found = arrayListOf<NullDefault>()
            val seen = hashSetOf<Int>()
            // Require a direct assignment on the mask's set edge. A call or branch would
            // require conditional analysis beyond this small default-parameter proof.
            for (ignored in 0 until 16) {
                if (cursor !in code.indices || !seen.add(cursor)) break
                val current = code[cursor]; val currentOp = current.opcode.toString()
                val assignsNull = currentOp.startsWith("CONST") && current is WideLiteralInstruction && current.wideLiteral == 0L ||
                    currentOp.startsWith("MOVE_OBJECT") && current is TwoRegisterInstruction && states[cursor]?.get(current.registerB) == Literal(0)
                if (assignsNull) {
                    val register = (current as OneRegisterInstruction).registerA
                    (states[cursor]?.get(register) as? Parameter)?.let { found += NullDefault(it.index, mask.parameter, mask.bit) }
                }
                if (currentOp.startsWith("GOTO") && current is OffsetInstruction) cursor = at(offsets[cursor] + current.codeOffset) ?: break
                else if (currentOp == "NOP" || currentOp.startsWith("MOVE") || currentOp.startsWith("CONST")) cursor++
                else break
            }
            found
        }.distinct()
        val comparisons = code.mapIndexedNotNull { index, instruction ->
            val pair = instruction as? TwoRegisterInstruction ?: return@mapIndexedNotNull null
            val state = states[index] ?: return@mapIndexedNotNull null
            when (val op = instruction.opcode.toString()) {
                "IF_EQ", "IF_NE", "IF_LT", "IF_LE", "IF_GT", "IF_GE" -> Comparison(op, state[pair.registerA], state[pair.registerB])
                else -> null
            }
        }.distinct()
        return Analysis(calls, writes, casts, labels, nullDefaults, comparisons)
    }
}

internal fun Map<String, HostDexCalls.Value>.capturedNumbers(): Map<String, Long> = mapNotNull { (field, value) ->
    if (value is HostDexCalls.Literal && field.substringAfterLast(':') in setOf("I", "B", "S", "Z", "J", "C"))
        field to value.value else null
}.toMap()
