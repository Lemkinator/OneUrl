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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** Holds the keys in memory; [get] waits for [gate] while one is set, and every call fails while [failing] is set. */
class FakeApiKeyStore(
    apiKey: ApiKey? = null,
) : ApiKeyStore {
    private val keys = MutableStateFlow(mapOf(KeyService.Tly to apiKey))
    var gate: CompletableDeferred<Unit>? = null
    var failing = false

    /** The key of T.LY. */
    var apiKey: ApiKey?
        get() = keys.value[KeyService.Tly]
        set(value) = keys.update { it + (KeyService.Tly to value) }

    override suspend fun get(service: KeyService): StoredKey {
        gate?.await()
        if (failing) return StoredKey.Unavailable
        return keys.value[service]?.let(StoredKey::Key) ?: StoredKey.None
    }

    override suspend fun set(
        service: KeyService,
        apiKey: ApiKey?,
    ): KeyWrite {
        if (failing) return KeyWrite.Failed
        keys.update { it + (service to apiKey) }
        return KeyWrite.Saved
    }

    override fun observe(service: KeyService): Flow<StoredKey> = keys.map { get(service) }.distinctUntilChanged()
}
