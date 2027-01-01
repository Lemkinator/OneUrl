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

/**
 * Lays out [sizes] so that each gets [least] or more: the smaller ones are raised to it and the others give up the excess in proportion.
 * The sum stays the same, unless it cannot hold [least] for each.
 */
internal fun apportion(
    sizes: List<Float>,
    least: Float,
): List<Float> {
    val total = maxOf(sizes.sum(), least * sizes.size)
    val raised = BooleanArray(sizes.size)
    while (true) {
        val scale = (total - least * raised.count { it }) / sizes.filterIndexed { index, _ -> !raised[index] }.sum()
        val below = sizes.indices.filter { !raised[it] && sizes[it] * scale < least }
        if (below.isEmpty()) return sizes.mapIndexed { index, size -> if (raised[index]) least else size * scale }
        below.forEach { raised[it] = true }
    }
}
