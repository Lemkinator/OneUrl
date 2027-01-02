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

package de.lemke.oneurl.ui

import androidx.lifecycle.SavedStateHandle
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.FakeStatisticsStore
import de.lemke.oneurl.data.FakeURLRepository
import de.lemke.oneurl.domain.DeleteURLUseCase
import de.lemke.oneurl.domain.GetURLUseCase
import de.lemke.oneurl.domain.MovableClock
import de.lemke.oneurl.domain.ObserveStatisticsUseCase
import de.lemke.oneurl.domain.RefreshStatisticsUseCase
import de.lemke.oneurl.domain.SetFavoriteUseCase
import de.lemke.oneurl.domain.TEST_NOW
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.Murl
import de.lemke.oneurl.domain.model.StatisticsResult
import de.lemke.oneurl.domain.statisticsRepository
import de.lemke.oneurl.domain.testUrl
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
class URLViewModelTest : ShouldSpec(
    {
        val url = testUrl(shortURL = "https://murl.com/x", provider = Murl)
        lateinit var repository: FakeURLRepository
        lateinit var shortURLClient: FakeShortURLClient
        lateinit var messages: ListMessages

        lateinit var store: FakeStatisticsStore
        lateinit var clock: MovableClock

        fun visits(count: Int) = LinkStatistics(fetchedAt = TEST_NOW, total = count.toLong())

        fun newViewModel(shortURL: String? = url.shortURL): URLViewModel {
            val statisticsRepository = statisticsRepository(shortURLClient, store, clock = clock)
            return URLViewModel(
                if (shortURL == null) SavedStateHandle() else SavedStateHandle(mapOf(ShortURLQRCodeViewModel.KEY_SHORT_URL to shortURL)),
                GetURLUseCase(repository, UnconfinedTestDispatcher()),
                SetFavoriteUseCase(repository, UnconfinedTestDispatcher()),
                DeleteURLUseCase(repository, statisticsRepository, UnconfinedTestDispatcher()),
                ObserveStatisticsUseCase(statisticsRepository),
                RefreshStatisticsUseCase(statisticsRepository),
                messages,
            )
        }

        beforeEach {
            repository = FakeURLRepository(listOf(url))
            messages = ListMessages()
            shortURLClient = FakeShortURLClient().apply { statisticsResults[url.shortURL] = StatisticsResult.Success(visits(42)) }
            store = FakeStatisticsStore()
            clock = MovableClock()
        }

        should("init loads the URL and refreshes the visit count") {
            val viewModel = newViewModel()

            viewModel.state.value.url shouldBe url
            viewModel.state.value.visitCount shouldBe 42L
            viewModel.state.value.isRefreshingVisits
                .shouldBeFalse()
        }

        should("init holds the NotFound exit and leaves url null when the URL does not exist") {
            val viewModel = newViewModel(shortURL = "https://short.url/missing")

            viewModel.exit.value shouldBe UrlDetailExit.NotFound
            viewModel.state.value.url shouldBe null
        }

        should("init holds no exit when the URL exists") {
            newViewModel().exit.value shouldBe UrlDetailExit.None
        }

        should("onExitHandled returns the exit to None") {
            val viewModel = newViewModel(shortURL = "https://short.url/missing")

            viewModel.onExitHandled(UrlDetailExit.NotFound)

            viewModel.exit.value shouldBe UrlDetailExit.None
        }

        should("onExitHandled keeps a different exit") {
            val viewModel = newViewModel(shortURL = "https://short.url/missing")

            viewModel.onExitHandled(UrlDetailExit.Deleted)

            viewModel.exit.value shouldBe UrlDetailExit.NotFound
        }

        should("init falls back to an empty shortURL when no saved-state key is present") {
            val blank = testUrl(shortURL = "")
            repository = FakeURLRepository(listOf(blank))

            newViewModel(shortURL = null).state.value.url shouldBe blank
        }

        should("toggleFavorite flips the loaded url's favorite flag and persists it") {
            val viewModel = newViewModel()

            viewModel.toggleFavorite()

            viewModel.state.value.url
                ?.favorite shouldBe true
            repository.urls shouldBe listOf(url.copy(favorite = true))
        }

        should("toggleFavorite keeps a change stored after the url was loaded") {
            val viewModel = newViewModel()
            repository.updateURL(url.copy(title = "New title"))

            viewModel.toggleFavorite()

            repository.urls shouldBe listOf(url.copy(title = "New title", favorite = true))
        }

        should("toggleFavorite is a no-op when no url is loaded") {
            val viewModel = newViewModel(shortURL = "https://short.url/missing")

            viewModel.toggleFavorite()

            repository.urls shouldBe listOf(url)
        }

        should("refreshVisitCount is a no-op when no url is loaded") {
            val viewModel = newViewModel(shortURL = "https://short.url/missing")

            viewModel.refreshVisitCount()

            shortURLClient.statisticsRequests shouldBe emptyList()
        }

        should("refreshVisitCount called again after init shows the new visit count") {
            val viewModel = newViewModel()
            shortURLClient.statisticsResults[url.shortURL] = StatisticsResult.Success(visits(43))

            viewModel.refreshVisitCount()

            viewModel.state.value.visitCount shouldBe 43L
        }

        should("refreshVisitCount keeps the visit count after a failure") {
            val viewModel = newViewModel()
            shortURLClient.statisticsResults.clear()

            viewModel.refreshVisitCount()

            viewModel.state.value shouldBe UrlDetailUiState(url, visitCount = 42)
        }

        should("refreshVisitCount shows that the request runs") {
            val viewModel = newViewModel()
            shortURLClient.gate = CompletableDeferred()

            viewModel.refreshVisitCount()
            viewModel.refreshVisitCount()

            viewModel.state.value.isRefreshingVisits
                .shouldBeTrue()
            viewModel.state.value.visitCount shouldBe 42L
            shortURLClient.statisticsRequests shouldBe listOf(url, url)
        }

        should("init shows the stored visit count and asks for no new one while it is fresh") {
            store.statistics[url.shortURL] = visits(7)
            val viewModel = newViewModel()

            viewModel.onShown()

            viewModel.state.value.visitCount shouldBe 7L
            shortURLClient.statisticsRequests shouldBe emptyList()
        }

        should("onShown replaces a visit count that is old by then") {
            val viewModel = newViewModel()
            clock.advance(Duration.ofMinutes(15))

            viewModel.onShown()

            shortURLClient.statisticsRequests shouldBe listOf(url, url)
        }

        should("delete removes the loaded url and holds the Deleted exit") {
            val viewModel = newViewModel()

            viewModel.delete()

            viewModel.exit.value shouldBe UrlDetailExit.Deleted
            repository.urls shouldBe emptyList()
            val message = messages.message.value.shouldBeInstanceOf<ListMessage.LinksDeleted>()
            repository.restoreURLs(message.deleted)
            repository.urls shouldBe listOf(url)
        }

        should("delete reports nothing when another screen has deleted the url already") {
            val viewModel = newViewModel()
            repository.deleteURLs(listOf(url))

            viewModel.delete()

            viewModel.exit.value shouldBe UrlDetailExit.Deleted
            messages.message.value shouldBe ListMessage.None
        }

        should("delete is a no-op when no url is loaded") {
            val viewModel = newViewModel(shortURL = "https://short.url/missing")

            viewModel.delete()

            repository.urls shouldBe listOf(url)
            viewModel.exit.value shouldBe UrlDetailExit.NotFound
        }
    },
)
