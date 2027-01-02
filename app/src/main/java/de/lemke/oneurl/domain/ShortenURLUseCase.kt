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

import de.lemke.oneurl.R
import de.lemke.oneurl.domain.generateURL.GenerateURLUseCase
import de.lemke.oneurl.domain.model.AddURLResult
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.ShortenURLResult
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.URL
import java.time.ZonedDateTime
import javax.inject.Inject

/** Shortens a long URL and saves the entry, unless a stored entry already answers it. */
class ShortenURLUseCase @Inject constructor(
    private val getURL: GetURLUseCase,
    private val getURLTitle: GetURLTitleUseCase,
    private val generateURL: GenerateURLUseCase,
    private val addURL: AddURLUseCase,
) {
    suspend operator fun invoke(
        provider: ShorteningProvider,
        longURL: TargetURL,
        alias: String,
        description: String,
        onProgress: (Int) -> Unit,
    ): ShortenURLResult {
        val usedAlias = if (provider.aliasConfig == null) "" else alias
        val storedShortURL = storedShortURL(provider, longURL, usedAlias)
        return if (storedShortURL != null) {
            ShortenURLResult.AlreadyShortened(storedShortURL)
        } else {
            create(provider, longURL, usedAlias, description, onProgress)
        }
    }

    private suspend fun storedShortURL(
        provider: ShorteningProvider,
        longURL: TargetURL,
        alias: String,
    ): String? {
        val existingURLs = getURL(provider, longURL)
        val match =
            if (alias.isBlank()) existingURLs.firstOrNull() else existingURLs.find { it.shortURL == "${provider.baseURL}/$alias" }
        return match?.shortURL
    }

    private suspend fun create(
        provider: ShorteningProvider,
        longURL: TargetURL,
        alias: String,
        description: String,
        onProgress: (Int) -> Unit,
    ): ShortenURLResult {
        var title = ""
        val result =
            generateURL(provider, longURL, alias, onProgress) {
                onProgress(R.string.fetching_title)
                title = getURLTitle(longURL).orEmpty()
            }
        return when (result) {
            is GenerateURLResult.Failure -> {
                ShortenURLResult.Failed(result.error)
            }

            is GenerateURLResult.Success -> {
                save(
                    URL(
                        shortURL = result.shortURL,
                        longURL = longURL.value,
                        shortURLProvider = provider,
                        favorite = false,
                        title = title,
                        description = description,
                        added = ZonedDateTime.now(),
                    ),
                )
            }
        }
    }

    private suspend fun save(url: URL): ShortenURLResult =
        when (addURL(url)) {
            AddURLResult.AlreadyStored -> ShortenURLResult.AlreadyShortened(url.shortURL)
            AddURLResult.Added -> ShortenURLResult.Added(url.shortURL, url.title)
        }
}
