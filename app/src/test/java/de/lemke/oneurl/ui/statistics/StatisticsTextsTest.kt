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

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.lemke.oneurl.domain.model.ClickCountPeriod
import de.lemke.oneurl.domain.model.PeriodClicks
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.StatisticsError
import io.kotest.matchers.shouldBe
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [26, 36])
class StatisticsTextsTest {
    private val now = Instant.parse("2027-01-01T17:20:00Z")
    private val today = LocalDate.parse("2027-01-01")
    private val texts by lazy {
        StatisticsTexts(ApplicationProvider.getApplicationContext(), Clock.fixed(now, ZoneId.of("Europe/Berlin")))
    }

    /** ICU puts a narrow no-break space before AM and PM from Android 14 on. */
    private fun String.plainSpaces() = replace('\u202F', ' ')

    @Test
    fun `counts take the form of their number`() {
        texts.clicks(1) shouldBe "1 click"
        texts.clicks(1234) shouldBe "1,234 clicks"
        texts.clicks(3_000_000_000) shouldBe "3,000,000,000 clicks"
        texts.visitors(1) shouldBe "1 visitor"
        texts.visitors(71) shouldBe "71 different visitors"
    }

    @Test
    @Config(sdk = [36])
    fun `a period names its day or its first and last day`() {
        texts.period(PeriodClicks(today, today, 1)) shouldBe "Fri, Jan 1"
        texts.period(PeriodClicks(today.minusDays(6), today, 1)) shouldBe "Dec 26 – Jan 1"
        texts.period(ClickCountPeriod.Last90Days) shouldBe "Last 90 days"
        texts.period(ClickCountPeriod.AllTime) shouldBe "Since the link exists"
    }

    @Test
    @Config(sdk = [36])
    fun `the axis names today and other days`() {
        texts.axisDay(today) shouldBe "today"
        texts.axisDay(today.minusDays(1)) shouldBe "Dec 31"
        texts.weekday(today) shouldBe "Fri"
    }

    @Test
    @Config(sdk = [36])
    fun `the last visit has a time today and a date before`() {
        texts.lastVisit(now).plainSpaces() shouldBe "last one today, 6:20 PM"
        texts.lastVisit(Instant.parse("2026-12-31T22:59:00Z")) shouldBe "last one on Dec 31"
    }

    @Test
    @Config(sdk = [36], qualifiers = "de")
    fun `German names dates and countries its own way`() {
        texts.period(PeriodClicks(today, today, 1)) shouldBe "Fr., 1. Jan."
        texts.country("AT") shouldBe "Österreich"
        texts.lastVisit(now) shouldBe "zuletzt heute, 18:20"
    }

    @Test
    fun `countries have a name and a flag unless they are unknown`() {
        texts.country("DE") shouldBe "Germany"
        texts.flag("DE") shouldBe "\uD83C\uDDE9\uD83C\uDDEA"
        for (code in listOf("XX", "QQ", "Unknown", "d1", "1A")) texts.country(code) shouldBe "Unknown"
        for (code in listOf("XX", "QQ", "Unknown", "d1", "1A")) texts.flag(code) shouldBe ""
    }

    @Test
    fun `referrers keep their name but for the fixed ones`() {
        listOf("Direct", "Unknown", "google.com").map(texts::referrer) shouldBe listOf("Direct", "Unknown", "google.com")
    }

    @Test
    @Config(sdk = [36])
    fun `each error has its text, with the time of the numbers below`() {
        StatisticsError.entries.map { texts.error(it, Spoome.Default) } shouldBe
            listOf(
                "No internet connection.",
                "spoo.me takes no more requests at the moment. It works again later.",
                "spoo.me has no numbers for this link.",
                "spoo.me protects the numbers of this link with its password.",
                "spoo.me has no answer right now.",
            )
        texts.oldNumbers(StatisticsError.Offline, Spoome.Default, now).plainSpaces() shouldBe
            "No internet connection. Numbers from Jan 1, 6:20 PM."
    }
}
