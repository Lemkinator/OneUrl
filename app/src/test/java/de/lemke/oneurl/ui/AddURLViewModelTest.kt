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
import de.lemke.commonutils.data.FakeSharedPreferences
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.FakePageTitleFetcher
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.FakeShortURLClient.Create
import de.lemke.oneurl.data.FakeURLRepository
import de.lemke.oneurl.data.FakeUrlhausClient
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.AddURLUseCase
import de.lemke.oneurl.domain.CheckURLSafetyUseCase
import de.lemke.oneurl.domain.GetURLTitleUseCase
import de.lemke.oneurl.domain.GetURLUseCase
import de.lemke.oneurl.domain.ObserveServicesWithKeyUseCase
import de.lemke.oneurl.domain.ProcessLongURLUseCase
import de.lemke.oneurl.domain.ShortenURLUseCase
import de.lemke.oneurl.domain.generateURL.GenerateURLUseCase
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.CleaningFeature
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.Kurzelinks
import de.lemke.oneurl.domain.model.ShortURLProviderCompanion
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.domain.model.UrlhausResult
import de.lemke.oneurl.domain.model.VgdIsgd
import de.lemke.oneurl.domain.model.Zwsim
import de.lemke.oneurl.domain.testUrl
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher

private const val TRACKED = "https://example.com/a?utm_source=x&id=5"
private const val CLEAN = "https://example.com/a?id=5"

