package com.reamicro.fix.core

import com.highcapable.kavaref.KavaRef.Companion.resolve
import com.highcapable.kavaref.condition.FieldCondition
import com.highcapable.kavaref.condition.MethodCondition
import com.highcapable.kavaref.condition.base.ExecutableCondition
import com.highcapable.kavaref.condition.type.Modifiers
import com.highcapable.kavaref.extension.makeAccessible
import com.highcapable.kavaref.resolver.processor.MemberProcessor
import org.luckypray.dexkit.util.DexSignUtil
import java.lang.invoke.MethodType
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.util.Collections
import java.util.IdentityHashMap

/** 只拆出成员名和声明类。签名由声明类的加载器解析一次，避免先把每个参数转成字符串再解析。 */
internal class HostMemberDescriptor(descriptor: String, separator: Char) {
    val className: String
    val name: String
    val signatureStart: Int

    init {
        val arrow = descriptor.indexOf("->")
        val start = arrow + 2
        signatureStart = descriptor.indexOf(separator, start)
        require(arrow > 0 && signatureStart > start && signatureStart < descriptor.lastIndex) {
            "Invalid host member descriptor: $descriptor"
        }
        className = DexSignUtil.getTypeName(descriptor.substring(0, arrow))
        name = descriptor.substring(start, signatureStart)
    }
}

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

    private class LoaderCache(private val loader: ClassLoader?) {
        private val types = HashMap<String, Class<*>>()
        private val classes = HashMap<String, Class<*>>()
        val methods = HashMap<String, Method>()
        val fields = HashMap<String, Field>()
        val constructors = HashMap<String, Constructor<*>>()

        // 动态分包可能稍后加载，只记录成功的查询。
        fun type(name: String): Class<*> = types.getOrPut(name) { Class.forName(name, false, loader) }

        fun named(name: String): Class<*> {
            if (name.endsWith("[]")) {
                return java.lang.reflect.Array.newInstance(named(name.removeSuffix("[]")), 0).javaClass
            }
            return try {
                type(name)
            } catch (error: ClassNotFoundException) {
                primitive(name) ?: throw error
            }
        }

        // DEX 允许混淆后的类名与基本类型同名。例如 Lint; 和 I 转成 Java 名称后都是 int。
        fun descriptor(value: String): Class<*> = classes.getOrPut(value) {
            when {
                value.startsWith('L') -> type(DexSignUtil.getTypeName(value))
                value.startsWith('[') -> type(value.replace('/', '.'))
                else -> requireNotNull(primitive(DexSignUtil.getTypeName(value)))
            }
        }
    }

    // 自定义 ClassLoader 可能覆写 equals，必须按实例区分，包括引导类加载器 null。
    private val loaders = IdentityHashMap<ClassLoader?, LoaderCache>()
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
        loaders.clear()
        hierarchyCache.clear()
        symbolHierarchyCache.clear()
        methodCache.clear()
        fieldCache.clear()
        constructorCache.clear()
        processor.clear()
    }

    private fun requireActive() {
        check(!retired) { "Host reflection belongs to a retired module generation" }
    }

    private fun Class<*>.scope() = resolve().processor(processor).optional(silent = true)

    // 空的 vararg 不限制签名，VagueType 也会被 KavaRef 视为通配符。描述符必须逐个匹配 Class。
    private fun ExecutableCondition<*, *, *>.exactParameters(types: List<Class<*>>) {
        if (types.isEmpty()) emptyParameters() else parameters { actual -> actual == types }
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

    private fun cache(loader: ClassLoader?): LoaderCache {
        requireActive()
        return loaders.getOrPut(loader) { LoaderCache(loader) }
    }

    fun namedClass(name: String, loader: ClassLoader?): Class<*> = synchronized(lock) {
        cache(loader).named(name)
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
        cache(loader).descriptor(descriptor)
    }

    /** DexKit 的返回类型也是签名的一部分；不能把 bridge 自动替换成另一个返回类型。 */
    fun describedMethod(descriptor: String, loader: ClassLoader?): Method = synchronized(lock) {
        val source = cache(loader)
        source.methods.getOrPut(descriptor) {
            val dex = HostMemberDescriptor(descriptor, '(')
            require(dex.name != "<init>" && dex.name != "<clinit>") { "Expected host method descriptor: $descriptor" }
            val owner = source.type(dex.className)
            val signature = methodType(descriptor.substring(dex.signatureStart), owner)
            val parameters = signature.parameterArray()
            val candidates = processor.getDeclaredMethods(owner).filter {
                it.name == dex.name && it.returnType == signature.returnType() && it.parameterTypes.contentEquals(parameters)
            }
            unique(candidates, descriptor)?.accessible() ?: throw NoSuchMethodException(descriptor)
        }
    }

    fun describedField(descriptor: String, loader: ClassLoader?): Field = synchronized(lock) {
        val source = cache(loader)
        source.fields.getOrPut(descriptor) {
            val dex = HostMemberDescriptor(descriptor, ':')
            val owner = source.type(dex.className)
            val expected = cache(owner.classLoader).descriptor(descriptor.substring(dex.signatureStart + 1))
            val candidates = processor.getDeclaredFields(owner).filter { it.name == dex.name && it.type == expected }
            unique(candidates, descriptor)?.accessible() ?: throw NoSuchFieldException(descriptor)
        }
    }

    fun describedConstructor(descriptor: String, loader: ClassLoader?): Constructor<*> = synchronized(lock) {
        val source = cache(loader)
        source.constructors.getOrPut(descriptor) {
            val dex = HostMemberDescriptor(descriptor, '(')
            require(dex.name == "<init>") { "Expected constructor: $descriptor" }
            val owner = source.type(dex.className)
            val signature = methodType(descriptor.substring(dex.signatureStart), owner)
            require(signature.returnType() == Void.TYPE) { "Expected constructor: $descriptor" }
            constructor(owner, signature.parameterList())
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
            if (methods.size == 1) return methods.single()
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
            if (values.size <= 1) return values.singleOrNull()
            val candidates = values.distinct()
            require(candidates.size <= 1) {
                "Ambiguous host member $description: ${candidates.joinToString()}"
            }
            return candidates.singleOrNull()
        }

        private fun methodType(signature: String, owner: Class<*>): MethodType = try {
            MethodType.fromMethodDescriptorString(signature, owner.classLoader)
        } catch (error: TypeNotPresentException) {
            throw error.cause as? ClassNotFoundException ?: error
        }

        private fun primitive(name: String): Class<*>? = when (name) {
            "void" -> Void.TYPE
            "boolean" -> java.lang.Boolean.TYPE
            "byte" -> java.lang.Byte.TYPE
            "short" -> java.lang.Short.TYPE
            "char" -> java.lang.Character.TYPE
            "int" -> java.lang.Integer.TYPE
            "long" -> java.lang.Long.TYPE
            "float" -> java.lang.Float.TYPE
            "double" -> java.lang.Double.TYPE
            else -> null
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
        methods.getOrPut(declaringClass) { declaringClass.declaredMethods.asList() }

    override fun <T : Any> getDeclaredFields(declaringClass: Class<T>): List<Field> =
        fields.getOrPut(declaringClass) { declaringClass.declaredFields.asList() }

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> getDeclaredConstructors(declaringClass: Class<T>): List<Constructor<T>> =
        constructors.getOrPut(declaringClass) { declaringClass.declaredConstructors.asList() } as List<Constructor<T>>
}
