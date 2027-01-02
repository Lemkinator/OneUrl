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

data class BarChart(
    val bars: List<Bar>,
) {
    /** The count of the highest bar, 0 without one. */
    val highest: Long get() = bars.maxOfOrNull { it.count } ?: 0L
}

/** One column: its [count], the text below it, whether it stands out, and what TalkBack says. */
data class Bar(
    val count: Long,
    val label: String?,
    val isStrong: Boolean,
    val description: String,
)
