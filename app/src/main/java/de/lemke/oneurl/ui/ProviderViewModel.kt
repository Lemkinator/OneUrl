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

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.lemke.oneurl.R
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.di.EnabledProviders
import de.lemke.oneurl.domain.ObserveServicesWithKeyUseCase
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.KeyedProvider
import de.lemke.oneurl.domain.model.OpenProvider
import de.lemke.oneurl.domain.model.ShortURLProvider
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.missingKey
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class ProviderViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val userSettings: UserSettings,
    @EnabledProviders private val enabledProviders: @JvmSuppressWildcards List<ShorteningProvider>,
    observeServicesWithKey: ObserveServicesWithKeyUseCase,
) : ViewModel() {
    val state: StateFlow<ProviderUiState>
        field = MutableStateFlow(initialState())

    val navigation: StateFlow<ProviderNavigation>
        field = MutableStateFlow<ProviderNavigation>(ProviderNavigation.None)

    init {
        viewModelScope.launch { observeServicesWithKey().collect(::onServicesWithKey) }
    }

    fun onProviderClick(provider: ShorteningProvider) {
        val serviceWithoutKey = state.value.serviceWithoutKey(provider)
        when {
            serviceWithoutKey != null -> {
                // The tap chose this provider; the choice takes effect once its key works.
                if (state.value.mode == ProviderScreenMode.Select) savedStateHandle[KEY_WAITS_FOR_KEY] = provider.name
                navigation.value = ProviderNavigation.ShowKeyPage(serviceWithoutKey)
            }

            state.value.mode == ProviderScreenMode.Select -> {
                savedStateHandle.remove<String>(KEY_WAITS_FOR_KEY)
                userSettings.selectedShortURLProvider = provider
                navigation.value = ProviderNavigation.Finish
            }

            else -> {
                navigation.value = ProviderNavigation.ShowInfo(provider)
            }
        }
    }

    fun onProviderInfoClick(provider: ShortURLProvider) {
        navigation.value = ProviderNavigation.ShowInfo(provider)
    }

    /** The screen is wide enough to show the key page of [service] beside the list. */
    fun onKeyPaneOpened(service: KeyService) {
        state.update { it.copy(keyPane = service) }
        saveKeyPane()
    }

    fun onScrolledToSelected() {
        state.update { it.copy(scrollToPosition = null) }
    }

    fun onNavigationHandled(request: ProviderNavigation.Request) {
        navigation.compareAndSet(request, ProviderNavigation.None)
    }

    private fun initialState(): ProviderUiState {
        val mode =
            checkNotNull(ProviderScreenMode.fromName(savedStateHandle.get<String>(ProviderActivity.KEY_MODE))) {
                "ProviderActivity needs a mode"
            }
        return ProviderUiState(
            providers = enabledProviders,
            mode = mode,
            currentSelected = userSettings.selectedShortURLProvider,
            keyPane = savedStateHandle.get<String>(KEY_PANE).let { name -> KeyService.entries.find { it.name == name } },
        )
    }

    private fun onServicesWithKey(servicesWithKey: Set<KeyService>) {
        selectProviderWaitingFor(servicesWithKey)
        state.update { previous ->
            val current = previous.copy(servicesWithKey = servicesWithKey, currentSelected = userSettings.selectedShortURLProvider)
            if (previous.servicesWithKey == null && previous.mode == ProviderScreenMode.Select) current.openedAtSelection() else current
        }
        saveKeyPane()
    }

    private fun saveKeyPane() {
        savedStateHandle[KEY_PANE] = state.value.keyPane?.name
    }

    private fun selectProviderWaitingFor(servicesWithKey: Set<KeyService>) {
        val waiting = savedStateHandle.get<String>(KEY_WAITS_FOR_KEY)
        enabledProviders
            .filterIsInstance<KeyedProvider>()
            .find { it.name == waiting && it.keyService in servicesWithKey }
            ?.let {
                userSettings.selectedShortURLProvider = it
                savedStateHandle.remove<String>(KEY_WAITS_FOR_KEY)
            }
    }

    private companion object {
        const val KEY_WAITS_FOR_KEY = "waitsForKey"
        const val KEY_PANE = "keyPane"
    }
}

/** What the provider screen is for: picking the default provider, or browsing provider info. */
enum class ProviderScreenMode(
    @StringRes val title: Int,
) {
    Select(R.string.providers),
    Info(R.string.provider_info),
    ;

    companion object {
        fun fromName(name: String?): ProviderScreenMode? = entries.firstOrNull { it.name == name }
    }
}

/** The groups of the provider list, in their order; a group without a service does not show. */
enum class ProviderGroup(
    @param:StringRes val title: Int,
) {
    Open(R.string.provider_group_open),
    Keyed(R.string.provider_group_keyed),
    ;

    companion object {
        fun of(provider: ShorteningProvider): ProviderGroup =
            when (provider) {
                is OpenProvider -> Open
                is KeyedProvider -> Keyed
            }
    }
}

/** One row of the provider list. */
sealed interface ProviderEntry {
    val id: String

    data class Header(val group: ProviderGroup) : ProviderEntry {
        override val id get() = "group ${group.name}"
    }

    data class Service(
        val provider: ShorteningProvider,
        val tags: List<ProviderTag>,
        /** Null on a screen that picks no provider. */
        val selected: Boolean?,
    ) : ProviderEntry {
        override val id get() = provider.name
    }
}

data class ProviderUiState(
    val providers: List<ShorteningProvider>,
    val mode: ProviderScreenMode,
    val currentSelected: ShorteningProvider,
    /** Null until the stored keys are read. */
    val servicesWithKey: Set<KeyService>? = null,
    val scrollToPosition: Int? = null,
    val keyPane: KeyService? = null,
) {
    val entries: List<ProviderEntry> = servicesWithKey?.let(::entriesWith).orEmpty()

    /** The service whose missing key keeps [provider] from creating links. */
    fun serviceWithoutKey(provider: ShorteningProvider): KeyService? = provider.missingKey(servicesWithKey.orEmpty())

    fun openedAtSelection(): ProviderUiState =
        copy(scrollToPosition = positionOfSelection(), keyPane = keyPane ?: serviceWithoutKey(currentSelected))

    /** The first service of a group brings the title of the group along. */
    private fun positionOfSelection(): Int? {
        val row = entries.indexOfFirst { it.id == currentSelected.name }
        return when {
            row < 0 -> null
            entries[row - 1] is ProviderEntry.Header -> row - 1
            else -> row
        }
    }

    private fun entriesWith(keys: Set<KeyService>): List<ProviderEntry> {
        val services = providers.groupBy(ProviderGroup::of)
        return ProviderGroup.entries.filter { it in services }.flatMap { group ->
            listOf(ProviderEntry.Header(group)) +
                services.getValue(group).map { provider ->
                    ProviderEntry.Service(
                        provider = provider,
                        tags = provider.tags(keys),
                        selected = (provider == currentSelected).takeIf { mode == ProviderScreenMode.Select },
                    )
                }
        }
    }
}

/** Where a provider tap leads. The activity acts on a [Request] and then reports it handled. */
sealed interface ProviderNavigation {
    sealed interface Request : ProviderNavigation

    data object None : ProviderNavigation

    data class ShowInfo(val provider: ShortURLProvider) : Request

    data class ShowKeyPage(val service: KeyService) : Request

    data object Finish : Request
}
