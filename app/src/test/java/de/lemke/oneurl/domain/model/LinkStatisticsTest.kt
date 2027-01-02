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
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.LocalDate

class LinkStatisticsTest : ShouldSpec(
    {
        fun day(text: String) = LocalDate.parse(text)

        val dailyClicks =
            DailyClicks(
                lastDay = day("2027-01-01"),
                clicks = mapOf(day("2026-10-04") to 1, day("2026-12-26") to 2, day("2027-01-01") to 4),
            )

        should("give each of the last 7 and 30 days its own period") {
            val week = dailyClicks.inPeriodsOf(StatisticsRange.Week)

            week.size shouldBe 7
            week.first() shouldBe PeriodClicks(day("2026-12-26"), day("2026-12-26"), 2)
            week[1].clicks shouldBe 0L
            week.last() shouldBe PeriodClicks(day("2027-01-01"), day("2027-01-01"), 4)
            dailyClicks.inPeriodsOf(StatisticsRange.Month).size shouldBe 30
        }

        should("join 90 days into weeks that end with the last day") {
            val weeks = dailyClicks.inPeriodsOf(StatisticsRange.Quarter)

            weeks.size shouldBe 13
            weeks.first() shouldBe PeriodClicks(day("2026-10-04"), day("2026-10-09"), 1)
            weeks.last() shouldBe PeriodClicks(day("2026-12-26"), day("2027-01-01"), 6)
        }

        should("know clicks from any part of the answer") {
            val none = LinkStatistics(Instant.parse("2027-01-01T23:30:00Z"), total = 0, countries = listOf(NamedCount("DE", 0)))

            none.hasClicks.shouldBeFalse()
            none.copy(total = 1).hasClicks.shouldBeTrue()
            none.copy(lastVisit = Instant.parse("2026-01-01T00:00:00Z")).hasClicks.shouldBeTrue()
            none.copy(countries = listOf(NamedCount("DE", 1))).hasClicks.shouldBeTrue()
            none.copy(referrers = listOf(NamedCount("Direct", 1))).hasClicks.shouldBeTrue()
            none.copy(devices = listOf(NamedCount("mobile", 1))).hasClicks.shouldBeTrue()
        }
    },
)
