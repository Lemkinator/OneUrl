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

import java.time.Instant
import java.time.LocalDate

/** How many days before the day of a request the daily clicks reach back, that day included. */
const val STATISTICS_DAYS = 90

/**
 * What a service told about the visits of a link at [fetchedAt]. [total] covers the provider's [ShortURLProvider.clickCountPeriod],
 * [countries], [referrers] and [devices] cover [breakdownPeriod].
 *
 * @property dailyClicks Null if the service only counts or its days are unreadable.
 * @property visitors The different visitors in the last [STATISTICS_DAYS] days, null if the service does not tell.
 */
data class LinkStatistics(
    val fetchedAt: Instant,
    val total: Long,
    val dailyClicks: DailyClicks? = null,
    val lastVisit: Instant? = null,
    val visitors: Int? = null,
    val countries: List<NamedCount> = emptyList(),
    val referrers: List<NamedCount> = emptyList(),
    val devices: List<NamedCount> = emptyList(),
    val breakdownPeriod: ClickCountPeriod = ClickCountPeriod.Last90Days,
) {
    /** Whether the link was ever visited, as far as the service told. The lists can know visits that are too old for [total]. */
    val hasClicks: Boolean
        get() = total > 0 || lastVisit != null || (countries + referrers + devices).any { it.count > 0 }
}

/**
 * The [clicks] of the last [STATISTICS_DAYS] days up to [lastDay]; a day without an entry had none. [lastDay] is the day of the request
 * where the device was then, so the days still fit after a change of the time zone.
 */
data class DailyClicks(
    val lastDay: LocalDate,
    val clicks: Map<LocalDate, Int>,
) {
    /** The clicks of [range] up to [lastDay], oldest first. The first period can be shorter than the others. */
    fun inPeriodsOf(range: StatisticsRange): List<PeriodClicks> =
        (range.days - 1 downTo 0)
            .groupBy { it / range.daysPerPeriod }
            .values
            .map { daysAgo ->
                val days = daysAgo.map { lastDay.minusDays(it.toLong()) }
                PeriodClicks(days.first(), days.last(), days.sumOf { clicks[it]?.toLong() ?: 0L })
            }
}

/** A country code, referrer or kind of device with its [count] of clicks. */
data class NamedCount(
    val name: String,
    val count: Int,
)

data class PeriodClicks(
    val from: LocalDate,
    val to: LocalDate,
    val clicks: Long,
)

enum class StatisticsRange(
    val days: Int,
    val daysPerPeriod: Int,
) {
    Week(days = 7, daysPerPeriod = 1),
    Month(days = 30, daysPerPeriod = 1),
    Quarter(days = STATISTICS_DAYS, daysPerPeriod = 7),
}
