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

import de.lemke.oneurl.domain.MovableClock
import de.lemke.oneurl.domain.TEST_NOW
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.StatisticsError
import de.lemke.oneurl.domain.model.StatisticsResult
import de.lemke.oneurl.domain.model.Zwsim
import de.lemke.oneurl.domain.statisticsRepository
import de.lemke.oneurl.domain.testUrl
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first

class StatisticsRepositoryTest : ShouldSpec(
    {
        val url = testUrl(shortURL = "https://spoo.me/a", provider = Spoome.Default)
        val other = testUrl(shortURL = "https://spoo.me/b", provider = Spoome.Emoji)
        val old = LinkStatistics(fetchedAt = TEST_NOW - Duration.ofDays(2), total = 1)
        val new = LinkStatistics(fetchedAt = TEST_NOW, total = 5)
        lateinit var client: FakeShortURLClient
        lateinit var store: FakeStatisticsStore
        lateinit var networkMonitor: FakeNetworkMonitor
        lateinit var clock: MovableClock
        lateinit var repository: StatisticsRepository

        suspend fun state() = repository.observe(url).first()

        fun fail(
            error: StatisticsError,
            retryAfter: Duration? = null,
        ) {
            client.statisticsResults[url.shortURL] = StatisticsResult.Failure(error, retryAfter)
        }

        beforeEach {
            client = FakeShortURLClient().apply { statisticsResults[url.shortURL] = StatisticsResult.Success(new) }
            store = FakeStatisticsStore()
            networkMonitor = FakeNetworkMonitor()
            clock = MovableClock()
            repository = statisticsRepository(client, store, networkMonitor, clock)
        }

        should("show the stored numbers without a request") {
            store.statistics[url.shortURL] = old

            state() shouldBe StatisticsState(old)
            client.statisticsRequests shouldBe emptyList()
        }

        should("replace old numbers and store the new ones") {
            store.statistics[url.shortURL] = old

            repository.refresh(url, force = false)

            state() shouldBe StatisticsState(new)
            store.statistics shouldBe mapOf(url.shortURL to new)
        }

        should("send no request by itself while the numbers are younger than 15 minutes") {
            repository.refresh(url, force = false)
            clock.advance(Duration.ofMinutes(15).minusMillis(1))

            repository.refresh(url, force = false)
            client.statisticsRequests shouldBe listOf(url)

            clock.advance(Duration.ofMillis(1))
            repository.refresh(url, force = false)
            client.statisticsRequests shouldBe listOf(url, url)
        }

        should("ask at once when forced") {
            repository.refresh(url, force = false)

            repository.refresh(url, force = true)

            client.statisticsRequests shouldBe listOf(url, url)
        }

        should("ask again for numbers from the future after the clock went back") {
            store.statistics[url.shortURL] = old.copy(fetchedAt = TEST_NOW + Duration.ofDays(1))

            repository.refresh(url, force = false)

            client.statisticsRequests shouldBe listOf(url)
        }

        should("share the running request") {
            val gate = CompletableDeferred<Unit>()
            client.gate = gate
            repository.refresh(url, force = false)
            state() shouldBe StatisticsState(isLoading = true)

            repository.refresh(url, force = true)
            gate.complete(Unit)

            client.statisticsRequests shouldBe listOf(url)
            state() shouldBe StatisticsState(new)
        }

        should("ask nothing for a provider without statistics") {
            val dagd = testUrl(shortURL = "https://da.gd/a", provider = Dagd)

            repository.refresh(dagd, force = true)

            client.statisticsRequests shouldBe emptyList()
            repository.observe(dagd).first() shouldBe StatisticsState()
        }

        should("keep the numbers and send no request without internet") {
            store.statistics[url.shortURL] = old
            networkMonitor.online = false

            repository.refresh(url, force = true)

            state() shouldBe StatisticsState(old, StatisticsError.Offline)
            client.statisticsRequests shouldBe emptyList()

            networkMonitor.online = true
            repository.refresh(url, force = false)
            state() shouldBe StatisticsState(new)
        }

        should("keep the numbers after an error and wait a minute before the next automatic request") {
            store.statistics[url.shortURL] = old
            fail(StatisticsError.NoAnswer)

            repository.refresh(url, force = false)
            state() shouldBe StatisticsState(old, StatisticsError.NoAnswer)
            store.statistics[url.shortURL] shouldBe old

            repository.refresh(url, force = false)
            client.statisticsRequests.size shouldBe 1

            clock.advance(Duration.ofMinutes(1))
            repository.refresh(url, force = false)
            client.statisticsRequests.size shouldBe 2
        }

        should("ask at once after an error when forced") {
            fail(StatisticsError.NoAnswer)
            repository.refresh(url, force = false)
            client.statisticsResults[url.shortURL] = StatisticsResult.Success(new)

            repository.refresh(url, force = true)

            state() shouldBe StatisticsState(new)
        }

        should("pause every link of a service with too many requests as long as it asks for") {
            fail(StatisticsError.TooManyRequests, Duration.ofMinutes(5))
            repository.refresh(url, force = false)

            clock.advance(Duration.ofMinutes(5).minusMillis(1))
            repository.refresh(url, force = true)
            repository.refresh(other, force = true)
            client.statisticsRequests shouldBe listOf(url)
            repository.observe(other).first() shouldBe StatisticsState(error = StatisticsError.TooManyRequests)

            clock.advance(Duration.ofMillis(1))
            repository.refresh(other, force = true)
            client.statisticsRequests shouldBe listOf(url, other)
        }

        should("pause a service for a minute if it names no time, and no other service") {
            val zwsim = testUrl(shortURL = "https://zws.im/a", provider = Zwsim)
            fail(StatisticsError.TooManyRequests)
            repository.refresh(url, force = false)

            repository.refresh(zwsim, force = false)
            client.statisticsRequests shouldBe listOf(url, zwsim)

            clock.advance(Duration.ofMinutes(1))
            repository.refresh(url, force = true)
            client.statisticsRequests shouldBe listOf(url, zwsim, url)
        }

        should("pause a service for at least a minute and at most a day, whatever time it names") {
            listOf(
                Duration.ZERO to Duration.ofMinutes(1),
                Duration.ofSeconds(-5) to Duration.ofMinutes(1),
                Duration.ofSeconds(Long.MAX_VALUE) to Duration.ofDays(1),
            ).forEach { (named, kept) ->
                client.statisticsRequests.clear()
                fail(StatisticsError.TooManyRequests, named)
                repository.refresh(url, force = true)

                clock.advance(kept.minusMillis(1))
                repository.refresh(url, force = true)
                client.statisticsRequests shouldBe listOf(url)

                clock.advance(Duration.ofMillis(1))
                client.statisticsResults[url.shortURL] = StatisticsResult.Success(new.copy(fetchedAt = clock.instant()))
                repository.refresh(url, force = true)
                client.statisticsRequests shouldBe listOf(url, url)
            }
        }

        should("ask again for young numbers once the internet is back") {
            repository.refresh(url, force = false)
            networkMonitor.online = false
            repository.refresh(url, force = true)
            repository.refresh(url, force = false)
            state() shouldBe StatisticsState(new, StatisticsError.Offline)

            networkMonitor.online = true
            repository.refresh(url, force = false)

            state() shouldBe StatisticsState(new)
            client.statisticsRequests shouldBe listOf(url, url)
        }

        should("drop the error of young numbers when the pause of the service is over") {
            repository.refresh(url, force = false)
            fail(StatisticsError.TooManyRequests, Duration.ofMinutes(5))
            repository.refresh(url, force = true)
            clock.advance(Duration.ofMinutes(5).minusMillis(1))
            repository.refresh(url, force = false)
            state() shouldBe StatisticsState(new, StatisticsError.TooManyRequests)

            clock.advance(Duration.ofMillis(1))
            repository.refresh(url, force = false)

            state() shouldBe StatisticsState(new)
            client.statisticsRequests shouldBe listOf(url, url)
        }

        should("keep another error of young numbers") {
            repository.refresh(url, force = false)
            fail(StatisticsError.NoAnswer)
            repository.refresh(url, force = true)

            repository.refresh(url, force = false)

            state() shouldBe StatisticsState(new, StatisticsError.NoAnswer)
        }

        should("drop the numbers of a removed link and the answer to its running request") {
            store.statistics[url.shortURL] = old
            val gate = CompletableDeferred<Unit>()
            client.gate = gate
            repository.refresh(url, force = false)

            repository.remove(listOf(url, other))
            gate.complete(Unit)

            store.statistics shouldBe emptyMap()
            state() shouldBe StatisticsState()
        }

        should("remove a link that has no request") {
            store.statistics[url.shortURL] = old
            state()

            repository.remove(listOf(url))

            state() shouldBe StatisticsState()
        }
    },
)
