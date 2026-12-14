package com.mangaflow.app.data.extension

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.ClassTypeReference

/**
 * Registers the core host dependencies required by Mihon/Tachiyomi-compatible extensions
 * into the global [Injekt] container ([Application], [Context], [NetworkHelper], and [Json]).
 *
 * Uses [ClassTypeReference] directly so startup registration is 100% immune to R8 Full Mode
 * generic-signature stripping.
 */
object ExtensionHostInjektBootstrap {

    @Volatile
    private var registeredApplication: Application? = null

    private val appTypeRef = ClassTypeReference<Application>(Application::class.java)
    private val contextTypeRef = ClassTypeReference<Context>(Context::class.java)
    private val networkHelperTypeRef = ClassTypeReference<NetworkHelper>(NetworkHelper::class.java)
    private val jsonTypeRef = ClassTypeReference<Json>(Json::class.java)

    @OptIn(ExperimentalSerializationApi::class)
    fun register(application: Application) {
        synchronized(this) {
            val appChanged = registeredApplication !== application
            if (appChanged || !Injekt.hasFactory(appTypeRef)) {
                Injekt.addSingleton(appTypeRef, application)
                Injekt.addSingleton(contextTypeRef, application)
                Injekt.addSingletonFactory(networkHelperTypeRef) { NetworkHelper(application) }
                registeredApplication = application
            }
            if (!Injekt.hasFactory(jsonTypeRef)) {
                Injekt.addSingleton(
                    jsonTypeRef,
                    Json {
                        ignoreUnknownKeys = true
                        explicitNulls = false
                    }
                )
            }
        }
    }
}
