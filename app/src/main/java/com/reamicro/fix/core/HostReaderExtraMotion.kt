package com.reamicro.fix.core

import com.reamicro.fix.xposed.HookRuntime
import java.lang.reflect.Modifier
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData

/** Additional motion symbols are optional and resolved from the reader's call graph. */
internal object HostReaderExtraMotion {
    internal fun query(bridge: DexKitBridge): Map<String, String> = runCatching { curl(bridge) }.getOrElse {
        HookRuntime.logError("ReaMicro curl motion unavailable", it)
        emptyMap()
    }

    private fun List<MethodData>.one(label: String): MethodData = distinctBy { it.descriptor }.let {
        it.singleOrNull() ?: error("$label: expected one candidate, found ${it.size}: ${it.map { m -> m.descriptor }}")
    }

    private fun MethodData.postsDelayed() = invokes.any {
        it.descriptor == "Landroid/view/View;->postDelayed(Ljava/lang/Runnable;J)Z"
    }

    private fun curl(bridge: DexKitBridge): Map<String, String> {
        // Android keeps the override name even when R8 renames the view's setters.
        val dispatch = bridge.findMethod(FindMethod.create().matcher(MethodMatcher.create()
            .name("dispatchTouchEvent").paramTypes("android.view.MotionEvent").returnType("boolean")))
            .filter { it.declaredClass?.superClass?.name == "android.widget.FrameLayout" && it.postsDelayed() }
            .one("reader curl dispatch")
        val owner = requireNotNull(dispatch.declaredClass)
        val ownerConstructor = owner.methods.filter {
            it.isConstructor && it.paramTypeNames == listOf("android.content.Context")
        }.one("reader curl controller constructor")
        // Only the duration setter runs both when the child is created and during a touch.
        val duration = dispatch.invokes.filter { setter ->
            setter.isMethod && !Modifier.isStatic(setter.modifiers) && setter.paramTypeNames == listOf("int") &&
                setter.returnTypeName == "void" && ownerConstructor.invokes.any { it.descriptor == setter.descriptor }
        }.one("curl duration setter")
        val child = requireNotNull(duration.declaredClass)
        check(ownerConstructor.invokes.any {
            it.className == child.name && it.isMethod && it.paramTypeNames == listOf("long") && it.returnTypeName == "void"
        }) { "Missing curl jump duration setter" }
        val synthetic = owner.methods.filter {
            it.paramTypeNames == listOf("float", "float", "int", "long") && it.returnTypeName == "void" &&
                it.invokes.any { m -> m.className == "android.view.MotionEvent" && m.name == "obtain" }
        }.one("reader curl synthetic touch")
        val cleanup = owner.methods.filter {
            it.paramCount == 0 && it.returnTypeName == "void" && it.postsDelayed() &&
                it.invokes.any { m -> m.className == child.name && m.paramCount == 0 && m.returnTypeName == "long" }
        }.one("reader curl overlay cleanup")
        fun runOf(constructor: MethodData) = constructor.declaredClass?.methods.orEmpty().filter {
            it.name == "run" && it.paramCount == 0 && it.returnTypeName == "void"
        }.one("curl owned Runnable")
        val firstConstructor = dispatch.invokes.filter {
            it.isConstructor && it.paramTypeNames == listOf(owner.name, "long", "float", "float", "float")
        }.one("curl first synthetic move")
        val first = runOf(firstConstructor)
        check(first.invokes.any { it.descriptor == synthetic.descriptor })
        val finishConstructor = first.invokes.filter {
            it.isConstructor && it.paramTypeNames == listOf(owner.name, "long", "float", "float", "byte")
        }.one("curl synthetic move/up")
        val finish = runOf(finishConstructor)
        check(finish.invokes.any { it.descriptor == synthetic.descriptor } &&
            finish.invokes.any { it.descriptor == duration.descriptor })
        val maintenanceConstructor = ownerConstructor.invokes.filter {
            it.isConstructor && it.paramTypeNames == listOf(owner.name, "byte")
        }.one("curl maintenance callbacks")
        val maintenance = runOf(maintenanceConstructor)
        check(maintenance.invokes.any { it.descriptor == duration.descriptor })
        val detach = owner.methods.filter {
            it.name == "onDetachedFromWindow" && it.paramCount == 0 && it.returnTypeName == "void"
        }.one("curl controller detach")
        return mapOf(
            "constructor:extraCurlOwner" to ownerConstructor.descriptor,
            "extraCurlDuration" to duration.descriptor,
            "extraCurlDispatch" to dispatch.descriptor,
            "extraCurlTouch" to synthetic.descriptor,
            "extraCurlCleanup" to cleanup.descriptor,
            "extraCurlFirst" to first.descriptor,
            "extraCurlFinish" to finish.descriptor,
            "extraCurlMaintenance" to maintenance.descriptor,
            "extraCurlDetach" to detach.descriptor,
            "field:extraCurlChild" to owner.fields.single { !Modifier.isStatic(it.modifiers) && it.typeName == child.name }.descriptor,
            "field:extraCurlFirstOwner" to requireNotNull(first.declaredClass).fields.single {
                !Modifier.isStatic(it.modifiers) && it.typeName == owner.name }.descriptor,
            "field:extraCurlFinishOwner" to requireNotNull(finish.declaredClass).fields.single {
                !Modifier.isStatic(it.modifiers) && it.typeName == owner.name }.descriptor,
            "field:extraCurlMaintenanceOwner" to requireNotNull(maintenance.declaredClass).fields.single {
                !Modifier.isStatic(it.modifiers) && it.typeName == owner.name }.descriptor,
        )
    }
}
