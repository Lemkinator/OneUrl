/*
 * Copyright 2023-2026 Leonard Lemke
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package de.lemke.oneurl.data

import com.android.volley.DefaultRetryPolicy
import com.android.volley.Request
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.KeyedProvider
import de.lemke.oneurl.domain.model.OpenProvider
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.URL
import java.util.concurrent.ConcurrentLinkedQueue
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

interface ShortURLClient {
    /** Asks [provider] to shorten [longURL], under [alias] unless it is blank. */
    suspend fun create(
        provider: ShorteningProvider,
        longURL: TargetURL,
        alias: String,
    ): GenerateURLResult

    /** Asks the provider of [url] how often its short URL was visited, or null when the provider cannot tell. */
    suspend fun visitCount(url: URL): Int?
}

class DefaultShortURLClient @Inject constructor(
    private val queue: VolleyQueue,
    private val apiKeys: ApiKeyStore,
) : ShortURLClient {
    override suspend fun create(
        provider: ShorteningProvider,
        longURL: TargetURL,
        alias: String,
    ): GenerateURLResult =
        when (provider) {
            is OpenProvider -> send { requests, onSuccess, onError -> provider.getCreateRequest(requests, longURL, alias, onSuccess, onError) }
            is KeyedProvider -> createWithKey(provider, longURL, alias)
        }

    override suspend fun visitCount(url: URL): Int? =
        suspendCancellableCoroutine { continuation ->
            val requests = CancelableQueue(queue)
            continuation.invokeOnCancellation { requests.cancelAll() }
            url.shortURLProvider.getURLClickCount(requests, url) { count ->
                if (continuation.isActive) continuation.resume(count)
            }
        }

    private suspend fun createWithKey(
        provider: KeyedProvider,
        longURL: TargetURL,
        alias: String,
    ): GenerateURLResult =
        when (val stored = apiKeys.get(provider.keyService)) {
            is StoredKey.Key -> {
                send { _, onSuccess, onError -> provider.getCreateRequest(stored.apiKey, longURL, alias, onSuccess, onError) }
            }

            StoredKey.None -> {
                GenerateURLResult.Failure(GenerateURLError.KeyMissing(provider.keyService))
            }

            StoredKey.Unavailable -> {
                GenerateURLResult.Failure(GenerateURLError.KeyRejected(provider.keyService))
            }
        }

    private suspend fun send(
        createRequest: (requests: VolleyQueue, onSuccess: (String) -> Unit, onError: (GenerateURLError) -> Unit) -> Request<*>,
    ): GenerateURLResult =
        suspendCancellableCoroutine { continuation ->
            val requests = CancelableQueue(SingleAttemptQueue(queue))
            continuation.invokeOnCancellation { requests.cancelAll() }
            requests.add(
                createRequest(
                    requests,
                    { shortURL -> if (continuation.isActive) continuation.resume(GenerateURLResult.Success(shortURL)) },
                    { error -> if (continuation.isActive) continuation.resume(GenerateURLResult.Failure(error)) },
                ),
            )
        }
}

/**
 * Forwards to [delegate] and sends each request once: Volley repeats a request after a timeout, a 401 and a 403 by default, and a
 * repeated create request can make a second link.
 */
private class SingleAttemptQueue(
    private val delegate: VolleyQueue,
) : VolleyQueue {
    override fun add(request: Request<*>) {
        request.retryPolicy = DefaultRetryPolicy(TIMEOUT_MILLIS, 0, DefaultRetryPolicy.DEFAULT_BACKOFF_MULT)
        delegate.add(request)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000
    }
}

/** Forwards to [delegate] and remembers the requests, because a provider hands back no handle to the requests it queues itself. */
private class CancelableQueue(
    private val delegate: VolleyQueue,
) : VolleyQueue by delegate {
    private val requests = ConcurrentLinkedQueue<Request<*>>()

    @Volatile
    private var canceled = false

    override fun add(request: Request<*>) {
        requests += request
        if (canceled) request.cancel()
        delegate.add(request)
    }

    fun cancelAll() {
        canceled = true
        requests.forEach { it.cancel() }
    }
}
