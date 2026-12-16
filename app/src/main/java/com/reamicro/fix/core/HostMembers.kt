package com.reamicro.fix.core

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.FieldCondition
import com.highcapable.kavaref.condition.MethodCondition
import com.highcapable.kavaref.condition.base.ExecutableCondition
import com.highcapable.kavaref.condition.type.Modifiers
import com.highcapable.kavaref.extension.makeAccessible
import com.highcapable.kavaref.resolver.processor.MemberProcessor
import org.luckypray.dexkit.wrap.DexClass
import org.luckypray.dexkit.wrap.DexField
import org.luckypray.dexkit.wrap.DexMethod
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.util.Collections
import java.util.IdentityHashMap

/** 参数类型保留 Class 身份；不同 ClassLoader 中的同名类型不能互换。 */
internal sealed class HostMethodParameters {
    abstract fun matches(types: List<Class<*>>): Boolean

    class Exact(types: List<Class<*>>) : HostMethodParameters() {
        val types = types.toList()
        override fun matches(types: List<Class<*>>) = types == this.types
        override fun equals(other: Any?) = other is Exact && types == other.types
        override fun hashCode() = types.hashCode()
    }

    object All : HostMethodParameters() {
        override fun matches(types: List<Class<*>>) = true
    }
}

/**
 * 只接收已经解析过的真实成员名。缓存属于宿主绑定或可清理的模块代际，键保留 Class 身份。
 * 逻辑符号每次由调用层重新解析，因此 DexKit 增补映射不会命中旧的逻辑名缓存。
 */
internal class HostMembers {
    private val lock = Any()
    private var retired = false
    private data class MethodKey(
        val type: Class<*>,
        val name: String,
        val parameters: HostMethodParameters,
        val staticOnly: Boolean?,
        val returnType: Class<*>?,
    )

    private data class MethodSignature(val name: String, val parameters: List<Class<*>>)
    private data class ConstructorKey(val type: Class<*>, val parameters: List<Class<*>>)
    // ClassLoader may override equals/hashCode. Cache by identity, including the bootstrap loader.
    private val typeCache = IdentityHashMap<ClassLoader?, MutableMap<String, Class<*>>>()
    private val classDescriptorCache = IdentityHashMap<ClassLoader?, MutableMap<String, Class<*>>>()
    private val descriptorCache = IdentityHashMap<ClassLoader?, MutableMap<String, Method>>()
    private val fieldDescriptorCache = IdentityHashMap<ClassLoader?, MutableMap<String, Field>>()
    private val constructorDescriptorCache = IdentityHashMap<ClassLoader?, MutableMap<String, Constructor<*>>>()
    private val hierarchyCache = HashMap<Class<*>, List<Class<*>>>()
    private val symbolHierarchyCache = HashMap<Class<*>, List<Class<*>>>()
    private val methodCache = HashMap<MethodKey, List<Method>>()
    private val fieldCache = HashMap<Pair<Class<*>, String>, Field?>()
    private val constructorCache = HashMap<ConstructorKey, Constructor<*>?>()
    private val processor = StrictMembers()

    init {
        HostMemberCaches.track(this)
    }

    /** 每个缓存实例都退场；后续的旧代际回调不得重新填充宿主成员。 */
    internal fun retire() = synchronized(lock) {
        retired = true
        typeCache.clear()
        classDescriptorCache.clear()
        hierarchyCache.clear()
        symbolHierarchyCache.clear()
        methodCache.clear()
        fieldCache.clear()
        constructorCache.clear()
        descriptorCache.clear()
        fieldDescriptorCache.clear()
        constructorDescriptorCache.clear()
        processor.clear()
    }

    private fun requireActive() {
        check(!retired) { "Host reflection belongs to a retired module generation" }
    }

    private fun Class<*>.scope() = resolve().processor(processor).optional(silent = true)

    // KavaRef 的空参数列表不限制签名，显式指定无参才能区分同名重载。
    private fun ExecutableCondition<*, *, *>.exactParameters(types: List<Class<*>>) {
        if (types.isEmpty()) emptyParameters() else parameters(*types.toTypedArray())
    }

