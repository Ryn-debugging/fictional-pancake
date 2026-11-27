package com.mangaflow.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.mangaflow.app.core.di.AppContainer
import com.mangaflow.app.core.di.DefaultAppContainer
import com.mangaflow.app.data.image.CbzPageFetcher
import com.mangaflow.app.data.image.CbzPageKeyer
import com.mangaflow.app.data.image.DirectPageUriMapper

/**
 * Application entrypoint holding the constructor-based [AppContainer] and configuring
 * a memory-bounded Coil [ImageLoader] capable of streaming individual `.cbz`/`.zip` archive pages.
 */
class MangaFlowApplication : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        internal set

    override fun onCreate() {
        super.onCreate()
        if (!::container.isInitialized) {
            container = DefaultAppContainer(this)
        }
        // Touching sourceEngine ensures the built-in LOCAL connector is registered at startup
        container.sourceEngine.getRegisteredConnectors()
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            add(DirectPageUriMapper())
            add(CbzPageKeyer())
            add(CbzPageFetcher.Factory(this@MangaFlowApplication))
        }
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.20)
                .build()
        }
        .crossfade(true)
        .build()
}
