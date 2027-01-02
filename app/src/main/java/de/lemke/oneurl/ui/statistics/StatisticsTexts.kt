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

import android.content.Context
import android.text.format.DateFormat
import androidx.annotation.PluralsRes
import de.lemke.oneurl.R
import de.lemke.oneurl.domain.model.ClickCountPeriod
import de.lemke.oneurl.domain.model.PeriodClicks
import de.lemke.oneurl.domain.model.STATISTICS_DAYS
import de.lemke.oneurl.domain.model.ShortURLProvider
import de.lemke.oneurl.domain.model.StatisticsError
import java.text.NumberFormat
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val COUNTRY_CODE = Regex("[A-Z]{2}")
private const val REGIONAL_INDICATOR_A = 0x1F1E6

/** The texts of the statistics page in the language and time zone of the device. */
class StatisticsTexts(
    private val context: Context,
    private val clock: Clock,
) {
    private val resources = context.resources
    private val locale: Locale = resources.configuration.locales[0]
    private val numberFormat = NumberFormat.getIntegerInstance(locale)
    private val dayFormat = dateFormat("dMMM")
    private val dayWithWeekdayFormat = dateFormat("EEEdMMM")
    private val weekdayFormat = dateFormat("EEE")

    private val zone: ZoneId get() = clock.zone
    val others: String get() = context.getString(R.string.statistics_others)

    fun number(count: Long): String = numberFormat.format(count)

    fun clicks(count: Long): String = quantity(R.plurals.statistics_clicks, count)

    fun visitors(count: Int): String = quantity(R.plurals.statistics_visitors, count.toLong())

    fun days(days: Int): String = resources.getQuantityString(R.plurals.statistics_days, days, days)

    fun clicksInDays(days: Int): String = resources.getQuantityString(R.plurals.statistics_clicks_in_days, days, days)

    fun period(period: ClickCountPeriod): String =
        when (period) {
            ClickCountPeriod.AllTime -> context.getString(R.string.statistics_all_time)
            ClickCountPeriod.Last90Days -> resources.getQuantityString(R.plurals.statistics_last_days, STATISTICS_DAYS, STATISTICS_DAYS)
        }

    /** The day, or the first and the last day of a longer period. */
    fun period(period: PeriodClicks): String =
        if (period.from == period.to) {
            dayWithWeekdayFormat.format(period.from)
        } else {
            "${dayFormat.format(period.from)} – ${dayFormat.format(period.to)}"
        }

    fun weekday(day: LocalDate): String = weekdayFormat.format(day)

    fun axisDay(day: LocalDate): String =
        if (day == LocalDate.now(clock)) context.getString(R.string.statistics_today) else dayFormat.format(day)

    fun lastVisit(visit: Instant): String {
        val day = visit.atZone(zone).toLocalDate()
        return if (day == LocalDate.now(clock)) {
            context.getString(R.string.statistics_last_visit_today, timeOf(visit))
        } else {
            context.getString(R.string.statistics_last_visit, dateOf(visit))
        }
    }

    fun error(
        error: StatisticsError,
        provider: ShortURLProvider,
    ): String =
        when (error) {
            StatisticsError.Offline -> context.getString(R.string.statistics_error_offline)
            StatisticsError.TooManyRequests -> context.getString(R.string.statistics_error_too_many_requests, provider.name)
            StatisticsError.UnknownLink -> context.getString(R.string.statistics_error_unknown_link, provider.name)
            StatisticsError.Protected -> context.getString(R.string.statistics_error_protected, provider.name)
            StatisticsError.NoAnswer -> context.getString(R.string.statistics_error_no_answer, provider.name)
        }

    fun oldNumbers(
        error: StatisticsError,
        provider: ShortURLProvider,
        fetchedAt: Instant,
    ): String = context.getString(R.string.statistics_old_numbers, error(error, provider), "${dateOf(fetchedAt)}, ${timeOf(fetchedAt)}")

    /** The name of the country [code], or "Unknown" for a code that no country has. */
    fun country(code: String): String = countryName(code) ?: context.getString(R.string.statistics_unknown)

    /** The flag emoji of the country [code], empty for an unknown one. */
    fun flag(code: String): String =
        if (countryName(code) == null) {
            ""
        } else {
            buildString { code.forEach { appendCodePoint(REGIONAL_INDICATOR_A + (it - 'A')) } }
        }

    fun referrer(name: String): String =
        when (name) {
            "Direct" -> context.getString(R.string.statistics_direct)
            "Unknown" -> context.getString(R.string.statistics_unknown)
            else -> name
        }

    /** Null for a code without a country: its display name is the code itself. */
    private fun countryName(code: String): String? {
        if (!COUNTRY_CODE.matches(code)) return null
        val region = Locale.Builder().setRegion(code).build()
        return region.getDisplayCountry(locale).takeIf { it != code }
    }

    private fun quantity(
        @PluralsRes plural: Int,
        count: Long,
    ) = resources.getQuantityString(plural, count.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), number(count))

    private fun dateFormat(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

    private fun dateOf(instant: Instant): String = dayFormat.format(instant.atZone(zone))

    private fun timeOf(instant: Instant): String =
        DateFormat
            .getTimeFormat(context)
            .apply { timeZone = TimeZone.getTimeZone(zone) }
            .format(Date.from(instant))
}
