package uy.kohesive.injekt

import uy.kohesive.injekt.api.DefaultRegistrar
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.InjektScope
import uy.kohesive.injekt.api.fullType

/**
 * Global Kohesive Injekt service locator instance.
 *
 * Extensions compiled against `injekt-core` call `uy.kohesive.injekt.InjektKt.getInjekt()`.
 */
var Injekt: InjektScope = InjektScope(DefaultRegistrar())

abstract class InjektMain {
    init {
        Injekt.registerInjectables()
    }

    abstract fun InjektRegistrar.registerInjectables()
}

inline fun <reified T : Any> injectLazy(): Lazy<T> =
    lazy { Injekt.getInstance(fullType<T>().type) }

inline fun <reified T : Any> injectValue(): Lazy<T> =
    lazy(LazyThreadSafetyMode.NONE) { Injekt.getInstance(fullType<T>().type) }
