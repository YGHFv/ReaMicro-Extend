package com.reamicro.fix.core

import android.app.Application
import com.highcapable.kavaref.condition.FieldCondition
import com.highcapable.kavaref.condition.MethodCondition
import com.highcapable.kavaref.condition.type.Modifiers
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * 宿主反射的唯一入口。
 *
 * 业务代码始终写未混淆的逻辑名；动态查询命中时改写为真实名，未命中或宿主未混淆时
 * 原样透传。已经解析的契约缺失、歧义或链接失败时终止该次绑定，不猜测其他成员。
 */
private val sharedHostMembers by lazy { HostMembers() }

/** 缓存实际 Class 与成员；逻辑映射仍在每次调用时解析，热重载释放旧代际缓存。 */
internal fun hostMembers(): HostMembers = sharedHostMembers

/** 结构校验只检查当前类的声明，不能混入继承的成员或逻辑名映射。 */
internal fun Class<*>.declaredHostMethods(condition: MethodCondition<*>.() -> Unit = {}): List<Method> =
    HostQuerySession.bindingMembers().declaredMethods(this, condition)

internal fun Class<*>.declaredHostFields(condition: FieldCondition<*>.() -> Unit): List<Field> =
    HostQuerySession.bindingMembers().declaredFields(this, condition)

internal fun Class<*>.hostInstanceFields(): Set<Field> =
    declaredHostFields { modifiersNot(Modifiers.STATIC) }.toSet()

internal fun Class<*>.declaredHostConstructors(): List<Constructor<*>> =
    HostQuerySession.bindingMembers().declaredConstructors(this)

internal fun Class<*>.hostConstructor(vararg types: Class<*>): Constructor<*> =
    HostQuerySession.bindingMembers().constructor(this, types.toList())
        ?: throw NoSuchMethodException("$name#<init>${types.contentToString()}")

internal fun Class<*>.publicHostConstructor(vararg types: Class<*>): Constructor<*> =
    hostConstructor(*types).takeIf { Modifier.isPublic(it.modifiers) }
        ?: throw NoSuchMethodException("$name#<init>${types.contentToString()}")

/** 启动初期可能还没有 Application，只缓存方法，按需读取当前实例。 */
internal fun currentHostApplication(): Application? = runCatching {
    val members = hostMembers()
    val thread = members.namedClass("android.app.ActivityThread", Application::class.java.classLoader)
    members.method(thread, "currentApplication", HostMethodParameters.Exact(emptyList()),
        staticOnly = true, returnType = Application::class.java)?.invoke(null) as? Application
}.getOrNull()

/** 未登记的稳定名称原样加载；显式映射失效时保留 ClassNotFoundException。 */
fun ClassLoader.hostClass(name: String): Class<*> =
    hostMembers().namedClass(HostSymbols.resolveClass(name), this)

/** 通过当前查询结果和类型别名比较逻辑类型，兼容宿主混淆后的名称。 */
fun typeMatches(type: Class<*>?, logicalName: String): Boolean {
    if (type == null) return false
    val resolved = HostSymbols.resolveClass(logicalName)
    return try {
        val expected = hostMembers().namedClass(resolved, type.classLoader)
        expected == type ||
            // R8 可收窄接口和抽象类。描述符绑定另行使用严格 Class 相等，不采用此规则。
            (expected != Any::class.java && (expected.isInterface || Modifier.isAbstract(expected.modifiers)) &&
                expected.isAssignableFrom(type))
    } catch (_: ClassNotFoundException) {
        false
    }
}

/** 使用动态解析的完整实际名称；包括 Kotlin 值类后缀，调用方仍需过滤参数签名。 */
fun Method.hostNameMatches(logicalName: String): Boolean =
    // declaringClass 通常是混淆后的实际类名，先反查逻辑 owner 再查成员映射。
    name == HostSymbols.resolveMethodName(declaringClass, logicalName)

fun Field.hostNameMatches(logicalName: String): Boolean =
    name == HostSymbols.resolveFieldName(declaringClass, logicalName)

/** 按完整签名定位，区分参数相同但返回值不同的桥接方法。 */
fun Class<*>.hostMethodReturning(name: String, returnType: Class<*>, vararg types: Class<*>): Method {
    val methods = findHostMethods(name, HostMethodParameters.Exact(types.toList()), returnType)
    return HostMembers.uniqueMethod(methods, "${this.name}#$name")
        ?: throw NoSuchMethodException("${this.name}#$name -> ${returnType.name}")
}

