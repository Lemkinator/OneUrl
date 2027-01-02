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

import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import de.lemke.oneurl.R

/** A company whose services create links only under the user's own API key; one key serves all its services. */
enum class KeyService(
    val title: String,
    /** The page of the company that creates a key. */
    val keyPageURL: String,
    /** Answers 401 to an unknown key and creates nothing. */
    val checkURL: String,
    @param:StringRes val reason: Int,
    @param:ArrayRes val steps: Int,
) {
    Tly(
        title = "T.LY",
        keyPageURL = "https://t.ly/settings#/api",
        checkURL = "https://api.t.ly/api/v1/link/list",
        reason = R.string.tly_key_reason,
        steps = R.array.tly_key_steps,
    ),
}
