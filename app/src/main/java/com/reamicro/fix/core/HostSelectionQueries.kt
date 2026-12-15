package com.reamicro.fix.core

import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

/** Selection records and closures are related by their actual calls and constructor writes. */
internal object HostSelectionQueries {
    private const val P = "org.epub.ui."
    private fun List<MethodData>.one(label: String) = distinctBy { it.descriptor }.singleOrNull()
        ?: error("Selection $label: missing/ambiguous ${distinctBy { it.descriptor }.map { it.descriptor }}")

    fun query(bridge: DexKitBridge, apk: String, base: Map<String, String>, ui: Map<String, String>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val flow = HostDexCalls(apk)
        fun method(key: String, value: MethodData) { out["method:$key"] = value.descriptor }
        fun type(key: String, logical: String) = requireNotNull(bridge.getClassData(base.getValue("class:$logical"))).also {
            out["class:$key"] = it.descriptor
        }
        val begin = requireNotNull(bridge.getMethodData(base.getValue("method:${P}EpubSelectionController#beginSelection-k-4lQ0M")))
        val controller = requireNotNull(begin.declaredClass)
        out["class:controller"] = controller.descriptor
        method("begin", begin)
        val render = requireNotNull(bridge.getMethodData(base.getValue(
            "method:app.zhendong.reamicro.ui.reader.components.ScrollPagerKt#ScrollPagerElement")))
        val controllerCtor = render.invokes.filter { it.isConstructor && it.declaredClassName == controller.name }
            .one("controller constructor")
        out["constructor:controller"] = controllerCtor.descriptor
        val action = type("action", "${P}SelectionMenuAction")
        val snapshot = type("snapshot", "${P}SelectionSnapshot")
        val payloadType = type("payload", "${P}EpubSelectionPayload")
        for ((role, logical, properties) in listOf(
            Triple("action", "${P}SelectionMenuAction", listOf("title", "icon", "onClick")),
            Triple("payload", "${P}EpubSelectionPayload", listOf("startCfi", "endCfi", "quote")),
            Triple("snapshot", "${P}SelectionSnapshot", listOf("anchor", "focus", "roleId")),
        )) for (property in properties) out["field:$role.$property"] = base.getValue("field:$logical#$property")
        val actionFields = listOf("title", "icon", "onClick").map { out.getValue("field:action.$it") }
        val actionConstructor = action.methods.filter { constructor ->
            constructor.isConstructor && constructor.paramCount == actionFields.size && actionFields.all { field ->
                val write = flow.writes(constructor.descriptor).singleOrNull { it.field == field && it.receiver == HostDexCalls.Parameter(0) }
                (write?.value as? HostDexCalls.Parameter)?.index?.let { it in 1..constructor.paramCount } == true
            }
        }.one("action constructor")
        out["constructor:action"] = actionConstructor.descriptor
        for (property in listOf("title", "icon", "onClick")) {
            val parameter = flow.writes(actionConstructor.descriptor).single {
                it.field == out.getValue("field:action.$property") && it.receiver == HostDexCalls.Parameter(0)
            }.value as HostDexCalls.Parameter
            out["value:action.$property"] = (parameter.index - 1).toString()
        }
        val selection = controller.methods.filter { !Modifier.isStatic(it.modifiers) && it.paramCount == 0 &&
            it.returnTypeName == snapshot.name }.one("snapshot getter")
        method("selection", selection)
        val payload = controller.methods.filter { !Modifier.isStatic(it.modifiers) && it.paramCount == 0 &&
            it.returnTypeName == payloadType.name }.one("selected payload")
        method("payload", payload)
        method("text", payload.invokes.filter { it.declaredClass?.descriptor == controller.descriptor &&
            !Modifier.isStatic(it.modifiers) && it.paramCount == 0 && it.returnTypeName == "java.lang.String" }.one("selected text"))
        val setSelection = controller.methods.filter { !Modifier.isStatic(it.modifiers) &&
            it.paramTypeNames == listOf(snapshot.name) && it.returnTypeName == "void" }.one("snapshot setter")
        if (controllerCtor.paramCount != 0) {
            val state = controllerCtor.paramTypes.single()
            check(state.name == render.paramTypeNames.first())
            val creation = flow.calls(render.descriptor).single { it.descriptor == controllerCtor.descriptor }
            check(creation.arguments[1] == HostDexCalls.Parameter(0))
            val stateField = flow.writes(controllerCtor.descriptor).single {
                it.receiver == HostDexCalls.Parameter(0) && it.value == HostDexCalls.Parameter(1)
            }.field
            check(setSelection.usingFields.any { it.field.descriptor == stateField })
            // Setting a snapshot publishes this controller to the shared state. Clearing reads the same slot.
            val calls = flow.calls(setSelection.descriptor)
            val active = calls.single { it.arguments.size == 2 && it.arguments[1] == HostDexCalls.Parameter(0) }
                .arguments.first() as HostDexCalls.Field
            check(requireNotNull(bridge.getFieldData(active.descriptor)).declaredClassName == state.name)
            val read = calls.single { it.arguments == listOf(active) }
            out["class:controllerState"] = state.descriptor
            out["field:controller.state"] = stateField
            out["field:controllerState.active"] = active.descriptor
            out["method:controllerState.get"] = read.descriptor
        }
        val clear = controller.methods.filter { candidate ->
            candidate.isMethod && !Modifier.isStatic(candidate.modifiers) && candidate.paramCount == 0 && candidate.returnTypeName == "void" &&
                flow.calls(candidate.descriptor).any { it.descriptor == setSelection.descriptor &&
                    it.arguments == listOf(HostDexCalls.Parameter(0), HostDexCalls.Literal(0)) } &&
                flow.calls(candidate.descriptor).any { call -> call.arguments == listOf(HostDexCalls.Parameter(0), HostDexCalls.Literal(0)) &&
                    candidate.invokes.any { it.descriptor == call.descriptor && it.declaredClass?.descriptor == controller.descriptor &&
                        it.paramTypeNames == listOf("boolean") && it.returnTypeName == "void" } }
        }.one("clear selection and deactivate")
        method("clear", clear)

        val body = requireNotNull(bridge.getClassData(base.getValue("class:${P}BodyKt")))
        val modifier = requireNotNull(bridge.getMethodData(ui.getValue("method:clickable"))).paramTypeNames[0]
        val composer = requireNotNull(bridge.getMethodData(ui.getValue("method:title"))).paramTypeNames[2]
        val vector = requireNotNull(bridge.getFieldData(out.getValue("field:action.icon"))).type
        val function0 = requireNotNull(bridge.getFieldData(out.getValue("field:action.onClick"))).type
        out["class:vector"] = vector.descriptor
        out["class:function0"] = function0.descriptor
        val bubble = body.methods.filter { Modifier.isStatic(it.modifiers) && it.returnTypeName == "void" &&
            it.paramTypeNames.take(4) == listOf("java.util.List", "boolean", "int", "boolean") &&
            it.paramTypeNames.drop(4) in listOf(listOf(modifier, composer, "int"),
                listOf("java.lang.String", modifier, composer, "int")) }.one("bubble")
        method("bubble", bubble)
        val item = body.methods.filter { Modifier.isStatic(it.modifiers) && it.returnTypeName == "void" &&
            it.paramTypeNames == listOf("java.lang.String", vector.name, "long", function0.name, modifier, composer, "int") }.one("item")
        method("item", item)
        method("icon", item.invokes.filter { Modifier.isStatic(it.modifiers) && it.returnTypeName == "void" &&
            it.paramTypeNames == listOf(vector.name, "java.lang.String", modifier, "long", composer, "int", "int") }.one("vector icon renderer"))
        method("editIcon", bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create().usingEqStrings("Outlined.Edit")))
            .filter { Modifier.isStatic(it.modifiers) && it.paramCount == 0 && it.returnTypeName == vector.name }.one("edit icon"))
        val constructors = bubble.invokes.filter { constructor -> constructor.isConstructor &&
            constructor.declaredClass!!.methods.any { m -> m.paramTypeNames == List(2) { "java.lang.Object" } &&
                m.returnTypeName == "java.lang.Object" && m.invokes.any { it.descriptor == item.descriptor } } }.distinctBy { it.descriptor }
        check(constructors.size in 1..2) { "Expected shared or separate selection content" }
        val roles = HashSet<String>()
        for (constructor in constructors) {
            val construction = flow.calls(bubble.descriptor).filter { it.descriptor == constructor.descriptor }.single()
            val writes = flow.writes(constructor.descriptor).filter { it.receiver == HostDexCalls.Parameter(0) }
            fun captured(source: HostDexCalls.Value) = writes.filter { write ->
                (write.value as? HostDexCalls.Parameter)?.let { construction.arguments[it.index] == source } == true
            }.single().field
            val floating = construction.arguments.contains(HostDexCalls.Parameter(1))
            val role = if (constructors.size == 1) "shared" else if (floating) "floating" else "inline"
            check(roles.add(role)) { "Duplicate selection content role $role" }
            val content = constructor.declaredClass!!.methods.filter { !Modifier.isStatic(it.modifiers) &&
                it.paramTypeNames == List(2) { "java.lang.Object" } && it.returnTypeName == "java.lang.Object" &&
                it.invokes.any { invoked -> invoked.descriptor == item.descriptor } }.one("$role content")
            method("$role.content", content)
            out["constructor:$role.content"] = constructor.descriptor
            out["field:$role.actions"] = captured(HostDexCalls.Parameter(0))
            val itemCall = flow.calls(content.descriptor).filter { it.descriptor == item.descriptor }.single()
            out["field:$role.tint"] = (itemCall.arguments[2] as? HostDexCalls.Field)?.descriptor
                ?: error("Selection $role tint has no field provenance")
            check(writes.any { it.field == out.getValue("field:$role.tint") && it.value is HostDexCalls.Parameter })
            if (floating) out["field:$role.arrow"] = captured(HostDexCalls.Parameter(1))
            if (role == "shared") {
                check(floating && bubble.paramCount == 8)
                val captures = flow.capturedFields(bridge, construction)
                out["field:shared.inline"] = captures.entries.single { (field, value) ->
                    field.endsWith(":Z") && (value as? HostDexCalls.Call)?.descriptor == "Ljava/lang/Boolean;->booleanValue()Z"
                }.key
                val preview = content.usingFields.map { it.field }.distinctBy { it.descriptor }.single {
                    it.declaredClassName == content.className && it.typeName == "java.lang.String" && it.descriptor in captures }
                out["field:shared.preview"] = preview.descriptor
                val previewCall = flow.calls(content.descriptor).single { it.descriptor == ui.getValue("method:text") &&
                    it.arguments.firstOrNull() == HostDexCalls.Field(preview.descriptor) }
                check(previewCall.arguments[2] == HostDexCalls.Field(out.getValue("field:shared.tint")))
                out["field:shared.previewStyle"] = (previewCall.arguments[15] as HostDexCalls.Field).descriptor
                out["value:preview.textMask"] = (previewCall.arguments.last() as HostDexCalls.Literal).value.toString()
                val scroll = previewCall.arguments[1] as HostDexCalls.Call
                val height = scroll.arguments[0] as HostDexCalls.Call
                val state = scroll.arguments[1] as HostDexCalls.Call
                val scrollMethod = requireNotNull(bridge.getMethodData(scroll.descriptor))
                val stateMethod = requireNotNull(bridge.getMethodData(state.descriptor))
                val heightMethod = requireNotNull(bridge.getMethodData(height.descriptor))
                check(stateMethod.paramTypeNames == listOf(composer))
                check(scrollMethod.paramTypeNames == listOf(modifier, stateMethod.returnTypeName, "int") && scrollMethod.returnTypeName == modifier)
                check(heightMethod.paramTypeNames == listOf(modifier, "float", "float", "int") && heightMethod.returnTypeName == modifier)
                method("preview.scroll", scrollMethod)
                method("preview.state", stateMethod)
                method("preview.height", heightMethod)
                out["method:preview.typography"] = ui.getValue("method:typography")
                out["value:preview.scrollMask"] = (scroll.arguments[2] as HostDexCalls.Literal).value.toString()
                out["value:preview.heightMask"] = (height.arguments[3] as HostDexCalls.Literal).value.toString()
                out["value:preview.maxHeightBits"] = (height.arguments[2] as HostDexCalls.Literal).value.toString()
                val divider = flow.calls(content.descriptor).filter { it.descriptor == ui.getValue("method:background") }
                    .mapNotNull { (it.arguments[1] as? HostDexCalls.Field)?.descriptor }.distinct().single()
                check(divider in captures && divider != out.getValue("field:shared.tint"))
                out["field:shared.dividerTint"] = divider
            }
            val branchWrites = writes.filter { it.field.substringAfter(':') in setOf("B", "I") }
            check(branchWrites.size <= 1)
            out["value:$role.branchCount"] = branchWrites.size.toString()
            branchWrites.singleOrNull()?.let { write ->
                val value = when (val source = write.value) {
                    is HostDexCalls.Literal -> source
                    is HostDexCalls.Parameter -> construction.arguments[source.index] as? HostDexCalls.Literal
                    else -> null
                } ?: error("Selection $role branch lacks constant call-site proof")
                out["field:$role.tag"] = write.field
                out["value:$role.tag"] = value.value.toString()
            }
        }
        check(roles == setOf("shared") || roles == setOf("inline", "floating"))
        return out
    }
}