fun Class<*>.hostMethodsNamed(name: String): List<Method> =
    HostMembers.distinctOverloads(findHostMethods(name, HostMethodParameters.All), "${this.name}#$name")

fun Class<*>.hostField(name: String): Field = findHostField(name, hostMembers())
    ?: throw NoSuchFieldException("${this.name}#$name")

fun Class<*>.hostFieldOrNull(name: String): Field? = try {
    hostField(name)
} catch (_: NoSuchFieldException) {
    null
}

fun Any?.hostField(name: String): Field? {
    val target = this ?: return null
    return target.javaClass.hostFieldOrNull(name)
}

/** 映射必须在缓存之外解析，以便新安装的 DexKit 描述符立刻生效。 */
private fun Class<*>.findHostMethods(
    name: String,
    parameters: HostMethodParameters,
    returnType: Class<*>? = null,
): List<Method> {
    val members = hostMembers()
    HostSymbols.methodDescriptor(this, name)?.let { descriptor ->
        val method = members.describedMethod(descriptor, classLoader)
        method.checkHostReceiver(this)
        if (!parameters.matches(method.parameterTypes.toList())) return emptyList()
        if (returnType != null && method.returnType != returnType) return emptyList()
        return listOf(method)
    }
    relocatedMethods(name, parameters, members, returnType)?.let { return it }
    val names = mappedMethodNames(name).ifEmpty { listOf(name) }
    return names.flatMap { members.methods(this, it, parameters, returnType = returnType) }
}

private fun Method.checkHostReceiver(receiver: Class<*>) {
    val isStatic = Modifier.isStatic(modifiers)
    require(isStatic || declaringClass.isAssignableFrom(receiver)) {
        "Host method owner ${declaringClass.name} is incompatible with ${receiver.name}: $this"
    }
    if (declaringClass != receiver && declaringClass.isInterface && declaringClass.isAssignableFrom(receiver)) {
        require(!isStatic && Modifier.isPublic(modifiers)) {
            "Interface static/private method is not inherited by ${receiver.name}: $this"
        }
    }
}

private fun Class<*>.findHostField(name: String, members: HostMembers): Field? {
    HostSymbols.fieldDescriptor(this, name)?.let { descriptor ->
        return members.describedField(descriptor, classLoader).also {
            require(it.declaringClass.isAssignableFrom(this)) { "Queried field owner does not match ${this.name}: $it" }
        }
    }
    val actualClass = this.name
    val mappedNames = buildSet {
        add(HostSymbols.resolveFieldName(this@findHostField, name))
        HostSymbols.logicalClassesOf(actualClass).forEach { add(HostSymbols.resolveFieldName(it, name)) }
    }.filter { it != name }
    val mapped = mappedNames.mapNotNull { members.field(this, it) }.distinct()
    require(mapped.size <= 1) { "Ambiguous host field ${this.name}#$name: ${mapped.joinToString()}" }
    return if (mappedNames.isNotEmpty()) mapped.singleOrNull() else members.field(this, name)
}

private fun Class<*>.mappedMethodNames(name: String): List<String> {
    return buildSet {
        add(HostSymbols.resolveMethodName(this@mappedMethodNames, name))
        // 合并门面可能有多个逻辑别名；不能用别名的枚举顺序选择同签名函数。
        for (type in hostMembers().hierarchyOf(this@mappedMethodNames)) {
            val candidates = HostSymbols.logicalClassesOf(type.name).mapNotNull { logical ->
                if (HostSymbols.resolveMethodOwner(logical, name) != type.name) null
                else HostSymbols.resolveMethodName(logical, name).takeIf { it != name }
            }
            addAll(candidates)
        }
    }.filter { it != name }
}

/** null 表示无重定位；空集合表示已有重定位但该签名缺失，不允许回旧门面猜短名。 */
private fun Class<*>.relocatedMethods(
    name: String,
    parameters: HostMethodParameters,
    members: HostMembers,
    returnType: Class<*>? = null,
): List<Method>? {
    val routes = members.hierarchyOf(this).flatMap { type ->
        HostSymbols.logicalClassesOf(type.name).mapNotNull { logical ->
            val owner = HostSymbols.resolveMethodOwner(logical, name)
            if (owner == HostSymbols.resolveClass(logical)) null
            else owner to HostSymbols.resolveMethodName(logical, name)
        }
    }.distinct()
    if (routes.isEmpty()) return null
    return routes.flatMap { (owner, resolvedName) ->
        val target = members.namedClass(owner, classLoader)
        members.methods(target, resolvedName, parameters, staticOnly = true, returnType = returnType)
    }.distinct()
}
