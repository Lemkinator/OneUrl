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

package de.lemke.oneurl.domain.model

/** An API key, trimmed and never blank. */
@JvmInline
value class ApiKey private constructor(val token: String) {
    /** The last characters, to tell two keys apart; empty for a key that is too short to show a part of it. */
    val ending: String
        get() = if (token.length >= MIN_LENGTH_TO_SHOW) token.takeLast(SHOWN_CHARACTERS) else ""

    override fun toString() = "ApiKey(****)"

    companion object {
        private const val SHOWN_CHARACTERS = 4
        private const val MIN_LENGTH_TO_SHOW = 16

        /** The key for [text], or null when [text] is blank. */
        fun ofOrNull(text: String): ApiKey? = text.trim().takeIf { it.isNotEmpty() }?.let(::ApiKey)
    }
}
