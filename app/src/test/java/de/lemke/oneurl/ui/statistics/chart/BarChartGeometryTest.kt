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

import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe

private val PLOT = Box(0f, 0f, 280f, 100f)

private fun geometry(vararg counts: Int) =
    BarChartGeometry(
        PLOT,
        density = 1f,
        BarChart(counts.mapIndexed { index, count -> Bar(count.toLong(), label = null, isStrong = index == 0, description = "") }),
    )

class BarChartGeometryTest : ShouldSpec(
    {
        should("step the axis in 1, 2 and 5") {
            listOf(0L, 1L, 2L, 3L, 4L, 5L, 10L, 13L, 41L).map(::axisStep) shouldBe listOf(1L, 1L, 1L, 2L, 2L, 5L, 5L, 10L, 50L)
        }

        should("step the axis above the largest Int") {
            axisStep(Int.MAX_VALUE.toLong()) shouldBe 2_000_000_000L
            axisStep(5_000_000_000L) shouldBe 5_000_000_000L
        }

        should("give every bar its slot and leave out a bar without a count") {
            val geometry = geometry(2, 4, 0, 1, 1, 1, 1)

            geometry.slots.size shouldBe 7
            geometry.slots[0] shouldBe Box(0f, 0f, 40f, 100f)
            geometry.blocks.size shouldBe 6
            geometry.blocks[0] shouldBe BarBlock(Box(6f, 50f, 34f, 100f), radius = 4f, isStrong = true)
            geometry.blocks[1].isStrong shouldBe false
            geometry.gridLines shouldBe listOf(GridLine(0, 100f), GridLine(2, 50f), GridLine(4, 0f))
        }

        should("make a bar at most 34 dp wide") {
            geometry(3, 6).blocks[1].box.width shouldBe 34f
        }

        should("keep a small count 3 dp high, with a radius of half that") {
            val block = geometry(500, 1).blocks[1]

            block.box.height shouldBe 3f
            block.radius shouldBe 1.5f
        }

        should("keep the axis of a chart without bars") {
            val geometry = geometry()

            geometry.blocks shouldBe emptyList()
            geometry.gridLines.map { it.value } shouldBe listOf(0L, 1L, 2L)
        }
    },
)
