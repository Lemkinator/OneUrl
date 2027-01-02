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

package de.lemke.oneurl.ui.statistics

import androidx.lifecycle.SavedStateHandle
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.FakeStatisticsStore
import de.lemke.oneurl.data.FakeURLRepository
import de.lemke.oneurl.data.StatisticsRepository
import de.lemke.oneurl.domain.DeleteURLUseCase
import de.lemke.oneurl.domain.GetURLUseCase
import de.lemke.oneurl.domain.MovableClock
import de.lemke.oneurl.domain.ObserveStatisticsUseCase
import de.lemke.oneurl.domain.RefreshStatisticsUseCase
import de.lemke.oneurl.domain.TEST_NOW
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.StatisticsError
import de.lemke.oneurl.domain.model.StatisticsRange
import de.lemke.oneurl.domain.model.StatisticsResult
import de.lemke.oneurl.domain.statisticsRepository
import de.lemke.oneurl.domain.testUrl
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
class StatisticsViewModelTest : ShouldSpec(
    {
        val url = testUrl(shortURL = "https://spoo.me/a", provider = Spoome.Default)
        val numbers = LinkStatistics(fetchedAt = TEST_NOW, total = 5)
        lateinit var client: FakeShortURLClient
        lateinit var store: FakeStatisticsStore
        lateinit var clock: MovableClock
        lateinit var savedState: SavedStateHandle
        lateinit var urlRepository: FakeURLRepository
        lateinit var statistics: StatisticsRepository

        fun newViewModel() =
            StatisticsViewModel(
                savedState,
                GetURLUseCase(urlRepository, UnconfinedTestDispatcher()),
                ObserveStatisticsUseCase(statistics),
                RefreshStatisticsUseCase(statistics),
            )

        beforeEach {
            client = FakeShortURLClient().apply { statisticsResults[url.shortURL] = StatisticsResult.Success(numbers) }
            store = FakeStatisticsStore()
            clock = MovableClock()
            savedState = SavedStateHandle(mapOf(KEY_SHORT_URL to url.shortURL))
            urlRepository = FakeURLRepository(listOf(url))
            statistics = statisticsRepository(client, store, clock = clock)
        }

        should("load the numbers of its link") {
            newViewModel().state.value shouldBe StatisticsUiState(url = url, statistics = numbers)
        }

        should("show stored numbers while new ones load") {
            store.statistics[url.shortURL] = numbers.copy(fetchedAt = TEST_NOW - Duration.ofDays(1))
            client.gate = CompletableDeferred()

            val state = newViewModel().state.value

            state.statistics shouldBe store.statistics[url.shortURL]
            state.isLoading shouldBe true
        }

        should("report a link that is gone") {
            savedState = SavedStateHandle()
            val viewModel = newViewModel()

            viewModel.refresh()

            viewModel.state.value shouldBe StatisticsUiState(isMissing = true)
            client.statisticsRequests shouldBe emptyList()
        }

        should("ask at once on refresh, and only for old numbers when it shows again") {
            val viewModel = newViewModel()

            viewModel.onShown()
            client.statisticsRequests.size shouldBe 1

            client.statisticsResults.clear()
            viewModel.refresh()
            client.statisticsRequests.size shouldBe 2
            viewModel.state.value shouldBe StatisticsUiState(url = url, statistics = numbers, error = StatisticsError.NoAnswer)
        }

        should("ask for new numbers when it shows again and the old ones have aged") {
            val viewModel = newViewModel()
            clock.advance(Duration.ofMinutes(15))

            viewModel.onShown()

            client.statisticsRequests shouldBe listOf(url, url)
        }

        should("ask for no numbers of a link that was deleted meanwhile") {
            val viewModel = newViewModel()
            DeleteURLUseCase(urlRepository, statistics, UnconfinedTestDispatcher())(url)
            clock.advance(Duration.ofMinutes(15))

            viewModel.onShown()
            viewModel.refresh()

            client.statisticsRequests shouldBe listOf(url)
            store.statistics shouldBe emptyMap()
        }

        should("share one running request and keep the numbers meanwhile") {
            val viewModel = newViewModel()
            client.gate = CompletableDeferred()

            viewModel.refresh()
            viewModel.refresh()

            viewModel.state.value shouldBe StatisticsUiState(url = url, statistics = numbers, isLoading = true)
            client.statisticsRequests shouldBe listOf(url, url)
        }

        should("keep the range over a process death") {
            newViewModel().selectRange(StatisticsRange.Quarter)

            newViewModel().state.value.range shouldBe StatisticsRange.Quarter
        }

        should("toggle a tapped period and drop it with a new range") {
            val viewModel = newViewModel()

            viewModel.togglePeriod(3)
            viewModel.state.value.selectedPeriod shouldBe 3
            viewModel.togglePeriod(4)
            viewModel.state.value.selectedPeriod shouldBe 4
            viewModel.togglePeriod(4)
            viewModel.state.value.selectedPeriod shouldBe null

            viewModel.togglePeriod(3)
            viewModel.selectRange(StatisticsRange.Week)
            viewModel.state.value.selectedPeriod shouldBe null
        }

        should("drop a tapped period with new numbers, but not with a failed refresh") {
            val viewModel = newViewModel()
            viewModel.togglePeriod(3)

            client.statisticsResults.clear()
            viewModel.refresh()
            viewModel.state.value.selectedPeriod shouldBe 3

            client.statisticsResults[url.shortURL] = StatisticsResult.Success(numbers.copy(total = 6))
            viewModel.refresh()
            viewModel.state.value.selectedPeriod shouldBe null
        }
    },
)