    fun declaredMethods(type: Class<*>, condition: MethodCondition<*>.() -> Unit): List<Method> = synchronized(lock) {
        requireActive()
        type.scope().method(condition).map { it.self }
    }

    fun declaredFields(type: Class<*>, condition: FieldCondition<*>.() -> Unit): List<Field> = synchronized(lock) {
        requireActive()
        type.scope().field(condition).map { it.self }
    }

    fun declaredConstructors(type: Class<*>): List<Constructor<*>> = synchronized(lock) {
        requireActive()
        type.scope().constructor {}.map { it.self }
    }

    fun bind(key: String, value: String, loader: ClassLoader): Any = when {
        key.startsWith("class:") -> describedClass(value, loader)
        key.startsWith("method:") -> describedMethod(value, loader)
        key.startsWith("constructor:") -> describedConstructor(value, loader)
        key.startsWith("field:") -> describedField(value, loader)
        else -> value
    }

    /** Only successful lookups are cached: a missing class can become available in a later split. */
    fun namedClass(name: String, loader: ClassLoader?): Class<*> = synchronized(lock) {
        requireActive()
        typeCache.getOrPut(loader) { HashMap() }.getOrPut(name) {
            descriptorType(name, loader)
        }
    }

    fun hierarchyOf(type: Class<*>): List<Class<*>> = synchronized(lock) {
        requireActive()
        hierarchyCache.getOrPut(type) { Collections.unmodifiableList(hierarchy(type)) }
    }

    /** Logical mappings historically visit interfaces before the superclass. Raw members use hierarchyOf. */
    fun symbolHierarchyOf(type: Class<*>): List<Class<*>> = synchronized(lock) {
        requireActive()
        symbolHierarchyCache.getOrPut(type) {
            val owners = linkedSetOf<Class<*>>()
            fun visit(owner: Class<*>?) {
                if (owner == null || !owners.add(owner)) return
                owner.interfaces.forEach(::visit)
                visit(owner.superclass)
            }
            visit(type)
            Collections.unmodifiableList(owners.toList())
        }
    }

    /** 验证描述符只加载类型；静态初始化仍由实际调用、字段读取或构造触发。 */
    fun describedClass(descriptor: String, loader: ClassLoader?): Class<*> = synchronized(lock) {
        requireActive()
        classDescriptorCache.getOrPut(loader) { HashMap() }.getOrPut(descriptor) {
            namedClass(DexClass(descriptor).typeName, loader)
        }
    }

    /** DexKit 的返回类型也是签名的一部分；不能把 bridge 自动替换成另一个返回类型。 */
    fun describedMethod(descriptor: String, loader: ClassLoader?): Method = synchronized(lock) {
        requireActive()
        descriptorCache.getOrPut(loader) { HashMap() }.getOrPut(descriptor) {
            val dex = DexMethod(descriptor)
            require(dex.isMethod) { "Expected host method descriptor: $descriptor" }
            val owner = namedClass(dex.className, loader)
            val expected = dex.paramTypeNames.map { namedClass(it, owner.classLoader) }
            val expectedReturn = namedClass(dex.returnTypeName, owner.classLoader)
            val candidates = declaredMethods(owner) {
                name(dex.name)
                exactParameters(expected)
                returnType(expectedReturn)
            }
            unique(candidates, descriptor)?.accessible() ?: throw NoSuchMethodException(descriptor)
        }
    }

    fun describedField(descriptor: String, loader: ClassLoader?): Field = synchronized(lock) {
        requireActive()
        fieldDescriptorCache.getOrPut(loader) { HashMap() }.getOrPut(descriptor) {
            val dex = DexField(descriptor)
            val owner = namedClass(dex.className, loader)
            val expected = namedClass(dex.typeName, owner.classLoader)
            val candidates = declaredFields(owner) {
                name(dex.name)
                type(expected)
            }
            unique(candidates, descriptor)?.accessible() ?: throw NoSuchFieldException(descriptor)
        }
    }

