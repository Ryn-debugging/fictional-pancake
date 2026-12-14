package uy.kohesive.injekt.api

import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type

/**
 * Type token interface compatible with Kohesive Injekt 1.16.x.
 */
interface TypeReference<T> {
    val type: Type
}

/**
 * Captures a full generic [Type] at runtime via anonymous subclassing.
 *
 * Extensions compiled against `injekt-core` inline `fullType<T>()` into anonymous
 * subclasses of this class and pass [type] into [InjektFactory.getInstance].
 */
abstract class FullTypeReference<T> protected constructor() : TypeReference<T> {
    override val type: Type = javaClass.genericSuperclass.let { superClass ->
        if (superClass is ParameterizedType) {
            superClass.actualTypeArguments[0]
        } else {
            throw IllegalArgumentException(
                "TypeReference must be instantiated with an actual type parameter"
            )
        }
    }
}

/**
 * R8-safe [TypeReference] backed directly by a concrete [Type] (such as `T::class.java`)
 * without relying on anonymous subclass generic `Signature` metadata.
 */
class ClassTypeReference<T>(override val type: Type) : TypeReference<T>

inline fun <reified T : Any> fullType(): FullTypeReference<T> = object : FullTypeReference<T>() {}

inline fun <reified T : Any> typeRef(): FullTypeReference<T> = fullType()
