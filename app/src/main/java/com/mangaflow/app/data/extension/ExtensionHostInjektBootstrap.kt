package com.mangaflow.app.data.extension

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import uy.kohesive.injekt.api.fullType

/**
 * Registers the core host dependencies required by Mihon/Tachiyomi-compatible extensions
 * into the global [Injekt] container ([Application], [Context], [NetworkHelper], and [Json]).
 */
object ExtensionHostInjektBootstrap {

    @Volatile
    private var registeredApplication: Application? = null

    @OptIn(ExperimentalSerializationApi::class)
    fun register(application: Application) {
        synchronized(this) {
            val appChanged = registeredApplication !== application
            if (appChanged || !Injekt.hasFactory(fullType<Application>())) {
                Injekt.addSingleton<Application>(application)
                Injekt.addSingleton<Context>(application)
                Injekt.addSingletonFactory { NetworkHelper(application) }
                registeredApplication = application
            }
            if (!Injekt.hasFactory(fullType<Json>())) {
                Injekt.addSingleton(
                    Json {
                        ignoreUnknownKeys = true
                        explicitNulls = false
                    }
                )
            }
        }
    }
}
