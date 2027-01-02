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

package de.lemke.oneurl.domain.model

import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class LinkStatisticsTest : ShouldSpec(
    {
        fun day(text: String) = LocalDate.parse(text)

        val statistics =
            LinkStatistics(
                fetchedAt = Instant.parse("2027-01-01T23:30:00Z"),
                total = 10,
                dailyClicks = mapOf(day("2026-10-04") to 1, day("2026-12-26") to 2, day("2027-01-01") to 4),
            )

        should("give each of the last 7 and 30 days its own period") {
            val week = statistics.clicksIn(StatisticsRange.Week, ZoneOffset.UTC)

            week.size shouldBe 7
            week.first() shouldBe PeriodClicks(day("2026-12-26"), day("2026-12-26"), 2)
            week[1].clicks shouldBe 0L
            week.last() shouldBe PeriodClicks(day("2027-01-01"), day("2027-01-01"), 4)
            statistics.clicksIn(StatisticsRange.Month, ZoneOffset.UTC).size shouldBe 30
        }

        should("join 90 days into weeks that end today") {
            val weeks = statistics.clicksIn(StatisticsRange.Quarter, ZoneOffset.UTC)

            weeks.size shouldBe 13
            weeks.first() shouldBe PeriodClicks(day("2026-10-04"), day("2026-10-09"), 1)
            weeks.last() shouldBe PeriodClicks(day("2026-12-26"), day("2027-01-01"), 6)
        }

        should("end with the day of the request in the given zone") {
            statistics
                .clicksIn(StatisticsRange.Week, ZoneId.of("Asia/Tokyo"))
                .last()
                .to shouldBe day("2027-01-02")
        }

        should("count nothing without daily clicks") {
            statistics
                .copy(dailyClicks = null)
                .clicksIn(StatisticsRange.Week, ZoneOffset.UTC)
                .sumOf { it.clicks } shouldBe 0L
        }
    },
)
