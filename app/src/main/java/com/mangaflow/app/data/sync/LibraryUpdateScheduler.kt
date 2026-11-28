package com.mangaflow.app.data.sync

/**
 * Contract scheduling or canceling periodic background library + watched-folder update checks.
 */
interface LibraryUpdateScheduler {
    fun applySchedule(intervalHours: Int, wifiOnly: Boolean)
    fun triggerImmediateCheck(wifiOnly: Boolean = false)
    fun cancelPeriodic()
}

/**
 * No-op [LibraryUpdateScheduler] useful for JVM unit tests and Compose previews.
 */
class NoOpLibraryUpdateScheduler : LibraryUpdateScheduler {
    override fun applySchedule(intervalHours: Int, wifiOnly: Boolean) = Unit
    override fun triggerImmediateCheck(wifiOnly: Boolean) = Unit
    override fun cancelPeriodic() = Unit
}
