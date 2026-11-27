package com.mangaflow.app

import android.app.Application
import com.mangaflow.app.core.di.AppContainer
import com.mangaflow.app.core.di.DefaultAppContainer

/**
 * Application entrypoint holding the constructor-based [AppContainer].
 */
class MangaFlowApplication : Application() {

    lateinit var container: AppContainer
        internal set

    override fun onCreate() {
        super.onCreate()
        if (!::container.isInitialized) {
            container = DefaultAppContainer(this)
        }
    }
}
