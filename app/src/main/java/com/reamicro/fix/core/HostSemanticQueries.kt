package com.reamicro.fix.core

import com.reamicro.fix.xposed.HookRuntime
import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.BatchFindMethodUsingStrings
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData
import org.luckypray.dexkit.util.DexSignUtil

/** Behavioral anchors and type relationships. No host-version names or complete opcode snapshots. */
internal object HostSemanticQueries {
    data class TypeRule(val id: String, val strings: List<String>, val stable: String = "")
    data class Relation(val id: String, val owner: String, val signatures: List<String>,
        val static: Boolean, val strings: List<String>, val index: Int, val targetMethods: List<String> = emptyList())
    data class MemberRule(val id: String, val owner: String, val signatures: List<String>,
        val static: Boolean, val strings: List<String>, val types: List<String>,
        val stableCalls: List<String>, val callsOnly: Boolean = false, val calledBy: String? = null,
        val distinctFrom: String? = null)

    val groups = setOf("runtime", "data", "reader", "library", "storage", "epub", "graphics")
    fun group(id: String): String = when {
        id.startsWith("org.epub.") -> "epub"
        id.startsWith("androidx.") || id.startsWith("kotlin.") || id.startsWith("kotlinx.") -> "runtime"
        id.contains(".ui.reader.") -> "reader"
        id.contains(".ui.storage.") || id.contains(".ui.backup.") -> "storage"
        id.contains(".data.") || id.contains(".repository.") || id.contains(".arch.Work") -> "data"
        id.contains("Svg") || id.startsWith("okio.") || id.startsWith("okhttp3.") -> "graphics"
        else -> "library"
    }
    fun query(bridge: DexKitBridge): Map<String, String> {
        val types = queryTypes(bridge)
        return types + groups.flatMap { queryGroup(bridge, types, it).entries }.associate { it.toPair() }
    }
    fun queryTypes(bridge: DexKitBridge): Map<String, String> {
        val output = linkedMapOf<String, String>()
        val types = linkedMapOf<String, String>()
        fun saveType(id: String, name: String) {
            types[id] = name
            output["class:$id"] = "L${name.replace('.', '/')};"
        }
        HostSemanticCatalog.types().forEach { rule ->
            val candidates = if (rule.stable.isNotEmpty()) listOfNotNull(bridge.getClassData(rule.stable))
            else if (rule.strings.isNotEmpty()) bridge.findClass(FindClass.create().matcher(
                ClassMatcher.create().usingEqStrings(rule.strings))) else emptyList()
            candidates.distinctBy { it.name }.singleOrNull()?.let { saveType(rule.id, it.name) }
        }
        HostFeatureTypes.query(bridge, output).forEach { (key, descriptor) ->
            saveType(key.removePrefix("class:"), descriptor.removePrefix("L").removeSuffix(";").replace('/', '.'))
        }
        val relations = HostSemanticCatalog.relations()
        repeat(8) {
            val previousSize = types.size
            relations.filter { it.id !in types }.forEach { rule ->
                val owner = types[rule.owner]
                val pool = when {
                    rule.strings.isEmpty() -> owner?.let { bridge.getClassData(it)?.methods }.orEmpty()
                    isCommonAnchor(rule.strings) -> findBySignature(bridge, rule.strings, rule.signatures, rule.static)
                    else -> bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().usingEqStrings(rule.strings)))
                }
                val candidates = pool.filter {
                    matches(it, rule.signatures, rule.static, rule.strings)
                }
                fun target(methods: List<MethodData>) = methods.mapNotNull {
                    if (rule.index < 0) it.returnTypeName else it.paramTypeNames.getOrNull(rule.index)
                }
                    .filter { name ->
                        val type = bridge.getClassData(name) ?: return@filter false
                        rule.targetMethods.isEmpty() || type.methods.map { it.name }.containsAll(rule.targetMethods)
                    }
                    .distinct().singleOrNull()
                // R8 also moves methods used to infer parameter/return types between facades.
                // An external owner is accepted only with a behavioral anchor and unique type.
                (target(candidates.filter { it.declaredClassName == owner })
                    ?: target(candidates).takeIf { rule.strings.isNotEmpty() })?.let { saveType(rule.id, it) }
            }
            if (types.size == previousSize) return output
        }
        return output
    }
    fun queryGroup(bridge: DexKitBridge, base: Map<String, String>, group: String): Map<String, String> {
        require(group in groups)
        val output = linkedMapOf<String, String>()
        val types = base.filterKeys { it.startsWith("class:") }.mapKeys { it.key.removePrefix("class:") }
            .mapValues { it.value.removePrefix("L").removeSuffix(";").replace('/', '.') }.toMutableMap()
        if (group == "runtime") output.putAll(HostCoroutineQueries.query(bridge, base))
        if (group != "library") output.putAll(HostFeatureTypes.queryMembers(bridge, base, group))
        fun saveType(id: String, name: String) {
            types[id] = name
            output["class:$id"] = "L${name.replace('.', '/')};"
        }
        val methods = (HostSemanticCatalog.methods() + HostSemanticCatalog.optionalMethods).filter { group(it.id) == group }
        val anchored = methodAnchors(bridge, methods)
        val facades = methods.filter { it.owner.endsWith("Kt") }.groupBy { it.owner }
        repeat(3) {
            methods.forEach { rule ->
                if ("method:${rule.id}" in output) return@forEach
                val owner = types[rule.owner]
                val excluded = rule.distinctFrom?.let { output["method:${rule.owner}#$it"] ?: return@forEach }
                val pool = if (rule.calledBy != null) {
                    output["method:${rule.owner}#${rule.calledBy}"]?.let(bridge::getMethodData)?.invokes.orEmpty()
                } else if (rule.strings.isNotEmpty()) {
                    anchored.getValue(rule.id)
                } else owner?.let { bridge.getClassData(it)?.methods }.orEmpty()
                val candidates = pool.filter { candidate ->
                    candidate.descriptor != excluded && matches(candidate, rule.signatures, rule.static, rule.strings) &&
                        (rule.types.isEmpty() || (candidate.paramTypeNames + candidate.returnTypeName).let { actual ->
                            actual.size == rule.types.size && actual.indices.all { index ->
                                val logical = rule.types[index]
                                logical.isEmpty() || types[logical] == actual[index]
                            }
                        }) &&
                        (!rule.callsOnly || candidate.invokes.map { it.descriptor }.containsAll(rule.stableCalls))
                }.distinctBy { it.descriptor }
                // A relocated facade method needs a behavioral anchor and global uniqueness.
                val local = candidates.filter { it.declaredClassName == owner }
                (local.singleOrNull() ?: candidates.singleOrNull()?.takeIf { rule.strings.isNotEmpty() })?.let {
                    output["method:${rule.id}"] = it.descriptor
                }
            }
            // R8 merges and moves file facades. Derive their owner from their own methods,
            // never from an unrelated icon/log string that happens to share a class today.
            facades.forEach { (owner, rules) ->
                if (owner in types) return@forEach
                val found = rules.mapNotNull { rule -> output["method:${rule.id}"]?.let { rule to it.substringBefore("->") } }
                val role = owner.substringAfterLast('.').removeSuffix("Kt")
                val primary = found.filter { it.first.id.substringAfter('#').substringBefore('-') == role }
                val descriptor = primary.map { it.second }.distinct().singleOrNull()
                    ?: found.map { it.second }.distinct().singleOrNull()
                descriptor?.let { saveType(owner, it.removePrefix("L").removeSuffix(";").replace('/', '.')) }
            }
        }
        // 文件门面的所属类型由上面的真实成员确定，再按该角色范围消除回调歧义。
        if (group == "library") output.putAll(HostFeatureTypes.queryMembers(bridge,
            base + output.filterKeys { it.startsWith("class:") }, group))
        val sheet = HostStorageQueries.SHEET
        val localRowKey = "method:$sheet#LocalLibrary"
        if (group == "library" && localRowKey !in output) {
            // 同形状的入口可能共存；仅导入行使用两个云端入口共同调用的列表项。
            val authorized = output["method:$sheet#CloudAuthorizedRow"]?.let(bridge::getMethodData)
            val unauthorized = output["method:$sheet#CloudUnauthRow"]?.let(bridge::getMethodData)
            if (authorized != null && unauthorized != null) {
                val args = unauthorized.paramTypeNames.drop(1)
                val composer = args[1]
                val item = authorized.invokes.filter { Modifier.isStatic(it.modifiers) &&
                    it.returnTypeName == "void" && it.paramCount == 10 &&
                    it.paramTypeNames.takeLast(4) == listOf("float", composer, "int", "int")
                }.map { it.descriptor }.intersect(unauthorized.invokes.map { it.descriptor }.toSet()).singleOrNull()
                if (item != null) {
                    unauthorized.declaredClass?.methods?.singleOrNull { Modifier.isStatic(it.modifiers) &&
                        it.returnTypeName == "void" && it.paramTypeNames == args &&
                        it.invokes.any { call -> call.descriptor == item }
                    }?.let { output[localRowKey] = it.descriptor }
                }
            }
        }
        // Record properties are linked through uniquely identified accessor methods, never field order.
        output.toMap().filterKeys { it.startsWith("method:") }.forEach { (key, descriptor) ->
            val logical = key.removePrefix("method:")
            val name = logical.substringAfter('#')
            val property = when {
                name.startsWith("get") && name.length > 3 -> name.substring(3).replaceFirstChar(Char::lowercaseChar)
                name.startsWith("is") && name.length > 2 -> name
                else -> null
            } ?: return@forEach
            val method = bridge.getMethodData(descriptor) ?: return@forEach
            if (method.paramCount != 0 || method.returnTypeName == "void") return@forEach
            method.usingFields.map { it.field }.filter { !Modifier.isStatic(it.modifiers) && it.typeName == method.returnTypeName }
                .distinctBy { it.descriptor }.singleOrNull()?.let {
                    output["field:${logical.substringBefore('#')}#$property"] = it.descriptor
                }
        }
        return output
    }

    // Each of these strings alone matches hundreds of unrelated methods in a typical Kotlin APK.
    private fun isCommonAnchor(strings: List<String>): Boolean = when (strings.singleOrNull()) {
        "", "call to 'resume' before 'invoke' with coroutine", "Operation is not supported for read-only collection" -> true
        else -> false
    }

    /** Only fetch candidates for this group. Owner, call and uniqueness checks run in the original rule order. */
    private fun methodAnchors(bridge: DexKitBridge, rules: List<MemberRule>): Map<String, List<MethodData>> {
        val results = HashMap<String, List<MethodData>>()
        val batch = linkedMapOf<String, List<String>>()
        for (rule in rules) {
            if (rule.calledBy != null || rule.strings.isEmpty()) continue
            if (isCommonAnchor(rule.strings)) {
                results[rule.id] = findBySignature(bridge, rule.strings, rule.signatures, rule.static)
            } else {
                batch[rule.id] = rule.strings
            }
        }
        // For tiny groups (e.g. graphics) building a batch costs more than separate lookups.
        if (batch.size > 2) {
            try {
                val query = BatchFindMethodUsingStrings.create().groups(batch, StringMatchType.Equals, false)
                results.putAll(bridge.batchFindMethodUsingStrings(query))
            } catch (error: Exception) {
                HookRuntime.logError("ReaMicro batch method lookup failed, retrying individually", error)
            }
        }
        for ((id, strings) in batch) {
            if (id !in results) {
                results[id] = bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().usingEqStrings(strings)))
            }
        }
        return results
    }

    private fun findBySignature(bridge: DexKitBridge, strings: List<String>, signatures: List<String>, static: Boolean): List<MethodData> =
        signatures.flatMap { signature ->
            val normalized = HostScanRules.normalizedSignature(signature)
            val parameters = DexSignUtil.getParamTypeNames(normalized.substringAfter('(').substringBefore(')'))
            val result = DexSignUtil.getTypeName(normalized.substringAfter(')'))
            // DexKit uses null for a wildcard. The final check still enforces reference and array shapes.
            val matcher = MethodMatcher.create().usingEqStrings(strings)
                .paramTypes(parameters.map { type -> type.takeUnless { it.startsWith('*') } })
            if (!result.startsWith('*')) matcher.returnType(result)
            if (static) matcher.modifiers(Modifier.STATIC)
            bridge.findMethod(FindMethod.create().matcher(matcher))
        }

    private fun matches(method: MethodData, signatures: List<String>, static: Boolean, strings: List<String>): Boolean {
        if (Modifier.isStatic(method.modifiers) != static) return false
        val signature = method.descriptor.substring(method.descriptor.indexOf('('))
        return signatures.any { HostScanRules.compatibleSignature(it, signature) } &&
            (strings.isEmpty() || method.usingStrings.containsAll(strings))
    }
}
