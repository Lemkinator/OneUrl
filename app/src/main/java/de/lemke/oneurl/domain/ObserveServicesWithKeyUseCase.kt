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

import de.lemke.oneurl.data.ApiKeyStore
import de.lemke.oneurl.data.StoredKey
import de.lemke.oneurl.domain.model.KeyService
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** The services whose API key is stored and readable, now and after each change. */
class ObserveServicesWithKeyUseCase @Inject constructor(
    private val apiKeys: ApiKeyStore,
) {
    operator fun invoke(): Flow<Set<KeyService>> =
        combine(KeyService.entries.map { service -> apiKeys.observe(service).map { service.takeIf { _ -> it is StoredKey.Key } } }) {
            it.filterNotNull().toSet()
        }
}
