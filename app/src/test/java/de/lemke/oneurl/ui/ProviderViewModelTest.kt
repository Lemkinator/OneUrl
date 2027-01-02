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
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.ObserveServicesWithKeyUseCase
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.ShortURLProviderCompanion
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.domain.model.VgdIsgd
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
class ProviderViewModelTest : ShouldSpec(
    {
        lateinit var settingsScope: CoroutineScope
        lateinit var userSettings: UserSettings
        lateinit var apiKeys: FakeApiKeyStore

        fun handleOf(mode: ProviderScreenMode) = SavedStateHandle(mapOf(ProviderActivity.KEY_MODE to mode.name))

        fun newViewModel(
            savedStateHandle: SavedStateHandle = handleOf(ProviderScreenMode.Info),
            providers: List<ShorteningProvider> = ShortURLProviderCompanion.enabled,
        ) = ProviderViewModel(savedStateHandle, userSettings, providers, ObserveServicesWithKeyUseCase(apiKeys))

        beforeEach {
            settingsScope = CoroutineScope(Job() + UnconfinedTestDispatcher())
            userSettings = UserSettings(FakeSharedPreferences(), settingsScope)
            apiKeys = FakeApiKeyStore()
        }

        afterEach {
            settingsScope.cancel()
        }

        should("init reads the mode from saved state") {
            newViewModel(handleOf(ProviderScreenMode.Select)).state.value.mode shouldBe ProviderScreenMode.Select
            newViewModel(handleOf(ProviderScreenMode.Info)).state.value.mode shouldBe ProviderScreenMode.Info
        }

        should("init without a mode fails") {
            shouldThrow<IllegalStateException> { newViewModel(SavedStateHandle()) }
                .message shouldBe "ProviderActivity needs a mode"
        }

        should("init with an unknown mode name fails") {
            shouldThrow<IllegalStateException> { newViewModel(SavedStateHandle(mapOf(ProviderActivity.KEY_MODE to "Browse"))) }
                .message shouldBe "ProviderActivity needs a mode"
        }

        should("init reflects the currently selected provider") {
            val provider = ShortURLProviderCompanion.enabled.first { it != ShortURLProviderCompanion.default }
            userSettings.selectedShortURLProvider = provider

            newViewModel().state.value.currentSelected shouldBe provider
        }

        should("entries mark the current provider in select mode only") {
            userSettings.selectedShortURLProvider = Dagd

            newViewModel(handleOf(ProviderScreenMode.Select))
                .state.value
                .services()
                .filter { it.selected == true }
                .map { it.provider } shouldBe listOf(Dagd)
            newViewModel(handleOf(ProviderScreenMode.Info))
                .state.value
                .services()
                .all { it.selected == null } shouldBe true
        }

        should("entries list every provider below the title of its group") {
            newViewModel(providers = listOf(Tly.Default, Dagd, Tly.Ibitly, VgdIsgd.Isgd))
                .state.value.entries
                .map { it.id } shouldBe
                listOf("group Open", "da.gd", "is.gd", "group Keyed", "t.ly", "t.ly (ibit.ly)")
        }

        should("entries hold no group without a provider") {
            newViewModel(providers = listOf(Dagd))
                .state.value.entries
                .map { it.id } shouldBe listOf("group Open", "da.gd")
        }

        should("entries stay empty until the stored keys are read") {
            apiKeys.gate = CompletableDeferred()
            val viewModel = newViewModel()
            viewModel.state.value.entries shouldBe emptyList()

            apiKeys.gate?.complete(Unit)

            viewModel.state.value
                .services()
                .map { it.provider }
                .toSet() shouldBe ShortURLProviderCompanion.enabled.toSet()
        }

        should("init in select mode scrolls to the selected provider") {
            userSettings.selectedShortURLProvider = Dagd

            newViewModel(handleOf(ProviderScreenMode.Select)).state.value.scrollToPosition shouldBe 3
        }

        should("init in select mode scrolls to the group title for the first provider of a group") {
            userSettings.selectedShortURLProvider = Tly.Default

            newViewModel(handleOf(ProviderScreenMode.Select), listOf(Dagd, Tly.Default)).state.value.scrollToPosition shouldBe 2
        }

        should("init in info mode holds no scroll target") {
            userSettings.selectedShortURLProvider = ShortURLProviderCompanion.enabled.last()

            val viewModel = newViewModel()

            viewModel.state.value.scrollToPosition shouldBe null
        }

        should("init holds no scroll target when the selected provider is not in the enabled list") {
            userSettings.selectedShortURLProvider = Dagd

            val viewModel =
                newViewModel(handleOf(ProviderScreenMode.Select), listOf(VgdIsgd.Isgd, VgdIsgd.Vgd))

            viewModel.state.value.scrollToPosition shouldBe null
        }

        should("onScrolledToSelected clears the scroll target") {
            userSettings.selectedShortURLProvider = Dagd
            val viewModel = newViewModel(handleOf(ProviderScreenMode.Select))
            viewModel.state.value.scrollToPosition shouldBe 3

            viewModel.onScrolledToSelected()

            viewModel.state.value.scrollToPosition shouldBe null
        }

        should("navigation starts as None") {
            newViewModel().navigation.value shouldBe ProviderNavigation.None
        }

        should("onProviderClick in select mode selects the provider and holds Finish") {
            val provider = ShortURLProviderCompanion.enabled.first { it != ShortURLProviderCompanion.default }
            val viewModel = newViewModel(handleOf(ProviderScreenMode.Select))

            viewModel.onProviderClick(provider)

            viewModel.navigation.value shouldBe ProviderNavigation.Finish
            userSettings.selectedShortURLProvider shouldBe provider
        }

        should("onProviderClick in info mode leaves selection unchanged and holds ShowInfo") {
            val previouslySelected = ShortURLProviderCompanion.default
            val provider = ShortURLProviderCompanion.enabled.first { it != ShortURLProviderCompanion.default }
            val viewModel = newViewModel()

            viewModel.onProviderClick(provider)

            viewModel.navigation.value shouldBe ProviderNavigation.ShowInfo(provider)
            userSettings.selectedShortURLProvider shouldBe previouslySelected
        }

        should("onProviderInfoClick always holds ShowInfo in either mode") {
            val provider = ShortURLProviderCompanion.enabled.first { it != ShortURLProviderCompanion.default }
            val viewModel = newViewModel(handleOf(ProviderScreenMode.Select))

            viewModel.onProviderInfoClick(provider)

            viewModel.navigation.value shouldBe ProviderNavigation.ShowInfo(provider)
        }

        should("onNavigationHandled returns to None") {
            val provider = ShortURLProviderCompanion.enabled.first()
            val viewModel = newViewModel()
            viewModel.onProviderInfoClick(provider)

            viewModel.onNavigationHandled(ProviderNavigation.ShowInfo(provider))

            viewModel.navigation.value shouldBe ProviderNavigation.None
        }

        should("onNavigationHandled keeps a request other than the handled one") {
            val provider = ShortURLProviderCompanion.enabled.first()
            val viewModel = newViewModel()
            viewModel.onProviderInfoClick(provider)

            viewModel.onNavigationHandled(ProviderNavigation.Finish)

            viewModel.navigation.value shouldBe ProviderNavigation.ShowInfo(provider)
        }

        should("a provider without its key leads to the key page in both modes and stays unselected") {
            ProviderScreenMode.entries.forEach { mode ->
                val viewModel = newViewModel(handleOf(mode))

                viewModel.onProviderClick(Tly.Ibitly)

                viewModel.navigation.value shouldBe ProviderNavigation.ShowKeyPage(KeyService.Tly)
                userSettings.selectedShortURLProvider shouldBe ShortURLProviderCompanion.default
            }
        }

        should("a tapped provider becomes the selection once its key is saved, also after a process death") {
            val handle = handleOf(ProviderScreenMode.Select)
            newViewModel(handle).onProviderClick(Tly.Ibitly)
            val restored = newViewModel(handle)

            apiKeys.set(KeyService.Tly, ApiKey.ofOrNull("abc123"))

            userSettings.selectedShortURLProvider shouldBe Tly.Ibitly
            restored.state.value.currentSelected shouldBe Tly.Ibitly
            restored.navigation.value shouldBe ProviderNavigation.None
        }

        should("a key saved in info mode changes no selection") {
            val viewModel = newViewModel()
            viewModel.onProviderClick(Tly.Ibitly)

            apiKeys.set(KeyService.Tly, ApiKey.ofOrNull("abc123"))

            userSettings.selectedShortURLProvider shouldBe ShortURLProviderCompanion.default
        }

        should("a provider with a key service leads to the key page while the stored keys are not read") {
            apiKeys.gate = CompletableDeferred()
            val viewModel = newViewModel()

            viewModel.onProviderClick(Tly.Default)

            viewModel.navigation.value shouldBe ProviderNavigation.ShowKeyPage(KeyService.Tly)
        }

        should("another choice ends the wait for a key") {
            val viewModel = newViewModel(handleOf(ProviderScreenMode.Select))
            viewModel.onProviderClick(Tly.Ibitly)
            viewModel.onProviderClick(Dagd)

            apiKeys.set(KeyService.Tly, ApiKey.ofOrNull("abc123"))

            userSettings.selectedShortURLProvider shouldBe Dagd
        }

        should("a provider with its key is selected like any other") {
            apiKeys.apiKey = ApiKey.ofOrNull("abc123")
            val viewModel = newViewModel(handleOf(ProviderScreenMode.Select))

            viewModel.onProviderClick(Tly.Default)

            viewModel.navigation.value shouldBe ProviderNavigation.Finish
            userSettings.selectedShortURLProvider shouldBe Tly.Default
        }

        should("key pane opens for a selected provider without its key, in select mode only") {
            userSettings.selectedShortURLProvider = Tly.Default

            newViewModel(handleOf(ProviderScreenMode.Select)).state.value.keyPane shouldBe KeyService.Tly
            newViewModel(handleOf(ProviderScreenMode.Info)).state.value.keyPane shouldBe null
        }

        should("onKeyPaneOpened keeps the key page beside the list after its key is saved") {
            val viewModel = newViewModel(handleOf(ProviderScreenMode.Select))
            viewModel.state.value.keyPane shouldBe null

            viewModel.onKeyPaneOpened(KeyService.Tly)
            apiKeys.set(KeyService.Tly, ApiKey.ofOrNull("abc123"))

            viewModel.state.value.keyPane shouldBe KeyService.Tly
        }

        should("the key page beside the list survives a process death") {
            val opened = ProviderScreenMode.entries.map(::handleOf)
            opened.forEach { newViewModel(it).onKeyPaneOpened(KeyService.Tly) }
            userSettings.selectedShortURLProvider = Tly.Default
            val openedBySelection = handleOf(ProviderScreenMode.Select)
            newViewModel(openedBySelection)
            userSettings.selectedShortURLProvider = Dagd

            (opened + openedBySelection).forEach { handle ->
                newViewModel(handle).state.value.keyPane shouldBe KeyService.Tly
            }
        }
    },
)

private fun ProviderUiState.services(): List<ProviderEntry.Service> = entries.filterIsInstance<ProviderEntry.Service>()