@OptIn(ExperimentalCoroutinesApi::class)
class AddURLViewModelTest : ShouldSpec(
    {
        val provider = ShortURLProviderCompanion.default
        lateinit var settingsScope: CoroutineScope
        lateinit var userSettings: UserSettings
        lateinit var repository: FakeURLRepository
        lateinit var networkMonitor: FakeNetworkMonitor
        lateinit var urlhausClient: FakeUrlhausClient
        lateinit var pageTitleFetcher: FakePageTitleFetcher
        lateinit var shortURLClient: FakeShortURLClient
        lateinit var messages: ListMessages
        lateinit var apiKeys: FakeApiKeyStore

        fun newViewModel(savedStateHandle: SavedStateHandle = SavedStateHandle()) =
            AddURLViewModel(
                savedStateHandle,
                userSettings,
                ShortenURLUseCase(
                    GetURLUseCase(repository, UnconfinedTestDispatcher()),
                    GetURLTitleUseCase(pageTitleFetcher),
                    GenerateURLUseCase(
                        networkMonitor,
                        CheckURLSafetyUseCase(urlhausClient),
                        shortURLClient,
                        apiKeys,
                        UnconfinedTestDispatcher(),
                    ),
                    AddURLUseCase(repository, UnconfinedTestDispatcher()),
                ),
                ProcessLongURLUseCase(userSettings),
                messages,
                ObserveServicesWithKeyUseCase(apiKeys),
            )

        beforeEach {
            settingsScope = CoroutineScope(Job() + UnconfinedTestDispatcher())
            userSettings = UserSettings(FakeSharedPreferences(), settingsScope)
            repository = FakeURLRepository()
            networkMonitor = FakeNetworkMonitor()
            messages = ListMessages()
            urlhausClient = FakeUrlhausClient()
            pageTitleFetcher = FakePageTitleFetcher().apply { titles["https://example.com"] = "title" }
            apiKeys = FakeApiKeyStore()
            shortURLClient = FakeShortURLClient().apply { results[provider] = GenerateURLResult.Success("https://short.url/abc") }
        }

        afterEach {
            settingsScope.cancel()
        }

        should("init state reflects userSettings when there is no intent URL") {
            userSettings.lastURL = "https://last.example.com"
            userSettings.lastAlias = "alias"
            userSettings.lastDescription = "a description"
            val other = ShortURLProviderCompanion.enabled.first { it != ShortURLProviderCompanion.default }
            userSettings.selectedShortURLProvider = other

            val viewModel = newViewModel()

            viewModel.state.value.initialURL shouldBe "https://last.example.com"
            viewModel.state.value.initialAlias shouldBe "alias"
            viewModel.state.value.initialDescription shouldBe "a description"
            viewModel.state.value.selectedProvider shouldBe other
        }

        should("init state uses the intent URL and overwrites lastURL when launched with one") {
            userSettings.lastURL = "https://previous.example.com"

            val viewModel = newViewModel(SavedStateHandle(mapOf("url" to "https://intent.example.com")))

            viewModel.state.value.initialURL shouldBe "https://intent.example.com"
            userSettings.lastURL shouldBe "https://intent.example.com"
        }

        should("a newly shared link starts without the alias and the description of the last one") {
            userSettings.lastURL = "https://previous.example.com"
            userSettings.lastAlias = "previous-alias"
            userSettings.lastDescription = "previous description"

            val viewModel = newViewModel(SavedStateHandle(mapOf("url" to "https://intent.example.com")))

            viewModel.state.value.initialAlias shouldBe ""
            viewModel.state.value.initialDescription shouldBe ""
            userSettings.lastAlias shouldBe ""
            userSettings.lastDescription shouldBe ""
        }

        should("the same shared link keeps its alias and description") {
            userSettings.lastURL = "https://intent.example.com"
            userSettings.lastAlias = "alias"
            userSettings.lastDescription = "description"

            val viewModel = newViewModel(SavedStateHandle(mapOf("url" to "https://intent.example.com")))

            viewModel.state.value.initialAlias shouldBe "alias"
            viewModel.state.value.initialDescription shouldBe "description"
        }

        should("a success empties the page for the next link") {
            val viewModel = newViewModel()
            viewModel.onLongURLChanged("https://example.com")
            viewModel.onAliasChanged("alias")
            viewModel.onDescriptionChanged("description")

            viewModel.submit("https://example.com", "alias", "description")

            listOf(userSettings.lastURL, userSettings.lastAlias, userSettings.lastDescription) shouldBe listOf("", "", "")
        }

        should("a failure and a duplicate keep the entries") {
            val viewModel = newViewModel()
            viewModel.onLongURLChanged("https://example.com")
            viewModel.onAliasChanged("alias")
            viewModel.onDescriptionChanged("description")
            networkMonitor.online = false
            viewModel.submit("https://example.com", "alias", "description")
            userSettings.lastURL shouldBe "https://example.com"

            networkMonitor.online = true
            repository.addURL(testUrl(shortURL = "${provider.baseURL}/alias", provider = provider))
            viewModel.submit("https://example.com", "alias", "description")

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("${provider.baseURL}/alias")
            listOf(userSettings.lastURL, userSettings.lastAlias, userSettings.lastDescription) shouldBe
                listOf("https://example.com", "alias", "description")
        }

        should("isLinkEmpty follows the text") {
            val viewModel = newViewModel()
            viewModel.state.value.isLinkEmpty
                .shouldBeTrue()

            viewModel.onLongURLChanged("h")
            viewModel.state.value.isLinkEmpty
                .shouldBeFalse()
        }

        should("submit puts an alias the provider refuses under its field") {
            val viewModel = newViewModel()
            mapOf(
                GenerateURLError.AliasAlreadyExists to AliasInputError.Taken,
                GenerateURLError.InvalidAlias to AliasInputError.NotAccepted(provider.name),
            ).forEach { (error, aliasError) ->
                shortURLClient.results[provider] = GenerateURLResult.Failure(error)

                viewModel.submit("https://example.com", "alias", "")

                viewModel.outcome.value shouldBe AddUrlOutcome.InputRejected
                viewModel.state.value.aliasError shouldBe aliasError
                viewModel.state.value.linkError shouldBe null
                viewModel.state.value.isLoading
                    .shouldBeFalse()
            }
            repository.urls shouldBe emptyList()
        }

        should("submit puts a link that is too long for the provider under its field") {
            userSettings.selectedShortURLProvider = Zwsim
            val viewModel = newViewModel()

            viewModel.submit("https://example.com/" + "a".repeat(481), "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.InputRejected
            viewModel.state.value.linkError shouldBe LinkInputError.TooLong("zws.im", 500)
            shortURLClient.created shouldBe emptyList()
        }

        should("selectedProvider updates reactively when selectedShortURLProvider changes") {
            val viewModel = newViewModel()
            val newProvider = ShortURLProviderCompanion.enabled.first { it != ShortURLProviderCompanion.default }

            userSettings.selectedShortURLProvider = newProvider

            viewModel.state.value.selectedProvider shouldBe newProvider
        }

        should("another provider takes the reason away that names the last one") {
            userSettings.selectedShortURLProvider = Zwsim
            val viewModel = newViewModel()
            viewModel.submit("https://example.com/" + "a".repeat(481), "", "")

            userSettings.selectedShortURLProvider = VgdIsgd.Isgd

            viewModel.state.value.linkError shouldBe null
        }

        should("another provider keeps the reason that holds for every provider") {
            val viewModel = newViewModel()
            viewModel.submit("hallo welt", "", "")

            userSettings.selectedShortURLProvider = Zwsim

            viewModel.state.value.linkError shouldBe LinkInputError.NoLink
        }

        should("onLongURLChanged writes lastURL") {
            val viewModel = newViewModel()
            viewModel.onLongURLChanged("https://new.example.com")
            userSettings.lastURL shouldBe "https://new.example.com"
        }

        should("onAliasChanged writes lastAlias") {
            val viewModel = newViewModel()
            viewModel.onAliasChanged("new-alias")
            userSettings.lastAlias shouldBe "new-alias"
        }

        should("onDescriptionChanged writes lastDescription") {
            val viewModel = newViewModel()
            viewModel.onDescriptionChanged("new description")
            userSettings.lastDescription shouldBe "new description"
        }

        should("submit is a no-op while already loading") {
            shortURLClient.gate = CompletableDeferred()
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")
            viewModel.state.value.isLoading
                .shouldBeTrue()
            viewModel.submit("https://example.com", "", "")

            shortURLClient.created shouldBe listOf(Create(provider, "https://example.com", ""))
            viewModel.state.value.loadingMessageRes shouldBe R.string.generating_url
        }

        should("submit holds AlreadyShortened with blank alias when an existing URL is found") {
            val existing = testUrl(shortURL = "${provider.baseURL}/existing", provider = provider)
            repository = FakeURLRepository(listOf(existing))
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened(existing.shortURL)
            shortURLClient.created shouldBe emptyList()
        }

        should("submit holds AlreadyShortened when the alias matches an existing entry's shortURL exactly") {
            val other = testUrl(shortURL = "${provider.baseURL}/other", provider = provider)
            val exact = testUrl(shortURL = "${provider.baseURL}/my_alias", provider = provider)
            repository = FakeURLRepository(listOf(other, exact))
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "my_alias", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened(exact.shortURL)
            shortURLClient.created shouldBe emptyList()
        }

        should("submit holds AlreadyShortened and keeps the row when the provider returns a stored short URL") {
            val stored =
                testUrl(shortURL = "https://is.gd/X", provider = VgdIsgd.Isgd, favorite = true).copy(longURL = "https://example.com/a/")
            repository = FakeURLRepository(listOf(stored))
            shortURLClient.results[VgdIsgd.Isgd] = GenerateURLResult.Success("https://is.gd/X")
            userSettings.selectedShortURLProvider = VgdIsgd.Isgd
            val viewModel = newViewModel()

            viewModel.submit("https://example.com/a", "", "Neu")

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("https://is.gd/X")
            repository.urls shouldBe listOf(stored)
            shortURLClient.created.size shouldBe 1
        }

        should("submit generates a URL when the alias does not match an existing entry") {
            val other = testUrl(shortURL = "${provider.baseURL}/other", provider = provider)
            repository = FakeURLRepository(listOf(other))
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "not_taken", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            pageTitleFetcher.requested shouldBe listOf("https://example.com")
            shortURLClient.created shouldBe listOf(Create(provider, "https://example.com", "not_taken"))
        }

        should("submit fetches the title, checks and generates the URL with the real long URL") {
            val viewModel = newViewModel()

            viewModel.submit("example.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            pageTitleFetcher.requested shouldBe listOf("https://example.com")
            urlhausClient.checked shouldBe listOf("https://example.com")
            shortURLClient.created shouldBe listOf(Create(provider, "https://example.com", ""))
        }

        should("submit trims the long URL before the provider adds https") {
            listOf(Dagd, Spoome.Default, Zwsim).forEach { httpsProvider ->
                listOf(" example.com", "example.com ", "  example.com\n").forEach { raw ->
                    repository = FakeURLRepository()
                    userSettings.selectedShortURLProvider = httpsProvider
                    shortURLClient.results[httpsProvider] = GenerateURLResult.Success("https://short.url/abc")
                    val viewModel = newViewModel()

                    viewModel.submit(raw, "", "")

                    viewModel.outcome.value shouldBe AddUrlOutcome.Saved
                    repository.urls.single().longURL shouldBe "https://example.com"
                }
            }
        }

        should("submit stores, checks and fetches the title of the real address") {
            val isgd = VgdIsgd.Isgd
            userSettings.selectedShortURLProvider = isgd
            shortURLClient.results[isgd] = GenerateURLResult.Success("https://is.gd/abc")
            pageTitleFetcher.titles["https://example.com/a?b=1&c=2"] = "real"
            val viewModel = newViewModel()

            viewModel.submit(" example.com/a?b=1&c=2 ", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            repository.urls.single().longURL shouldBe "https://example.com/a?b=1&c=2"
            repository.urls.single().title shouldBe "real"
            pageTitleFetcher.requested shouldBe listOf("https://example.com/a?b=1&c=2")
            urlhausClient.checked shouldBe listOf("https://example.com/a?b=1&c=2")
            shortURLClient.created shouldBe listOf(Create(isgd, "https://example.com/a?b=1&c=2", ""))
        }

        should("submit stores an upper-case scheme in lower case") {
            val viewModel = newViewModel()

            viewModel.submit("HTTPS://x.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            repository.urls.single().longURL shouldBe "https://x.com"
        }

        should("submit holds the reason for a text without a link and sends nothing") {
            val viewModel = newViewModel()

            listOf(
                "" to LinkInputError.Empty,
                "   " to LinkInputError.Empty,
                "hallo welt" to LinkInputError.NoLink,
                "https://" to LinkInputError.NoLink,
            ).forEach { (text, error) ->
                viewModel.submit(text, "", "")

                viewModel.state.value.linkError shouldBe error
            }
            viewModel.outcome.value shouldBe AddUrlOutcome.InputRejected
            viewModel.state.value.isLoading
                .shouldBeFalse()
            shortURLClient.created shouldBe emptyList()
            urlhausClient.checked shouldBe emptyList()
        }

        should("submit sends a link with a space behind the host") {
            val viewModel = newViewModel()

            viewModel.submit("example.com/a b", "", "")

            viewModel.state.value.linkError shouldBe null
            shortURLClient.created.single().longURL shouldBe "https://example.com/a b"
        }

        should("submit holds both reasons and sends nothing") {
            userSettings.selectedShortURLProvider = VgdIsgd.Isgd
            val viewModel = newViewModel()

            viewModel.submit("hallo welt", " ab ", "")

            viewModel.state.value.linkError shouldBe LinkInputError.NoLink
            viewModel.state.value.aliasError shouldBe AliasInputError.TooShort(5, "a-z, A-Z, 0-9, _")
            shortURLClient.created shouldBe emptyList()
        }

        should("a change of a text takes its own reason away, the same text keeps it") {
            userSettings.selectedShortURLProvider = VgdIsgd.Isgd
            val viewModel = newViewModel()
            viewModel.onLongURLChanged("hallo welt")
            viewModel.onAliasChanged("ab")
            viewModel.submit("hallo welt", "ab", "")

            viewModel.onLongURLChanged("hallo welt")
            viewModel.onAliasChanged("ab")
            viewModel.state.value.linkError shouldBe LinkInputError.NoLink
            viewModel.state.value.aliasError shouldBe AliasInputError.TooShort(5, "a-z, A-Z, 0-9, _")

            viewModel.onLongURLChanged("hallo")
            viewModel.state.value.linkError shouldBe null
            viewModel.state.value.aliasError shouldBe AliasInputError.TooShort(5, "a-z, A-Z, 0-9, _")

            viewModel.onAliasChanged("abc")
            viewModel.state.value.aliasError shouldBe null
        }

        should("submit trims the alias") {
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", " my_alias ", "")

            shortURLClient.created.single().alias shouldBe "my_alias"
        }

        should("submit adds https for a provider without a sanitizer of its own") {
            listOf(" example.com", "example.com ").forEach { raw ->
                repository = FakeURLRepository()
                userSettings.selectedShortURLProvider = Kurzelinks.Kurzelinksde
                shortURLClient.results[Kurzelinks.Kurzelinksde] = GenerateURLResult.Success("https://short.url/abc")
                val viewModel = newViewModel()

                viewModel.submit(raw, "", "")

                viewModel.outcome.value shouldBe AddUrlOutcome.Saved
                repository.urls.single().longURL shouldBe "https://example.com"
            }
        }

        should("submit finds the stored entry again with and without the scheme") {
            val isgd = VgdIsgd.Isgd
            userSettings.selectedShortURLProvider = isgd
            shortURLClient.results[isgd] = GenerateURLResult.Success("https://is.gd/abc")
            val first = newViewModel()
            first.submit("example.com/a?b=1&c=2", "", "")
            first.outcome.value shouldBe AddUrlOutcome.Saved

            listOf("example.com/a?b=1&c=2", "https://example.com/a?b=1&c=2").forEach { raw ->
                val again = newViewModel()

                again.submit(raw, "", "")

                again.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("https://is.gd/abc")
            }
            repository.urls.size shouldBe 1
            shortURLClient.created.size shouldBe 1
        }

        should("submit keeps the http scheme and the real ampersands of a Dagd URL") {
            userSettings.selectedShortURLProvider = Dagd
            shortURLClient.results[Dagd] = GenerateURLResult.Success("https://da.gd/abc")
            val viewModel = newViewModel()

            viewModel.submit("http://example.com/a?b=1&c=2", "", "")

            repository.urls.single().longURL shouldBe "http://example.com/a?b=1&c=2"
            shortURLClient.created shouldBe listOf(Create(Dagd, "http://example.com/a?b=1&c=2", ""))
        }

        should("submit holds Failed and stores nothing without internet") {
            networkMonitor.online = false
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Failed(provider.name, GenerateURLError.NoInternet)
            viewModel.state.value.isLoading
                .shouldBeFalse()
            repository.urls shouldBe emptyList()
        }

        should("submit holds Failed with the URLhaus details for a blacklisted URL") {
            urlhausClient.results["https://example.com"] = UrlhausResult.Blacklisted("listed", "urlhaus-link", null)
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")

            viewModel.outcome.value shouldBe
                AddUrlOutcome.Failed(provider.name, GenerateURLError.BlacklistedURL("listed", "urlhaus-link", null))
            shortURLClient.created shouldBe emptyList()
        }

        should("submit saves and holds Saved on Success when autoCopyOnCreate is false") {
            userSettings.autoCopyOnCreate = false
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "my description")

            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            val saved = repository.urls.single()
            saved.shortURL shouldBe "https://short.url/abc"
            saved.longURL shouldBe "https://example.com"
            saved.shortURLProvider shouldBe provider
            saved.title shouldBe "title"
            saved.description shouldBe "my description"
            saved.favorite.shouldBeFalse()
            messages.message.value shouldBe ListMessage.LinkCreated("https://short.url/abc", "title")
        }

        should("submit falls back to an empty title when the page has none") {
            pageTitleFetcher.titles.clear()
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            repository.urls.single().title shouldBe ""
        }

        should("submit ends on the last progress message of generateURL") {
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            viewModel.state.value.loadingMessageRes shouldBe R.string.generating_url
        }

        should("submit holds Copy on Success when autoCopyOnCreate is true") {
            userSettings.autoCopyOnCreate = true
            pageTitleFetcher.titles["https://example.com"] = "my title"
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Copy("https://short.url/abc", "my title")
            viewModel.state.value.isLoading
                .shouldBeFalse()
            messages.message.value shouldBe ListMessage.None
        }

        should("onLongURLChanged shows the cleaned link and keeps the typed text as lastURL") {
            val viewModel = newViewModel()

            viewModel.onLongURLChanged(TRACKED)

            viewModel.state.value.cleaned
                ?.result
                ?.value shouldBe CLEAN
            userSettings.lastURL shouldBe TRACKED
        }

        should("onLongURLChanged hides the row for a link without a change") {
            val viewModel = newViewModel()
            viewModel.onLongURLChanged(TRACKED)

            viewModel.onLongURLChanged(CLEAN)

            viewModel.state.value.cleaned shouldBe null
        }

        should("init shows the cleaned link of the intent URL") {
            val viewModel = newViewModel(SavedStateHandle(mapOf("url" to TRACKED)))

            viewModel.state.value.cleaned
                ?.result
                ?.value shouldBe CLEAN
        }

        should("init shows the cleaned link of the last URL") {
            userSettings.lastURL = TRACKED

            val viewModel = newViewModel()

            viewModel.state.value.cleaned
                ?.result
                ?.value shouldBe CLEAN
        }

        should("submit uses the cleaned link for title, URLhaus, provider and database") {
            val viewModel = newViewModel()

            viewModel.submit(TRACKED, "", "")

            pageTitleFetcher.requested shouldBe listOf(CLEAN)
            urlhausClient.checked shouldBe listOf(CLEAN)
            shortURLClient.created shouldBe listOf(Create(provider, CLEAN, ""))
            repository.urls.single().longURL shouldBe CLEAN
        }

        should("with the cleaning switches off there is no row and the typed link goes out") {
            userSettings.findLinkInText = false
            userSettings.unwrapRedirects = false
            userSettings.removeTracking = false
            val viewModel = newViewModel()

            viewModel.onLongURLChanged(TRACKED)
            viewModel.submit(TRACKED, "", "")

            viewModel.state.value.cleaned shouldBe null
            shortURLClient.created shouldBe listOf(Create(provider, TRACKED, ""))
            repository.urls.single().longURL shouldBe TRACKED
        }

        should("init shows the stored switches") {
            userSettings.unwrapRedirects = false
            userSettings.removeAffiliateCodes = true

            val viewModel = newViewModel()

            viewModel.state.value.cleaningFeatures shouldBe
                setOf(CleaningFeature.FindLinkInText, CleaningFeature.RemoveTracking, CleaningFeature.RemoveAffiliateCodes)
        }

        should("a switch turned off is saved and cleans the current text again") {
            val viewModel = newViewModel()
            viewModel.onLongURLChanged(TRACKED)

            viewModel.onCleaningSwitched(CleaningFeature.RemoveTracking, false)

            userSettings.removeTracking.shouldBeFalse()
            viewModel.state.value.cleaningFeatures shouldBe setOf(CleaningFeature.FindLinkInText, CleaningFeature.UnwrapRedirects)
            viewModel.state.value.cleaned shouldBe null
            userSettings.lastURL shouldBe TRACKED
        }

        should("a switch turned on cleans the text of the intent") {
            userSettings.removeTracking = false
            val viewModel = newViewModel(SavedStateHandle(mapOf("url" to TRACKED)))

            viewModel.onCleaningSwitched(CleaningFeature.RemoveTracking, true)

            userSettings.removeTracking.shouldBeTrue()
            viewModel.state.value.cleaned
                ?.result
                ?.value shouldBe CLEAN
        }

        should("a switch keeps the output hidden for an empty and for an invalid text") {
            val viewModel = newViewModel()

            viewModel.onCleaningSwitched(CleaningFeature.RemoveTracking, false)
            viewModel.state.value.cleaned shouldBe null

            viewModel.onLongURLChanged("not a link")
            viewModel.onCleaningSwitched(CleaningFeature.RemoveTracking, true)

            viewModel.state.value.cleaned shouldBe null
            viewModel.state.value.cleaningFeatures shouldBe
                setOf(CleaningFeature.FindLinkInText, CleaningFeature.UnwrapRedirects, CleaningFeature.RemoveTracking)
        }

        should("a switch changed elsewhere reaches the screen") {
            val viewModel = newViewModel()
            viewModel.onLongURLChanged(TRACKED)

            userSettings.removeTracking = false

            viewModel.state.value.cleaningFeatures shouldBe setOf(CleaningFeature.FindLinkInText, CleaningFeature.UnwrapRedirects)
            viewModel.state.value.cleaned shouldBe null
        }

        should("submit after a switch turned off sends the link the output shows") {
            val viewModel = newViewModel()
            val typed = "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa%3Futm_source%3Dx"
            viewModel.onLongURLChanged(typed)
            viewModel.onCleaningSwitched(CleaningFeature.RemoveTracking, false)

            viewModel.submit(typed, "", "")

            viewModel.state.value.cleaned
                ?.result
                ?.value shouldBe "https://example.com/a?utm_source=x"
            shortURLClient.created shouldBe listOf(Create(provider, "https://example.com/a?utm_source=x", ""))
            repository.urls.single().longURL shouldBe "https://example.com/a?utm_source=x"
        }

        should("submit checks the target of a redirect link with URLhaus") {
            urlhausClient.results["https://example.com/a"] = UrlhausResult.Blacklisted("listed", "urlhaus-link", null)
            val viewModel = newViewModel()

            viewModel.submit("https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa", "", "")

            viewModel.outcome.value shouldBe
                AddUrlOutcome.Failed(provider.name, GenerateURLError.BlacklistedURL("listed", "urlhaus-link", null))
            shortURLClient.created shouldBe emptyList()
        }

        should("submit finds the entry of a link that differs in its tracking only") {
            val viewModel = newViewModel()
            viewModel.submit("https://example.com/a?utm_source=x", "", "")

            viewModel.submit("https://example.com/a?utm_source=y", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("https://short.url/abc")
            shortURLClient.created.size shouldBe 1
        }

        should("outcome starts as None") {
            newViewModel().outcome.value shouldBe AddUrlOutcome.None
        }

        should("onOutcomeHandled returns to None and admits the next submit") {
            userSettings.autoCopyOnCreate = false
            val viewModel = newViewModel()
            viewModel.submit("https://example.com", "", "")
            viewModel.onOutcomeHandled(AddUrlOutcome.Saved)

            viewModel.outcome.value shouldBe AddUrlOutcome.None
            shortURLClient.results[provider] = GenerateURLResult.Success("https://short.url/def")
            viewModel.submit("https://example.org", "", "")
            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            shortURLClient.created shouldBe
                listOf(Create(provider, "https://example.com", ""), Create(provider, "https://example.org", ""))
        }

        should("onOutcomeHandled keeps an outcome other than the handled one") {
            networkMonitor.online = false
            val viewModel = newViewModel()
            viewModel.submit("https://example.com", "", "")
            viewModel.onOutcomeHandled(AddUrlOutcome.Saved)

            viewModel.outcome.value shouldBe AddUrlOutcome.Failed(provider.name, GenerateURLError.NoInternet)
        }

        should("state names the service whose key is missing until its key is stored") {
            userSettings.selectedShortURLProvider = Tly.Ibitly
            val viewModel = newViewModel()
            viewModel.state.value.missingKey shouldBe KeyService.Tly

            apiKeys.set(KeyService.Tly, ApiKey.ofOrNull("abc123"))

            viewModel.state.value.missingKey shouldBe null
        }

        should("state names no missing key for a service that needs none or before the keys are read") {
            newViewModel().state.value.missingKey shouldBe null

            apiKeys.gate = CompletableDeferred()
            userSettings.selectedShortURLProvider = Tly.Default
            newViewModel().state.value.missingKey shouldBe null
        }

        should("submit without a key answers from a stored entry") {
            userSettings.selectedShortURLProvider = Tly.Default
            repository.addURL(testUrl(shortURL = "https://t.ly/old", provider = Tly.Default))
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("https://t.ly/old")
        }

        should("submit without a key fails with KeyMissing and keeps the chosen service") {
            userSettings.selectedShortURLProvider = Tly.Default
            val viewModel = newViewModel()

            viewModel.submit("https://example.com", "", "")

            viewModel.outcome.value shouldBe AddUrlOutcome.Failed("t.ly", GenerateURLError.KeyMissing(KeyService.Tly))
            userSettings.selectedShortURLProvider shouldBe Tly.Default
            urlhausClient.checked shouldBe emptyList()
        }
    },
)
