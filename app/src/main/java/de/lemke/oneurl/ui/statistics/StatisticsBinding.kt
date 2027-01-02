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

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.Typeface.BOLD
import android.graphics.Typeface.NORMAL
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import androidx.core.view.children
import androidx.core.view.isVisible
import com.google.android.material.tabs.TabLayout
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.StatisticsCardClicksBinding
import de.lemke.oneurl.databinding.StatisticsCardDevicesBinding
import de.lemke.oneurl.databinding.StatisticsCardSharesBinding
import de.lemke.oneurl.databinding.StatisticsRowLegendBinding
import de.lemke.oneurl.databinding.StatisticsRowShareBinding
import de.lemke.oneurl.databinding.ViewStatisticsCardsBinding
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.NamedCount
import de.lemke.oneurl.domain.model.PeriodClicks
import de.lemke.oneurl.domain.model.StatisticsRange
import de.lemke.oneurl.ui.statistics.chart.Bar
import de.lemke.oneurl.ui.statistics.chart.BarChart
import de.lemke.oneurl.ui.statistics.chart.Share
import de.lemke.oneurl.ui.statistics.chart.ShareFill
import java.time.Instant
import kotlin.math.ceil

private const val MAX_ROWS = 5
private const val LARGE_FONT_SCALE = 1.3f
private const val MAX_LEGEND_COLUMNS = 3
private const val TAB_TEXT_SIZE_DP = 15f

/** One row of a list card. [flag] is null in a card without flags. */
private class ShareRow(
    val name: String,
    val count: Long,
    val flag: String? = null,
)

private enum class Device(
    @StringRes val nameRes: Int,
    @ColorRes val colorRes: Int,
) {
    Phone(R.string.statistics_phone, R.color.primary_color_themed),
    Computer(R.string.statistics_computer, R.color.statistics_accent_soft),
    Tablet(R.string.statistics_tablet, R.color.statistics_tablet),
    Unknown(R.string.statistics_unknown, R.color.statistics_unknown),
    ;

    companion object {
        fun of(name: String) =
            when (name) {
                "mobile" -> Phone
                "desktop" -> Computer
                "tablet" -> Tablet
                else -> Unknown
            }
    }
}

/**
 * The library makes a selected tab bold and never takes that back, and lets TalkBack and the keyboard stop twice on each tab. Its tabs have
 * a fixed height, so their text stops to grow at [LARGE_FONT_SCALE].
 */
internal fun TabLayout.emphasizeSelectedTab() {
    val tabs = (getChildAt(0) as ViewGroup).children.filterIsInstance<ViewGroup>()
    tabs.forEachIndexed { index, tab ->
        tab.children.forEach { it.isFocusable = false }
        val text = tab.findViewById<TextView>(android.R.id.text1)
        text.setTextSize(TypedValue.COMPLEX_UNIT_DIP, TAB_TEXT_SIZE_DP * minOf(resources.configuration.fontScale, LARGE_FONT_SCALE))
        text.setTypeface(Typeface.create(text.typeface, if (index == selectedTabPosition) BOLD else NORMAL))
    }
}

internal fun ViewStatisticsCardsBinding.bind(
    statistics: LinkStatistics,
    state: StatisticsUiState,
    texts: StatisticsTexts,
) {
    clicksCard.bind(statistics, state, texts)
    // A new range changes the clicks only. Rows that stay keep the focus of TalkBack.
    if (root.tag == statistics) return
    root.tag = statistics
    val period = texts.period(statistics.breakdownPeriod)
    countriesCard.bind(R.string.statistics_countries, period, statistics.countries.toRows(texts, texts::country, texts::flag), texts)
    referrersCard.bind(R.string.statistics_referrers, period, statistics.referrers.toRows(texts, texts::referrer), texts)
    devicesCard.bind(period, statistics.devices, texts)
}

private fun StatisticsCardClicksBinding.bind(
    statistics: LinkStatistics,
    state: StatisticsUiState,
    texts: StatisticsTexts,
) {
    chart.isVisible = statistics.dailyClicks != null
    if (statistics.dailyClicks == null) {
        label.text = texts.period(statistics.breakdownPeriod)
        number.text = texts.number(statistics.total)
        showDetails(statistics.visitors, statistics.lastVisit, texts)
        return
    }
    val periods = statistics.clicksIn(state.range, texts.zone)
    val selected = state.selectedPeriod?.let(periods::get)
    label.text = if (selected == null) texts.clicksInDays(state.range.days) else texts.period(selected)
    number.text = texts.number(if (selected == null) periods.sumOf { it.clicks } else selected.clicks)
    // The service counts the different visitors of all days together, which fits the longest range only.
    val visitors = statistics.visitors.takeIf { state.range == StatisticsRange.Quarter && selected == null }
    showDetails(visitors, statistics.lastVisit, texts)
    val strongIndex = state.selectedPeriod ?: periods.lastIndex
    chart.chart =
        BarChart(
            periods.mapIndexed { index, period ->
                Bar(
                    count = period.clicks,
                    label = labelOf(periods, index, state.range, texts),
                    isStrong = index == strongIndex,
                    description = "${texts.period(period)}, ${texts.clicks(period.clicks)}",
                )
            },
        )
}

