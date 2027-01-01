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

package de.lemke.oneurl.data

import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import kotlinx.coroutines.CompletableDeferred

/** Answers every check with [result] once [gate] is open, and records each checked key. */
class FakeKeyCheckClient : KeyCheckClient {
    var result = KeyCheck.Accepted
    var gate: CompletableDeferred<Unit>? = null
    val checked = mutableListOf<Pair<KeyService, ApiKey>>()

    override suspend fun check(
        service: KeyService,
        apiKey: ApiKey,
    ): KeyCheck {
        checked += service to apiKey
        gate?.await()
        return result
    }
}
