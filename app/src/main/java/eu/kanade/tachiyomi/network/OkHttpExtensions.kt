package eu.kanade.tachiyomi.network

import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.okio.decodeFromBufferedSource
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import rx.Observable
import rx.Producer
import rx.Subscription
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class HttpException(val code: Int) : IllegalStateException("HTTP error $code")

fun Call.asObservable(): Observable<Response> {
    return Observable.unsafeCreate { subscriber ->
        val call = clone()
        val requestArbiter = object : Producer, Subscription {
            @Volatile
            private var requested = false

            override fun request(n: Long) {
                if (n <= 0L || requested) return
                requested = true
                try {
                    val response = call.execute()
                    if (!subscriber.isUnsubscribed) {
                        subscriber.onNext(response)
                        subscriber.onCompleted()
                    } else {
                        response.close()
                    }
                } catch (e: Exception) {
                    if (!subscriber.isUnsubscribed) {
                        subscriber.onError(e)
                    }
                }
            }

            override fun unsubscribe() {
                call.cancel()
            }

            override fun isUnsubscribed(): Boolean = call.isCanceled()
        }

        subscriber.add(requestArbiter)
        subscriber.setProducer(requestArbiter)
    }
}

fun Call.asObservableSuccess(): Observable<Response> {
    return asObservable().doOnNext { response ->
        if (!response.isSuccessful) {
            response.close()
            throw HttpException(response.code)
        }
    }
}

fun Call.asObservableNoBackpressure(): Observable<Response> {
    return Observable.unsafeCreate { subscriber ->
        val call = clone()
        subscriber.add(
            object : Subscription {
                override fun unsubscribe() {
                    call.cancel()
                }

                override fun isUnsubscribed(): Boolean = call.isCanceled()
            }
        )
        try {
            val response = call.execute()
            if (!subscriber.isUnsubscribed) {
                subscriber.onNext(response)
                subscriber.onCompleted()
            } else {
                response.close()
            }
        } catch (e: Exception) {
            if (!subscriber.isUnsubscribed) {
                subscriber.onError(e)
            }
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private suspend fun Call.await(callStack: Array<StackTraceElement>): Response {
    return suspendCancellableCoroutine { continuation ->
        val callback = object : Callback {
            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response) { _, value, _ ->
                    value.close()
                }
            }

            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isCancelled) return
                val exception = IOException(e.message, e).apply {
                    stackTrace = callStack
                }
                continuation.resumeWithException(exception)
            }
        }

        enqueue(callback)

        continuation.invokeOnCancellation {
            runCatching { cancel() }
        }
    }
}

suspend fun Call.await(): Response {
    val callStack = Exception().stackTrace.run { copyOfRange(1, size) }
    return await(callStack)
}

suspend fun Call.awaitSuccess(): Response {
    val callStack = Exception().stackTrace.run { copyOfRange(1, size) }
    val response = await(callStack)
    if (!response.isSuccessful) {
        response.close()
        throw HttpException(response.code).apply { stackTrace = callStack }
    }
    return response
}

/**
 * Suspends until the RxJava 1 [Observable] emits its single item, propagating errors and
 * cancelling the underlying subscription on coroutine cancellation.
 */
suspend fun <T> Observable<T>.awaitSingle(): T {
    return suspendCancellableCoroutine { continuation ->
        val subscription = single().subscribe(
            { value ->
                if (continuation.isActive) {
                    continuation.resume(value)
                }
            },
            { error ->
                if (continuation.isActive) {
                    continuation.resumeWithException(error)
                }
            }
        )
        continuation.invokeOnCancellation {
            subscription.unsubscribe()
        }
    }
}

@OptIn(ExperimentalSerializationApi::class)
inline fun <reified T> Response.parseAs(json: Json = Injekt.get()): T {
    return use { response ->
        val body = requireNotNull(response.body) { "Response body is null" }
        json.decodeFromBufferedSource(body.source())
    }
}

inline fun <reified T> String.parseAs(json: Json = Injekt.get()): T {
    return json.decodeFromString(this)
}