    fun describedConstructor(descriptor: String, loader: ClassLoader?): Constructor<*> = synchronized(lock) {
        requireActive()
        constructorDescriptorCache.getOrPut(loader) { HashMap() }.getOrPut(descriptor) {
            val dex = DexMethod(descriptor)
            require(dex.isConstructor && dex.returnTypeName == "void") { "Expected constructor: $descriptor" }
            val owner = namedClass(dex.className, loader)
            constructor(owner, dex.paramTypeNames.map { namedClass(it, owner.classLoader) })
                ?: throw NoSuchMethodException(descriptor)
        }
    }

    fun methods(
        type: Class<*>,
        methodName: String,
        query: HostMethodParameters = HostMethodParameters.All,
        staticOnly: Boolean? = null,
        returnType: Class<*>? = null,
    ): List<Method> = synchronized(lock) {
        requireActive()
        val key = MethodKey(type, methodName, query, staticOnly, returnType)
        methodCache.getOrPut(key) {
            // KavaRef 的 superclass 命中一层即返回。这里须收齐父类重载和接口，才能判断覆盖和歧义。
            val candidates = hierarchyOf(type).flatMap { owner ->
                declaredMethods(owner) {
                    name(methodName)
                    if (query is HostMethodParameters.Exact) exactParameters(query.types)
                    key.returnType?.let { returnType(it) }
                    if (staticOnly == true) modifiers(Modifiers.STATIC)
                    if (staticOnly == false) modifiersNot(Modifiers.STATIC)
                    if (owner != type && owner.isInterface) {
                        modifiers(Modifiers.PUBLIC)
                        modifiersNot(Modifiers.STATIC)
                    }
                }
            }
            val selected = candidates.groupBy { MethodSignature(it.name, it.parameterTypes.toList()) }
                .values.map { selectOverride(it, "${type.name}#$methodName").accessible() }
            Collections.unmodifiableList(selected)
        }
    }

    fun method(
        type: Class<*>,
        name: String,
        parameters: HostMethodParameters,
        staticOnly: Boolean? = null,
        returnType: Class<*>? = null,
    ): Method? = uniqueMethod(methods(type, name, parameters, staticOnly, returnType), "${type.name}#$name")

    fun field(type: Class<*>, fieldName: String): Field? = synchronized(lock) {
        requireActive()
        val key = type to fieldName
        if (fieldCache.containsKey(key)) return@synchronized fieldCache[key]
        // 类链取最近的声明。接口须比较全部候选，避免按声明顺序选择无关的同名常量。
        val candidates = type.scope().field {
            name(fieldName)
            superclass()
        }.map { it.self }.ifEmpty {
            val fields = hierarchyOf(type).filter { it.isInterface && it != type }
                .flatMap { owner -> declaredFields(owner) { name(fieldName) } }
            fields.filter { candidate ->
                fields.none { other ->
                    candidate.declaringClass != other.declaringClass &&
                        candidate.declaringClass.isAssignableFrom(other.declaringClass)
                }
            }
        }
        unique(candidates, "${type.name}#$fieldName")?.accessible().also { fieldCache[key] = it }
    }

    fun constructor(type: Class<*>, types: List<Class<*>>): Constructor<*>? = synchronized(lock) {
        requireActive()
        val key = ConstructorKey(type, types.toList())
        if (constructorCache.containsKey(key)) return@synchronized constructorCache[key]
        val candidates = type.scope().constructor {
            exactParameters(key.parameters)
        }.map { it.self }
        unique(candidates, "${type.name}#<init>")?.accessible()
            .also { constructorCache[key] = it }
    }

