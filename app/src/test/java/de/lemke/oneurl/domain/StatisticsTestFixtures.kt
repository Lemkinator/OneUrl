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

package de.lemke.oneurl.domain

import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.FakeStatisticsStore
import de.lemke.oneurl.data.NetworkMonitor
import de.lemke.oneurl.data.ShortURLClient
import de.lemke.oneurl.data.StatisticsRepository
import de.lemke.oneurl.data.StatisticsStore
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

internal val TEST_NOW: Instant = Instant.parse("2027-01-01T12:00:00Z")

/** Stands still until a test moves it. */
internal class MovableClock(
    private val zone: ZoneId = ZoneOffset.UTC,
) : Clock() {
    private var now = TEST_NOW

    fun advance(duration: Duration) {
        now += duration
    }

    override fun getZone(): ZoneId = zone

    override fun withZone(zone: ZoneId): Clock = fixed(now, zone)

    override fun instant(): Instant = now
}

@OptIn(ExperimentalCoroutinesApi::class)
internal fun statisticsRepository(
    client: ShortURLClient = FakeShortURLClient(),
    store: StatisticsStore = FakeStatisticsStore(),
    networkMonitor: NetworkMonitor = FakeNetworkMonitor(),
    clock: Clock = MovableClock(),
) = StatisticsRepository(store, client, networkMonitor, clock, CoroutineScope(UnconfinedTestDispatcher()))