private fun StatisticsCardClicksBinding.showDetails(
    visitors: Int?,
    lastVisit: Instant?,
    texts: StatisticsTexts,
) {
    details.text = listOfNotNull(visitors?.let(texts::visitors), lastVisit?.let(texts::lastVisit)).joinToString(" · ")
    details.isVisible = details.text.isNotEmpty()
}

private fun labelOf(
    periods: List<PeriodClicks>,
    index: Int,
    range: StatisticsRange,
    texts: StatisticsTexts,
): String? =
    when {
        range == StatisticsRange.Week -> texts.weekday(periods[index].to)
        index == periods.lastIndex -> texts.axisDay(periods[index].to)
        index == 0 || index == periods.size / 2 -> texts.axisDay(periods[index].from)
        else -> null
    }

/** The first [MAX_ROWS] entries and the sum of the others. */
private fun List<NamedCount>.toRows(
    texts: StatisticsTexts,
    nameOf: (String) -> String,
    flagOf: ((String) -> String)? = null,
): List<ShareRow> {
    val rows = take(MAX_ROWS).map { ShareRow(nameOf(it.name), it.count.toLong(), flagOf?.invoke(it.name)) }
    val others = drop(MAX_ROWS).sumOf { it.count.toLong() }
    return if (others > 0) rows + ShareRow(texts.others, others, flagOf?.let { "" }) else rows
}

private fun StatisticsCardSharesBinding.bind(
    @StringRes titleRes: Int,
    periodText: String,
    shares: List<ShareRow>,
    texts: StatisticsTexts,
) {
    root.isVisible = shares.any { it.count > 0 }
    if (!root.isVisible) return
    title.setText(titleRes)
    period.text = periodText
    rows.removeAllViews()
    val highest = shares.map { it.count }.max()
    val bindings =
        shares.map { share ->
            StatisticsRowShareBinding.inflate(root.inflater, rows, true).also { it.bind(share, highest, texts) }
        }
    // Same widths in every row, so the bars line up.
    val countWidth = bindings.map { it.count.textWidth }.max()
    val flagWidth = bindings.map { it.flag.textWidth }.max()
    bindings.forEach {
        it.count.minWidth = countWidth
        it.flag.minWidth = flagWidth
    }
}

private fun StatisticsRowShareBinding.bind(
    share: ShareRow,
    highest: Long,
    texts: StatisticsTexts,
) {
    name.text = share.name
    flag.text = share.flag
    flag.isVisible = share.flag != null
    count.text = texts.number(share.count)
    bar.isVisible = !root.hasLargeFont
    barBelow.isVisible = root.hasLargeFont
    val fill = ShareFill(listOf(Share(share.count, root.context.getColor(R.color.primary_color_themed))), highest)
    listOf(bar, barBelow).forEach { it.render(fill) }
    root.contentDescription = "${share.name}, ${texts.clicks(share.count)}"
}

private fun StatisticsCardDevicesBinding.bind(
    periodText: String,
    counts: List<NamedCount>,
    texts: StatisticsTexts,
) {
    val context = root.context
    val devices =
        Device.entries
            .map { device -> device to counts.filter { Device.of(it.name) == device }.sumOf { it.count.toLong() } }
            .filter { (_, count) -> count > 0 }
    root.isVisible = devices.isNotEmpty()
    if (devices.isEmpty()) return
    devicesPeriod.text = periodText
    bar.render(ShareFill(devices.map { (device, count) -> Share(count, context.getColor(device.colorRes)) }, devices.sumOf { it.second }))
    val columns =
        when {
            root.hasLargeFont -> 1
            devices.size > MAX_LEGEND_COLUMNS -> 2
            else -> devices.size
        }
    legend.removeAllViews()
    devices.chunked(columns).forEach { line ->
        val views = LinearLayout(context).also { legend.addView(it, MATCH_PARENT, WRAP_CONTENT) }
        line.forEach { (device, count) -> views.addLegend(device, count, texts) }
    }
}

private fun LinearLayout.addLegend(
    device: Device,
    count: Long,
    texts: StatisticsTexts,
) {
    val name = context.getString(device.nameRes)
    val row = StatisticsRowLegendBinding.inflate(inflater, this, true)
    row.dot.backgroundTintList = ColorStateList.valueOf(context.getColor(device.colorRes))
    row.text.text =
        buildSpannedString {
            append("$name ")
            bold { append(texts.number(count)) }
        }
    row.root.contentDescription = "$name, ${texts.clicks(count)}"
    row.root.layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)
}

private val TextView.textWidth: Int get() = ceil(paint.measureText(text.toString())).toInt()

private val View.hasLargeFont: Boolean get() = resources.configuration.fontScale > LARGE_FONT_SCALE

private val View.inflater: LayoutInflater get() = LayoutInflater.from(context)
