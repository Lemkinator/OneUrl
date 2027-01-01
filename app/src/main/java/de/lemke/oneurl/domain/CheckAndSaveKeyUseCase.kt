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

package de.lemke.oneurl.domain

import de.lemke.commonutils.di.DefaultDispatcher
import de.lemke.oneurl.data.ApiKeyStore
import de.lemke.oneurl.data.KeyCheck
import de.lemke.oneurl.data.KeyCheckClient
import de.lemke.oneurl.data.KeyWrite
import de.lemke.oneurl.data.NetworkMonitor
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

enum class KeySaveResult {
    Saved,
    UnknownKey,
    NoAccess,
    NoConnection,
    NoAnswer,
    StoreFailed,
}

/** Stores a key only after its service accepted it; every other result leaves the stored key as it is. */
class CheckAndSaveKeyUseCase @Inject constructor(
    private val networkMonitor: NetworkMonitor,
    private val keyCheckClient: KeyCheckClient,
    private val apiKeys: ApiKeyStore,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    suspend operator fun invoke(
        service: KeyService,
        apiKey: ApiKey,
    ): KeySaveResult =
        if (withContext(defaultDispatcher) { networkMonitor.hasValidatedInternet() }) {
            when (keyCheckClient.check(service, apiKey)) {
                KeyCheck.Accepted -> save(service, apiKey)
                KeyCheck.Unknown -> KeySaveResult.UnknownKey
                KeyCheck.NoAccess -> KeySaveResult.NoAccess
                KeyCheck.NoAnswer -> KeySaveResult.NoAnswer
            }
        } else {
            KeySaveResult.NoConnection
        }

    private suspend fun save(
        service: KeyService,
        apiKey: ApiKey,
    ): KeySaveResult =
        when (apiKeys.set(service, apiKey)) {
            KeyWrite.Saved -> KeySaveResult.Saved
            KeyWrite.Failed -> KeySaveResult.StoreFailed
        }
}
