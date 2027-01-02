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
import de.lemke.oneurl.data.DeletedURLs
import de.lemke.oneurl.data.StatisticsRepository
import de.lemke.oneurl.data.URLRepository
import de.lemke.oneurl.domain.model.URL
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

class DeleteURLUseCase @Inject constructor(
    private val urlRepository: URLRepository,
    private val statisticsRepository: StatisticsRepository,
    @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
) {
    suspend operator fun invoke(url: URL): DeletedURLs =
        withContext(defaultDispatcher) {
            urlRepository.deleteURL(url).also { statisticsRepository.remove(listOf(url)) }
        }

    suspend operator fun invoke(urls: List<URL>): DeletedURLs =
        withContext(defaultDispatcher) {
            urlRepository.deleteURLs(urls).also { statisticsRepository.remove(urls) }
        }
}
