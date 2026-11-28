package com.mangaflow.app.data.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Result of running one background execution attempt for a queued chapter download.
 */
enum class DownloadRunOutcome {
    /** Work is finished (completed, failed permanently, paused, canceled, or nothing left to do). */
    DONE,

    /** A transient failure occurred; the scheduler should retry with exponential backoff. */
    RETRY
}

/**
 * Persisted queue preferences controlling parallelism and the optional Wi-Fi-only constraint.
 */
data class DownloadQueueSettings(
    val maxConcurrent: Int = DEFAULT_MAX_CONCURRENT,
    val wifiOnly: Boolean = false
) {
    companion object {
        const val MIN_CONCURRENT: Int = 1
        const val MAX_CONCURRENT: Int = 3
        const val DEFAULT_MAX_CONCURRENT: Int = 2
    }
}

/**
 * Strategy that decides *where* a queued chapter download actually runs.
 * Production uses WorkManager + a `dataSync` foreground service; unit tests use an in-process scope.
 */
interface DownloadScheduler {
    fun schedule(mangaId: Long, chapterId: Long, wifiOnly: Boolean, replaceExisting: Boolean = false)
    fun cancel(chapterId: Long)
    fun cancelAll()
}

/**
 * Coroutine-based scheduler running downloads inside the current process. Retries transient
 * failures after [retryDelayMillis] up to the attempt budget enforced by the download manager.
 */
class InProcessDownloadScheduler(
    private val scope: CoroutineScope,
    private val retryDelayMillis: Long = 0L,
    private val runner: suspend (mangaId: Long, chapterId: Long) -> DownloadRunOutcome
) : DownloadScheduler {

    private val jobs = ConcurrentHashMap<Long, Job>()

    override fun schedule(mangaId: Long, chapterId: Long, wifiOnly: Boolean, replaceExisting: Boolean) {
        if (!replaceExisting && jobs[chapterId]?.isActive == true) return
        jobs.remove(chapterId)?.cancel()
        val job = scope.launch {
            var outcome = runner(mangaId, chapterId)
            while (outcome == DownloadRunOutcome.RETRY) {
                delay(retryDelayMillis)
                outcome = runner(mangaId, chapterId)
            }
        }
        jobs[chapterId] = job
        job.invokeOnCompletion { jobs.remove(chapterId, job) }
    }

    override fun cancel(chapterId: Long) {
        jobs.remove(chapterId)?.cancel()
    }

    override fun cancelAll() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }
}

/**
 * FIFO concurrency gate bounding how many chapter downloads transfer data in parallel.
 * The limit is re-read on every grant so Settings changes take effect without restarting work.
 */
internal class ConcurrencyGate(private val limitProvider: () -> Int) {
    private val lock = Mutex()
    private var running = 0
    private val waiters = ArrayDeque<CompletableDeferred<Unit>>()

    suspend fun acquire() {
        val waiter = lock.withLock {
            if (running < limitProvider() && waiters.isEmpty()) {
                running++
                null
            } else {
                CompletableDeferred<Unit>().also { waiters.addLast(it) }
            }
        } ?: return
        try {
            waiter.await()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                lock.withLock {
                    if (!waiters.remove(waiter)) {
                        // Slot was already granted to this waiter; hand it back.
                        running--
                        grantLocked()
                    }
                }
            }
            throw cancelled
        }
    }

    suspend fun release() {
        lock.withLock {
            running--
            grantLocked()
        }
    }

    /** Re-evaluates waiters after the configured limit changed. */
    suspend fun refresh() {
        lock.withLock { grantLocked() }
    }

    private fun grantLocked() {
        while (running < limitProvider() && waiters.isNotEmpty()) {
            running++
            waiters.removeFirst().complete(Unit)
        }
    }
}

/**
 * Storage for [DownloadQueueSettings].
 */
interface DownloadSettingsStore {
    fun load(): DownloadQueueSettings
    fun save(settings: DownloadQueueSettings)
}

class InMemoryDownloadSettingsStore(
    initial: DownloadQueueSettings = DownloadQueueSettings()
) : DownloadSettingsStore {
    @Volatile
    private var current = initial
    override fun load(): DownloadQueueSettings = current
    override fun save(settings: DownloadQueueSettings) {
        current = settings
    }
}

class SharedPreferencesDownloadSettingsStore(
    context: android.content.Context
) : DownloadSettingsStore {
    private val prefs = context.applicationContext
        .getSharedPreferences("download_queue_settings", android.content.Context.MODE_PRIVATE)

    override fun load(): DownloadQueueSettings = DownloadQueueSettings(
        maxConcurrent = prefs.getInt("max_concurrent", DownloadQueueSettings.DEFAULT_MAX_CONCURRENT)
            .coerceIn(DownloadQueueSettings.MIN_CONCURRENT, DownloadQueueSettings.MAX_CONCURRENT),
        wifiOnly = prefs.getBoolean("wifi_only", false)
    )

    override fun save(settings: DownloadQueueSettings) {
        prefs.edit()
            .putInt("max_concurrent", settings.maxConcurrent)
            .putBoolean("wifi_only", settings.wifiOnly)
            .apply()
    }
}
