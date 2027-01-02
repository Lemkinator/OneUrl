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

import de.lemke.oneurl.domain.model.ClickCountPeriod
import de.lemke.oneurl.domain.model.DailyClicks
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.NamedCount
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Test

abstract class StatisticsStoreContract {
    protected abstract fun createStore(): StatisticsStore

    protected val full =
        LinkStatistics(
            fetchedAt = Instant.parse("2027-01-01T17:20:30.123Z"),
            total = 2,
            dailyClicks =
                DailyClicks(
                    lastDay = LocalDate.parse("2027-01-02"),
                    clicks = mapOf(LocalDate.parse("2026-12-31") to 1, LocalDate.parse("2027-01-01") to 1),
                ),
            lastVisit = Instant.parse("2027-01-01T17:00:00Z"),
            visitors = 1,
            countries = listOf(NamedCount("DE", 1), NamedCount("XX", 1)),
            referrers = listOf(NamedCount("Direct", 2)),
            devices = listOf(NamedCount("mobile", 2)),
            breakdownPeriod = ClickCountPeriod.AllTime,
        )
    private val plain = LinkStatistics(fetchedAt = Instant.parse("2027-01-01T17:20:30Z"), total = 1)

    @Test
    fun readReturnsNullBeforeAnyWrite() =
        runTest {
            createStore().read("https://spoo.me/a") shouldBe null
        }

    @Test
    fun readReturnsWhatWasWrittenForEachLink() =
        runTest {
            val store = createStore()

            store.write("https://spoo.me/a", full)
            store.write("https://spoo.me/A", plain)

            store.read("https://spoo.me/a") shouldBe full
            store.read("https://spoo.me/A") shouldBe plain
        }

    @Test
    fun writeReplacesTheStatisticsOfItsLink() =
        runTest {
            val store = createStore()
            store.write("https://spoo.me/a", full)

            store.write("https://spoo.me/a", plain)

            store.read("https://spoo.me/a") shouldBe plain
        }

    @Test
    fun deleteRemovesOnlyItsLink() =
        runTest {
            val store = createStore()
            store.write("https://spoo.me/a", full)
            store.write("https://spoo.me/b", plain)

            store.delete("https://spoo.me/a")
            store.delete("https://spoo.me/missing")

            store.read("https://spoo.me/a") shouldBe null
            store.read("https://spoo.me/b") shouldBe plain
        }
}
