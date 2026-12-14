package uy.kohesive.injekt.api

import java.lang.reflect.Type
import java.util.concurrent.ConcurrentHashMap
import uy.kohesive.injekt.Injekt

class InjektionException(msg: String) : RuntimeException(msg)

/**
 * Dependency lookup interface binary-compatible with Kohesive Injekt 1.16.x.
 */
interface InjektFactory {
    fun <R : Any> getInstance(forType: Type): R
    fun <R : Any> getInstanceOrElse(forType: Type, default: R): R
    fun <R : Any> getInstanceOrElse(forType: Type, default: () -> R): R
    fun <R : Any> getInstanceOrNull(forType: Type): R?

    fun <R : Any, K : Any> getKeyedInstance(forType: Type, key: K): R
    fun <R : Any, K : Any> getKeyedInstanceOrElse(forType: Type, key: K, default: R): R
    fun <R : Any, K : Any> getKeyedInstanceOrElse(forType: Type, key: K, default: () -> R): R
    fun <R : Any, K : Any> getKeyedInstanceOrNull(forType: Type, key: K): R?

    fun <R : Any> getLogger(expectedLoggerType: Type, byName: String): R
    fun <R : Any> getLogger(expectedLoggerType: Type, forClass: Class<Any>): R
}

/**
 * Dependency registration interface binary-compatible with Kohesive Injekt 1.16.x.
 */
interface InjektRegistrar : InjektFactory {
    fun <T : Any> addSingleton(forType: TypeReference<T>, singleInstance: T)
    fun <R : Any> addSingletonFactory(forType: TypeReference<R>, factoryCalledOnce: () -> R)
    fun <R : Any> addFactory(forType: TypeReference<R>, factoryCalledEveryTime: () -> R)
    fun <R : Any> addPerThreadFactory(forType: TypeReference<R>, factoryCalledOncePerThread: () -> R)
    fun <R : Any, K : Any> addPerKeyFactory(forType: TypeReference<R>, factoryCalledPerKey: (K) -> R)
    fun <R : Any, K : Any> addPerThreadPerKeyFactory(
        forType: TypeReference<R>,
        factoryCalledPerKeyPerThread: (K) -> R
    )
    fun <O : Any, T : O> addAlias(existingRegisteredType: TypeReference<T>, otherAncestorOrInterface: TypeReference<O>)
    fun <T : Any> hasFactory(forType: TypeReference<T>): Boolean
    fun importModule(module: InjektModule) {
        with(module) {
            registerInjectables()
        }
    }
}

interface InjektModule {
    fun InjektRegistrar.registerInjectables()
}

open class InjektScope(val registrar: InjektRegistrar) : InjektRegistrar by registrar

/**
 * Thread-safe default [InjektRegistrar] implementation for the MangaFlow extension host.
 */
class DefaultRegistrar : InjektRegistrar {

    private val factories = ConcurrentHashMap<Type, () -> Any>()
    private val keyedFactories = ConcurrentHashMap<Type, (Any) -> Any>()
    private val aliases = ConcurrentHashMap<Type, Type>()

    @Suppress("UNCHECKED_CAST")
    private fun resolveFactory(forType: Type): (() -> Any)? {
        val direct = factories[forType]
        if (direct != null) return direct
        val target = aliases[forType] ?: return null
        return factories[target]
    }

    @Suppress("UNCHECKED_CAST")
    override fun <R : Any> getInstance(forType: Type): R {
        val factory = resolveFactory(forType)
            ?: throw InjektionException("No registered instance or factory for type $forType")
        return factory.invoke() as R
    }

    override fun <R : Any> getInstanceOrElse(forType: Type, default: R): R =
        getInstanceOrNull(forType) ?: default

    override fun <R : Any> getInstanceOrElse(forType: Type, default: () -> R): R =
        getInstanceOrNull(forType) ?: default()

    @Suppress("UNCHECKED_CAST")
    override fun <R : Any> getInstanceOrNull(forType: Type): R? {
        return resolveFactory(forType)?.invoke() as? R
    }

    @Suppress("UNCHECKED_CAST")
    override fun <R : Any, K : Any> getKeyedInstance(forType: Type, key: K): R {
        val factory = keyedFactories[forType]
            ?: aliases[forType]?.let { keyedFactories[it] }
            ?: throw InjektionException("No registered keyed factory for type $forType")
        return factory.invoke(key) as R
    }

    override fun <R : Any, K : Any> getKeyedInstanceOrElse(forType: Type, key: K, default: R): R =
        getKeyedInstanceOrNull(forType, key) ?: default

