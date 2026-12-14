package eu.kanade.tachiyomi.source

import android.app.Application
import android.content.SharedPreferences
import androidx.preference.PreferenceScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Interface for extensions exposing user-configurable preferences via AndroidX [PreferenceScreen].
 */
interface ConfigurableSource : Source {
    fun setupPreferenceScreen(screen: PreferenceScreen)
}

fun ConfigurableSource.getPreferenceKey(): String = "source_$id"

fun ConfigurableSource.sourcePreferences(): SharedPreferences =
    Injekt.get<Application>().getSharedPreferences(getPreferenceKey(), 0)
