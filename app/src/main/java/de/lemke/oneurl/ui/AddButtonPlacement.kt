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

package de.lemke.oneurl.ui

/**
 * The margins in dp that put the round add button beside the search pill, or above it if the page is too narrow.
 * Above the pill it covers the end of the list, so the last link needs [spaceBelowLinks] more.
 */
internal data class AddButtonPlacement(
    val end: Float,
    val bottom: Float,
    val spaceBelowLinks: Float,
) {
    /** The distance from the bottom of the page to the top edge of the button. */
    val top: Float get() = bottom + BUTTON_SIZE

    companion object {
        private const val BUTTON_SIZE = 56f
        private const val PILL_HEIGHT = 52f
        private const val MIN_GAP = 8f
        private const val MAX_END = 24f

        /** [pillTop] is the distance from the bottom of the page to the top edge of the pill. */
        fun of(
            pageWidth: Float,
            pillWidth: Float,
            pillTop: Float,
        ): AddButtonPlacement {
            val freeWidth = (pageWidth - pillWidth) / 2
            return if (freeWidth < BUTTON_SIZE + 2 * MIN_GAP) {
                AddButtonPlacement(end = MAX_END, bottom = pillTop + MIN_GAP, spaceBelowLinks = BUTTON_SIZE + 2 * MIN_GAP)
            } else {
                AddButtonPlacement(
                    end = ((freeWidth - BUTTON_SIZE) / 2).coerceAtMost(MAX_END),
                    bottom = pillTop - (PILL_HEIGHT + BUTTON_SIZE) / 2,
                    spaceBelowLinks = 0f,
                )
            }
        }
    }
}
