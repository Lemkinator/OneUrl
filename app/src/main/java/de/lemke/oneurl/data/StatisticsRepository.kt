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

import de.lemke.commonutils.di.ApplicationScope
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.StatisticsError
import de.lemke.oneurl.domain.model.StatisticsProvider
import de.lemke.oneurl.domain.model.StatisticsResult
import de.lemke.oneurl.domain.model.URL
import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val MAX_AGE_MINUTES = 15L
private val MAX_AGE: Duration = Duration.ofMinutes(MAX_AGE_MINUTES)
private val RETRY_PAUSE: Duration = Duration.ofMinutes(1)
private val MAX_RETRY_PAUSE: Duration = Duration.ofDays(1)

/** The last [statistics] of a link, and the [error] of the newest attempt to replace them if it failed. */
data class StatisticsState(
    val statistics: LinkStatistics? = null,
    val error: StatisticsError? = null,
    val isLoading: Boolean = false,
)

/**
 * The statistics of each link for every screen that shows them. Stored numbers show at once, and a request goes out only if they are old or
 * the user asks for it. Two screens that ask at the same time share one request.
 */
@Singleton
class StatisticsRepository @Inject constructor(
    private val store: StatisticsStore,
    private val client: ShortURLClient,
    private val networkMonitor: NetworkMonitor,
    private val clock: Clock,
    @param:ApplicationScope private val scope: CoroutineScope,
) {
    private class Link(
        val state: MutableStateFlow<StatisticsState>,
    ) {
        var request: Job? = null
        var failedAt: Instant? = null
    }

    /** Guards [links], the fields of each [Link] and [pausedUntil]. */
    private val mutex = Mutex()
    private val links = mutableMapOf<String, Link>()

    /** When a service that had too many requests takes the next one, by its address. In memory only. */
    private val pausedUntil = mutableMapOf<String, Instant>()

    fun observe(url: URL): Flow<StatisticsState> = flow { emitAll(mutex.withLock { linkOf(url) }.state) }

    /** Starts a request for new numbers, which outlives the caller. Without [force] it only does so if the stored ones are old. */
    suspend fun refresh(
        url: URL,
        force: Boolean,
    ) {
        val provider = url.shortURLProvider as? StatisticsProvider ?: return
        mutex.withLock {
            val link = linkOf(url)
            when {
                link.state.value.isLoading -> {
                    Unit
                }

                force || link.isDue() -> {
                    request(link, url, provider)
                }

                link.state.value.error == StatisticsError.TooManyRequests && !provider.isPaused() -> {
                    link.state.update { it.copy(error = null) }
                }
            }
        }
    }

    suspend fun remove(urls: List<URL>) =
        mutex.withLock {
            urls.forEach { url ->
                links.remove(url.shortURL)?.request?.cancel()
                store.delete(url.shortURL)
            }
        }

    private suspend fun linkOf(url: URL): Link =
        links.getOrPut(url.shortURL) { Link(MutableStateFlow(StatisticsState(store.read(url.shortURL)))) }

    private fun request(
        link: Link,
        url: URL,
        provider: StatisticsProvider,
    ) {
        val error =
            when {
                provider.isPaused() -> StatisticsError.TooManyRequests
                !networkMonitor.hasValidatedInternet() -> StatisticsError.Offline
                else -> null
            }
        if (error == null) {
            link.state.update { it.copy(isLoading = true) }
            link.request = scope.launch { load(link, url, provider) }
        } else {
            link.state.update { it.copy(error = error) }
        }
    }

    private fun StatisticsProvider.isPaused(): Boolean = pausedUntil[baseURL]?.isAfter(clock.instant()) == true

    private fun Link.isDue(): Boolean {
        if (state.value.error == StatisticsError.Offline) return true
        val now = clock.instant()
        return !now.isWithin(MAX_AGE, state.value.statistics?.fetchedAt) && !now.isWithin(RETRY_PAUSE, failedAt)
    }

    private suspend fun load(
        link: Link,
        url: URL,
        provider: StatisticsProvider,
    ) {
        val result = client.statistics(provider, url)
        mutex.withLock {
            when (result) {
                is StatisticsResult.Success -> {
                    link.failedAt = null
                    link.state.value = StatisticsState(result.statistics)
                    store.write(url.shortURL, result.statistics)
                }

                is StatisticsResult.Failure -> {
                    val now = clock.instant()
                    link.failedAt = now
                    link.state.update { it.copy(error = result.error, isLoading = false) }
                    if (result.error == StatisticsError.TooManyRequests) {
                        pausedUntil[provider.baseURL] = now + (result.retryAfter ?: RETRY_PAUSE).coerceIn(RETRY_PAUSE, MAX_RETRY_PAUSE)
                    }
                }
            }
        }
    }

    /** False for a future [start] too: the clock of the device went back, so the age is unknown. */
    private fun Instant.isWithin(
        span: Duration,
        start: Instant?,
    ): Boolean = start != null && !isBefore(start) && isBefore(start + span)
}