    override fun <R : Any, K : Any> getKeyedInstanceOrElse(
        forType: Type,
        key: K,
        default: () -> R
    ): R = getKeyedInstanceOrNull(forType, key) ?: default()

    @Suppress("UNCHECKED_CAST")
    override fun <R : Any, K : Any> getKeyedInstanceOrNull(forType: Type, key: K): R? {
        val factory = keyedFactories[forType]
            ?: aliases[forType]?.let { keyedFactories[it] }
            ?: return null
        return factory.invoke(key) as? R
    }

    override fun <R : Any> getLogger(expectedLoggerType: Type, byName: String): R {
        throw InjektionException("No logger factory registered for $expectedLoggerType ($byName)")
    }

    override fun <R : Any> getLogger(expectedLoggerType: Type, forClass: Class<Any>): R {
        throw InjektionException("No logger factory registered for $expectedLoggerType (${forClass.name})")
    }

    override fun <T : Any> addSingleton(forType: TypeReference<T>, singleInstance: T) {
        factories[forType.type] = { singleInstance }
    }

    override fun <R : Any> addSingletonFactory(forType: TypeReference<R>, factoryCalledOnce: () -> R) {
        val lazyValue = lazy(LazyThreadSafetyMode.SYNCHRONIZED) { factoryCalledOnce() }
        factories[forType.type] = { lazyValue.value }
    }

    override fun <R : Any> addFactory(forType: TypeReference<R>, factoryCalledEveryTime: () -> R) {
        factories[forType.type] = factoryCalledEveryTime
    }

    override fun <R : Any> addPerThreadFactory(
        forType: TypeReference<R>,
        factoryCalledOncePerThread: () -> R
    ) {
        val threadLocal = object : ThreadLocal<R>() {
            override fun initialValue(): R = factoryCalledOncePerThread()
        }
        factories[forType.type] = { threadLocal.get()!! }
    }

    @Suppress("UNCHECKED_CAST")
    override fun <R : Any, K : Any> addPerKeyFactory(
        forType: TypeReference<R>,
        factoryCalledPerKey: (K) -> R
    ) {
        val cache = ConcurrentHashMap<Any, Any>()
        keyedFactories[forType.type] = { key ->
            cache.computeIfAbsent(key) { factoryCalledPerKey(it as K) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    override fun <R : Any, K : Any> addPerThreadPerKeyFactory(
        forType: TypeReference<R>,
        factoryCalledPerKeyPerThread: (K) -> R
    ) {
        val threadLocal = object : ThreadLocal<MutableMap<Any, Any>>() {
            override fun initialValue(): MutableMap<Any, Any> = HashMap()
        }
        keyedFactories[forType.type] = { key ->
            val map = threadLocal.get()!!
            map.getOrPut(key) { factoryCalledPerKeyPerThread(key as K) }
        }
    }

    override fun <O : Any, T : O> addAlias(
        existingRegisteredType: TypeReference<T>,
        otherAncestorOrInterface: TypeReference<O>
    ) {
        aliases[otherAncestorOrInterface.type] = existingRegisteredType.type
    }

    override fun <T : Any> hasFactory(forType: TypeReference<T>): Boolean {
        return factories.containsKey(forType.type) ||
            keyedFactories.containsKey(forType.type) ||
            aliases.containsKey(forType.type)
    }
}

inline fun <reified T : Any> InjektFactory.get(): T = getInstance(fullType<T>().type)

inline fun <reified T : Any, K : Any> InjektFactory.get(key: K): T =
    getKeyedInstance(fullType<T>().type, key)

inline fun <reified T : Any> injectLazy(): Lazy<T> = lazy { Injekt.getInstance(fullType<T>().type) }

inline fun <reified T : Any, K : Any> injectLazy(key: K): Lazy<T> =
    lazy { Injekt.getKeyedInstance(fullType<T>().type, key) }

inline fun <reified T : Any> injectValue(): Lazy<T> =
    lazy(LazyThreadSafetyMode.NONE) { Injekt.getInstance(fullType<T>().type) }

inline fun <reified T : Any> InjektRegistrar.addSingleton(singleInstance: T) {
    addSingleton(fullType<T>(), singleInstance)
}

inline fun <reified T : Any> InjektRegistrar.addSingletonFactory(noinline factoryCalledOnce: () -> T) {
    addSingletonFactory(fullType<T>(), factoryCalledOnce)
}

inline fun <reified T : Any> InjektRegistrar.addFactory(noinline factoryCalledEveryTime: () -> T) {
    addFactory(fullType<T>(), factoryCalledEveryTime)
}