    companion object {
        /** 类链优先，再遍历接口；不依赖反射数组或接口声明顺序挑选成员。 */
        fun hierarchy(type: Class<*>): List<Class<*>> {
            val classes = generateSequence<Class<*>>(type) { it.superclass }.toList()
            val interfaces = linkedSetOf<Class<*>>()
            fun visit(owner: Class<*>) {
                owner.interfaces.forEach { if (interfaces.add(it)) visit(it) }
            }
            classes.forEach(::visit)
            return classes + interfaces
        }

        fun uniqueMethod(
            methods: List<Method>,
            description: String,
        ): Method? = unique(methods, description)

        /** 重定位到不同实际方法时不能靠遍历顺序或返回值替调用方决定。 */
        fun distinctOverloads(methods: List<Method>, description: String): List<Method> =
            methods.distinct().groupBy { it.parameterTypes.toList() }
                .values.map { requireNotNull(unique(it, description)) }

        private fun selectOverride(methods: List<Method>, description: String): Method {
            val candidates = methods.distinct()
            // 类的方法实现优先于接口声明，包括 Object 提供的方法。
            val implementations = candidates.filter { !it.declaringClass.isInterface }.ifEmpty { candidates }
            val nearest = implementations.filter { candidate ->
                implementations.none { other ->
                    candidate.declaringClass != other.declaringClass &&
                        candidate.declaringClass.isAssignableFrom(other.declaringClass)
                }
            }
            // DEX permits same-name/same-parameter methods with distinct return types.
            // Only compiler bridges may be collapsed; two ordinary methods are separate contracts.
            require(nearest.groupBy { it.declaringClass }.values.none { declared ->
                declared.count { !it.isBridge } > 1
            }) {
                "Return type required for host method $description: ${nearest.joinToString()}"
            }
            val covariant = nearest.filter { candidate ->
                // A same-parameter member in a child is an override only when its return
                // type also satisfies the parent contract. DEX may contain unrelated returns.
                implementations.all { it.returnType.isAssignableFrom(candidate.returnType) }
            }
            val preferred = covariant.filterNot { it.isBridge }.ifEmpty { covariant }
            require(preferred.size == 1) {
                "Ambiguous host method $description: ${candidates.joinToString()}"
            }
            return preferred.single()
        }

        private fun <T> unique(values: List<T>, description: String): T? {
            val candidates = values.distinct()
            require(candidates.size <= 1) {
                "Ambiguous host member $description: ${candidates.joinToString()}"
            }
            return candidates.singleOrNull()
        }

        private fun descriptorType(name: String, loader: ClassLoader?): Class<*> {
            if (name.endsWith("[]")) {
                return java.lang.reflect.Array.newInstance(descriptorType(name.removeSuffix("[]"), loader), 0).javaClass
            }
            return when (name) {
                "void" -> Void.TYPE
                "boolean" -> java.lang.Boolean.TYPE
                "byte" -> java.lang.Byte.TYPE
                "short" -> java.lang.Short.TYPE
                "char" -> java.lang.Character.TYPE
                "int" -> java.lang.Integer.TYPE
                "long" -> java.lang.Long.TYPE
                "float" -> java.lang.Float.TYPE
                "double" -> java.lang.Double.TYPE
                else -> Class.forName(name, false, loader)
            }
        }
    }
}

internal fun <T : Member> T.accessible(): T = apply {
    makeAccessible { cause -> throw IllegalAccessException("Cannot access $this").initCause(cause) }
}

/** 只在 HostMembers 持锁时使用。保留缺失依赖等链接错误，让绑定立即失败。 */
private class StrictMembers : MemberProcessor.Resolver() {
    private val methods = HashMap<Class<*>, List<Method>>()
    private val fields = HashMap<Class<*>, List<Field>>()
    private val constructors = HashMap<Class<*>, List<Constructor<*>>>()

    fun clear() {
        methods.clear()
        fields.clear()
        constructors.clear()
    }

    override fun <T : Any> getDeclaredMethods(declaringClass: Class<T>): List<Method> =
        methods.getOrPut(declaringClass) { declaringClass.declaredMethods.toList() }

    override fun <T : Any> getDeclaredFields(declaringClass: Class<T>): List<Field> =
        fields.getOrPut(declaringClass) { declaringClass.declaredFields.toList() }

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> getDeclaredConstructors(declaringClass: Class<T>): List<Constructor<T>> =
        constructors.getOrPut(declaringClass) { declaringClass.declaredConstructors.toList() } as List<Constructor<T>>
}
