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

package de.lemke.oneurl.ui.statistics.chart

private const val BAR_SHARE_OF_SLOT = 0.7f
private const val MAX_BAR_DP = 34f
private const val CORNER_DP = 4f
private const val MIN_BAR_DP = 3f
private const val DECADE = 10L
private const val FIVE = 5L

/** The smallest of 1, 2, 5, 10, 20, 50 and so on that reaches [highest] in two steps. */
fun axisStep(highest: Long): Long =
    generateSequence(1L) { it * DECADE }
        .flatMap { sequenceOf(it, 2 * it, FIVE * it) }
        .first { 2 * it >= highest }

data class BarBlock(
    val box: Box,
    val radius: Float,
    val isStrong: Boolean,
)

data class GridLine(
    val value: Long,
    val y: Float,
)

/** Where the bars of [chart] lie in the [plot] area. */
class BarChartGeometry(
    private val plot: Box,
    density: Float,
    chart: BarChart,
) {
    private val step = axisStep(chart.highest)
    private val slotWidth = plot.width / chart.bars.size
    private val barWidth = minOf(slotWidth * BAR_SHARE_OF_SLOT, MAX_BAR_DP * density)

    /** The whole column of each bar. */
    val slots: List<Box> =
        List(chart.bars.size) { Box(plot.left + it * slotWidth, plot.top, plot.left + (it + 1) * slotWidth, plot.bottom) }

    /** A bar is as high as its count on the axis, or 3 dp. One without a count is left out. */
    val blocks: List<BarBlock> =
        chart.bars.zip(slots).filter { (bar, _) -> bar.count > 0 }.map { (bar, slot) ->
            val height = maxOf(heightOf(bar.count), MIN_BAR_DP * density)
            BarBlock(
                box = Box(slot.centerX - barWidth / 2, plot.bottom - height, slot.centerX + barWidth / 2, plot.bottom),
                radius = minOf(CORNER_DP * density, barWidth / 2, height / 2),
                isStrong = bar.isStrong,
            )
        }

    val gridLines: List<GridLine> = listOf(0L, step, 2 * step).map { GridLine(it, plot.bottom - heightOf(it)) }

    private fun heightOf(value: Long): Float = plot.height * value / (2 * step)
}
