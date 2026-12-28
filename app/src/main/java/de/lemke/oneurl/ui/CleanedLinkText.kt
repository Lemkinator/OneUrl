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

import androidx.annotation.ColorInt
import androidx.core.text.buildSpannedString
import androidx.core.text.color
import androidx.core.text.strikeThrough
import de.lemke.oneurl.domain.model.LinkPart
import de.lemke.oneurl.domain.model.ProcessedURL

/** The whole link as one text, with the removed parts in [removedColor] and crossed out. */
fun ProcessedURL.toStyledText(
    @ColorInt removedColor: Int,
): CharSequence =
    buildSpannedString {
        parts.forEach { part ->
            when (part) {
                is LinkPart.Kept -> append(part.text)
                is LinkPart.Removed -> color(removedColor) { strikeThrough { append(part.text) } }
            }
        }
    }
