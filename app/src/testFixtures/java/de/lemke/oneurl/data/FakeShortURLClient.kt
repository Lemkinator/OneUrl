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

import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.StatisticsError
import de.lemke.oneurl.domain.model.StatisticsProvider
import de.lemke.oneurl.domain.model.StatisticsResult
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.URL
import kotlinx.coroutines.CompletableDeferred

/**
 * Answers [create] with the result set in [results] for the provider and [statistics] with the one set in [statisticsResults]
 * for the short URL, or with a failure. Each call waits for [gate] while one is set and is recorded.
 */
class FakeShortURLClient : ShortURLClient {
    val results = mutableMapOf<ShorteningProvider, GenerateURLResult>()
    val statisticsResults = mutableMapOf<String, StatisticsResult>()
    var gate: CompletableDeferred<Unit>? = null
    val created = mutableListOf<Create>()
    val statisticsRequests = mutableListOf<URL>()

    override suspend fun create(
        provider: ShorteningProvider,
        longURL: TargetURL,
        alias: String,
    ): GenerateURLResult {
        created += Create(provider, longURL.value, alias)
        gate?.await()
        return checkNotNull(results[provider]) { "no result set for ${provider.name}" }
    }

    override suspend fun statistics(
        provider: StatisticsProvider,
        url: URL,
    ): StatisticsResult {
        statisticsRequests += url
        gate?.await()
        return statisticsResults[url.shortURL] ?: StatisticsResult.Failure(StatisticsError.NoAnswer)
    }

    data class Create(
        val provider: ShorteningProvider,
        val longURL: String,
        val alias: String,
    )
}
