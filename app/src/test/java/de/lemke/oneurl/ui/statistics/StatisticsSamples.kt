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

package de.lemke.oneurl.ui.statistics

import de.lemke.oneurl.domain.model.DailyClicks
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.NamedCount
import de.lemke.oneurl.domain.model.ShortURLProvider
import de.lemke.oneurl.domain.model.URL
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

internal val SAMPLE_NOW: Instant = Instant.parse("2027-01-01T18:20:00Z")
internal val SAMPLE_CLOCK: Clock = Clock.fixed(SAMPLE_NOW, ZoneOffset.UTC)
internal val SAMPLE_DAY: LocalDate = LocalDate.parse("2027-01-01")

/** The days of the drawing: a count for each of the last 30 days, then weeks with a few clicks. */
private val CLICKS =
    listOf(11, 7, 5, 1, 2, 3, 4, 8, 6, 3, 2, 4, 5, 9, 7, 3, 0, 1, 2, 5, 3, 4, 6, 4, 0, 0, 1, 3, 2, 1) +
        List(60) { if (it % 4 == 0) 3 else 1 }

internal fun sampleUrl(
    provider: ShortURLProvider,
    shortURL: String,
    title: String = "Recipe for Saturday",
) = URL(
    shortURL = shortURL,
    longURL = "https://example.com/recipe",
    shortURLProvider = provider,
    favorite = false,
    title = title,
    description = "",
    added = ZonedDateTime.parse("2026-09-15T10:30:00Z"),
)

internal fun sampleCounts() =
    LinkStatistics(
        fetchedAt = SAMPLE_NOW,
        total = CLICKS.sum().toLong(),
        dailyClicks =
            DailyClicks(
                lastDay = SAMPLE_DAY,
                clicks = CLICKS.mapIndexed { daysAgo, clicks -> SAMPLE_DAY.minusDays(daysAgo.toLong()) to clicks }.toMap(),
            ),
        lastVisit = SAMPLE_NOW,
    )

internal fun sampleWithoutClicks() = LinkStatistics(SAMPLE_NOW, total = 0, dailyClicks = DailyClicks(SAMPLE_DAY, emptyMap()))

internal fun sampleStatistics() =
    sampleCounts().copy(
        visitors = 131,
        countries =
            listOf("DE" to 94, "AT" to 41, "NL" to 24, "FR" to 19, "GB" to 8, "CH" to 6, "XX" to 3).map { (code, count) ->
                NamedCount(code, count)
            },
        referrers = listOf(NamedCount("Direct", 110), NamedCount("instagram.com", 57), NamedCount("google.com", 28)),
        devices = listOf(NamedCount("mobile", 135), NamedCount("desktop", 45), NamedCount("tablet", 12), NamedCount("unknown", 3)),
    )
