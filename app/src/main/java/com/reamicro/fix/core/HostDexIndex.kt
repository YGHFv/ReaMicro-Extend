package com.reamicro.fix.core

import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.ReferenceType
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import java.lang.reflect.Modifier
import java.util.zip.ZipFile
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher

/** Owned by a query session: DEX bytes and indexes are released when that session closes. */
internal class HostDexIndex(apks: List<String>) {
    private val classesByType = buildMap<String, ClassDef> {
        apks.forEachIndexed { index, path ->
            ZipFile(path).use { zip ->
                for (entry in zip.hostDexEntries(requireDex = index == 0)) {
                    // The byte-array constructor verifies the header and chooses opcodes by DEX version.
                    val dex = DexBackedDexFile(null, zip.readHostDex(entry))
                    for (type in dex.classes) {
                        require(put(type.type, type) == null) { "Duplicate host DEX class: ${type.type}" }
                    }
                }
            }
        }
    }
    fun classByType(type: String): ClassDef? = classesByType[type]
    // 各功能查询复用同一方法的控制流结果，随本次 DEX 会话一起释放。
    internal val callAnalyses = HashMap<String, HostDexCalls.Analysis>()
    private val ownerMethods = HashMap<String, Map<String, Method>>()
    private var navigationSites: Map<String, List<String>>? = null

    fun findMethod(id: String): Method? {
        val owner = id.substringBefore("->")
        val entries = ownerMethods.getOrPut(owner) {
            val type = classesByType[owner] ?: return null
            type.methods.associateBy(::descriptor)
        }
        return entries[id]
    }

    fun method(id: String): Method = requireNotNull(findMethod(id)) { "DEX method unavailable: $id" }

    fun classTokens(id: String): Set<String> = buildSet {
        for (instruction in method(id).implementation?.instructions ?: return@buildSet) {
            if (instruction.opcode == Opcode.CONST_CLASS) {
                add(((instruction as ReferenceInstruction).reference as TypeReference).type)
            }
        }
    }

    /** A route token comes from const-class and flows into a static void registration with 3 or 7 arguments. */
    fun navigationCallers(bridge: DexKitBridge, route: String): List<String> {
        navigationSites?.let { return it[route].orEmpty() }
        val matcher = MethodMatcher.create().opNames(listOf("const-class"))
            .addInvoke(MethodMatcher.create().modifiers(Modifier.STATIC).returnType("void").paramCount(3..7))
        val sites = HashMap<String, MutableList<String>>()
        for (candidate in bridge.findMethod(FindMethod.create().matcher(matcher))) {
            val id = candidate.descriptor
            for (type in classTokens(id)) sites.getOrPut(type) { ArrayList() }.add(id)
        }
        navigationSites = sites
        return sites[route].orEmpty()
    }

    fun typeReferenceCheck(caller: String): (String) -> Boolean {
        val types = HashSet<String>()
        findMethod(caller)?.forEachReferencedType { types.add(it) }
        return types::contains
    }

    private inline fun Method.forEachReferencedType(visit: (String) -> Unit) {
        val instructions = implementation?.instructions ?: return
        for (instruction in instructions) {
            if (instruction is ReferenceInstruction && instruction.referenceType == ReferenceType.TYPE) {
                visit((instruction.reference as TypeReference).type)
            }
        }
    }

    companion object {
        private fun descriptor(method: Method) =
            "${method.definingClass}->${method.name}(${method.parameterTypes.joinToString("")})${method.returnType}"

    }
}
