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

package de.lemke.oneurl.domain.generateURL

import de.lemke.commonutils.di.DefaultDispatcher
import de.lemke.oneurl.R
import de.lemke.oneurl.data.ApiKeyStore
import de.lemke.oneurl.data.NetworkMonitor
import de.lemke.oneurl.data.ShortURLClient
import de.lemke.oneurl.data.StoredKey
import de.lemke.oneurl.domain.CheckURLSafetyUseCase
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.KeyedProvider
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.UrlhausResult
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

class GenerateURLUseCase @Inject constructor(
    private val networkMonitor: NetworkMonitor,
    private val checkURLSafety: CheckURLSafetyUseCase,
    private val shortURLClient: ShortURLClient,
    private val apiKeys: ApiKeyStore,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    // Guard clauses are interleaved with onProgress() calls that must fire in order; collapsing
    // to a single return would reorder those side effects for no readability gain.
    @Suppress("ReturnCount")
    suspend operator fun invoke(
        provider: ShorteningProvider,
        longURL: TargetURL,
        alias: String,
        onProgress: (Int) -> Unit,
        onURLSafe: suspend () -> Unit,
    ): GenerateURLResult {
        val maxLength = provider.maxLongURLLength
        if (maxLength != null && longURL.value.length > maxLength) {
            return GenerateURLResult.Failure(GenerateURLError.URLTooLong(provider.name, maxLength))
        }
        if (provider is KeyedProvider && apiKeys.get(provider.keyService) == StoredKey.None) {
            return GenerateURLResult.Failure(GenerateURLError.KeyMissing(provider.keyService))
        }
        onProgress(R.string.checking_internet)
        if (!withContext(defaultDispatcher) { networkMonitor.hasValidatedInternet() }) {
            return GenerateURLResult.Failure(GenerateURLError.NoInternet)
        }
        onProgress(R.string.checking_url)
        val safetyResult = checkURLSafety(longURL)
        if (safetyResult is UrlhausResult.Blacklisted) {
            return GenerateURLResult.Failure(
                GenerateURLError.BlacklistedURL(safetyResult.message, safetyResult.urlhausLink, safetyResult.virustotalLink),
            )
        }
        onURLSafe()
        onProgress(R.string.generating_url)
        return shortURLClient.create(provider, longURL, alias)
    }
}
