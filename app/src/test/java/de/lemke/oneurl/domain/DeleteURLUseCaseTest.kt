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

import de.lemke.oneurl.data.FakeStatisticsStore
import de.lemke.oneurl.data.FakeURLRepository
import de.lemke.oneurl.domain.model.LinkStatistics
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
class DeleteURLUseCaseTest : ShouldSpec(
    {
        val a = testUrl(shortURL = "https://short.url/a")
        val b = testUrl(shortURL = "https://short.url/b")
        val c = testUrl(shortURL = "https://short.url/c")
        val numbers = LinkStatistics(fetchedAt = TEST_NOW, total = 1)

        should("invoke(url) deletes the url once the injected dispatcher runs") {
            val repository = FakeURLRepository(listOf(a, b))
            val store = FakeStatisticsStore().apply { listOf(a, b, c).forEach { statistics[it.shortURL] = numbers } }
            val dispatcher = StandardTestDispatcher()
            val deleteURL = DeleteURLUseCase(repository, statisticsRepository(store = store), dispatcher)

            coroutineScope {
                launch(UnconfinedTestDispatcher(dispatcher.scheduler)) { deleteURL(a) }
                repository.urls shouldBe listOf(a, b)

                dispatcher.scheduler.advanceUntilIdle()

                repository.urls shouldBe listOf(b)
                store.statistics.keys shouldBe setOf(b.shortURL, c.shortURL)
            }
        }

        should("invoke(urls) deletes every url once the injected dispatcher runs") {
            val repository = FakeURLRepository(listOf(a, b, c))
            val store = FakeStatisticsStore().apply { listOf(a, b, c).forEach { statistics[it.shortURL] = numbers } }
            val dispatcher = StandardTestDispatcher()
            val deleteURL = DeleteURLUseCase(repository, statisticsRepository(store = store), dispatcher)

            coroutineScope {
                launch(UnconfinedTestDispatcher(dispatcher.scheduler)) { deleteURL(listOf(a, c)) }
                repository.urls shouldBe listOf(a, b, c)

                dispatcher.scheduler.advanceUntilIdle()

                repository.urls shouldBe listOf(b)
                store.statistics.keys shouldBe setOf(b.shortURL)
            }
        }
    },
)
