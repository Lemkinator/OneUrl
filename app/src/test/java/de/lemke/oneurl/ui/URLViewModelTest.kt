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
import de.lemke.oneurl.data.FakeURLRepository
import de.lemke.oneurl.domain.DeleteURLUseCase
import de.lemke.oneurl.domain.GetURLUseCase
import de.lemke.oneurl.domain.SetFavoriteUseCase
import de.lemke.oneurl.domain.model.Murl
import de.lemke.oneurl.domain.statisticsRepository
import de.lemke.oneurl.domain.testUrl
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
class URLViewModelTest : ShouldSpec(
    {
        val url = testUrl(shortURL = "https://murl.com/x", provider = Murl)
        lateinit var repository: FakeURLRepository
        lateinit var messages: ListMessages

        fun newViewModel(shortURL: String? = url.shortURL) =
            URLViewModel(
                if (shortURL == null) SavedStateHandle() else SavedStateHandle(mapOf(ShortURLQRCodeViewModel.KEY_SHORT_URL to shortURL)),
                GetURLUseCase(repository, UnconfinedTestDispatcher()),
                SetFavoriteUseCase(repository, UnconfinedTestDispatcher()),
                DeleteURLUseCase(repository, statisticsRepository(), UnconfinedTestDispatcher()),
                messages,
            )

        beforeEach {
            repository = FakeURLRepository(listOf(url))
            messages = ListMessages()
        }

        should("init loads the URL") {
            newViewModel().state.value shouldBe UrlDetailUiState(url)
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
