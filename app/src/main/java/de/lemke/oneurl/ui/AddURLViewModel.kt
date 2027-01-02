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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.data.cleaningFeatures
import de.lemke.oneurl.data.selectedShortURLProvider
import de.lemke.oneurl.domain.ObserveServicesWithKeyUseCase
import de.lemke.oneurl.domain.ProcessLongURLUseCase
import de.lemke.oneurl.domain.ShortenURLUseCase
import de.lemke.oneurl.domain.model.CleaningFeature
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.ProcessedURL
import de.lemke.oneurl.domain.model.ShortURLProviderCompanion
import de.lemke.oneurl.domain.model.ShortenURLResult
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.URLParts
import de.lemke.oneurl.domain.model.missingKey
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class AddURLViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val userSettings: UserSettings,
    private val shortenURL: ShortenURLUseCase,
    private val processLongURL: ProcessLongURLUseCase,
    private val messages: ListMessages,
    observeServicesWithKey: ObserveServicesWithKeyUseCase,
) : ViewModel() {
    val state: StateFlow<AddUrlUiState>
        field = MutableStateFlow(AddUrlUiState())

    val outcome: StateFlow<AddUrlOutcome>
        field = MutableStateFlow<AddUrlOutcome>(AddUrlOutcome.None)

    private val intentUrl: String? = savedStateHandle.get<String>(KEY_URL)
    private var typedText = intentUrl ?: userSettings.lastURL

    init {
        if (intentUrl != null && intentUrl != userSettings.lastURL) forgetEntries()
        state.update {
            it.copy(
                selectedProvider = userSettings.selectedShortURLProvider,
                initialURL = typedText,
                initialAlias = userSettings.lastAlias,
                initialDescription = userSettings.lastDescription,
            )
        }
        if (intentUrl != null) userSettings.lastURL = intentUrl
        showCleaning()
        viewModelScope.launch {
            userSettings.flow.cleaningFeatures.collectLatest { showCleaning() }
        }
        viewModelScope.launch {
            userSettings.flow.selectedShortURLProvider.collectLatest { provider ->
                if (provider != state.value.selectedProvider) {
                    state.update {
                        it.copy(
                            selectedProvider = provider,
                            linkError = it.linkError.takeUnless { error -> error is LinkInputError.TooLong },
                            aliasError = null,
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            observeServicesWithKey().collect { servicesWithKey -> state.update { it.copy(servicesWithKey = servicesWithKey) } }
        }
    }

    fun onLongURLChanged(text: String) {
        if (text == typedText) return
        userSettings.lastURL = text
        typedText = text
        state.update { it.copy(linkError = null) }
        showCleaning()
    }

    fun onCleaningSwitched(
        feature: CleaningFeature,
        enabled: Boolean,
    ) {
        userSettings.cleaningSwitch(feature).set(enabled)
        state.update { it.copy(linkError = null) }
        showCleaning()
    }

    fun onAliasChanged(text: String) {
        if (text == userSettings.lastAlias) return
        state.update { it.copy(aliasError = null) }
        userSettings.lastAlias = text
    }

    fun onDescriptionChanged(text: String) {
        userSettings.lastDescription = text
    }

    fun submit(
        longURLRaw: String,
        alias: String,
        description: String,
    ) {
        if (state.value.isLoading) return
        val provider = state.value.selectedProvider
        val longURL = processLongURL(longURLRaw)?.result
        val typedAlias = alias.trim()
        val linkError = linkErrorOf(longURL)
        val aliasError = provider.aliasConfig?.errorOf(typedAlias)
        if (longURL == null || linkError != null || aliasError != null) {
            complete(rejectInput(linkError, aliasError))
            return
        }
        state.update { it.copy(linkError = null, aliasError = null) }
        viewModelScope.launch {
            state.update { it.copy(isLoading = true, loadingMessageRes = de.lemke.oneurl.R.string.checking_duplicates) }
            val result =
                shortenURL(provider, longURL, typedAlias, description) { messageRes ->
                    state.update { it.copy(loadingMessageRes = messageRes) }
                }
            complete(outcomeOf(result, provider))
        }
    }

    fun onOutcomeHandled(result: AddUrlOutcome.Result) {
        outcome.compareAndSet(result, AddUrlOutcome.None)
    }

    private fun linkErrorOf(longURL: TargetURL?): LinkInputError? =
        when {
            longURL == null -> LinkInputError.Empty
            !URLParts.of(longURL).hasHost -> LinkInputError.NoLink
            else -> null
        }

    private fun showCleaning() {
        val cleaned = processLongURL(typedText)?.takeIf { it.isChanged }
        state.update { it.copy(cleaningFeatures = userSettings.cleaningFeatures, cleaned = cleaned, isLinkEmpty = typedText.isEmpty()) }
    }

    private fun forgetEntries() {
        userSettings.lastURL = ""
        userSettings.lastAlias = ""
        userSettings.lastDescription = ""
    }

    private fun rejectInput(
        linkError: LinkInputError?,
        aliasError: AliasInputError?,
    ): AddUrlOutcome.Result {
        state.update { it.copy(linkError = linkError, aliasError = aliasError) }
        return AddUrlOutcome.InputRejected
    }

    private fun outcomeOf(
        result: ShortenURLResult,
        provider: ShorteningProvider,
    ): AddUrlOutcome.Result =
        when (result) {
            is ShortenURLResult.AlreadyShortened -> {
                AddUrlOutcome.AlreadyShortened(result.shortURL)
            }

            is ShortenURLResult.Failed -> {
                outcomeOf(result.error, provider)
            }

            is ShortenURLResult.Added -> {
                forgetEntries()
                if (userSettings.autoCopyOnCreate) {
                    AddUrlOutcome.Copy(result.shortURL, result.title)
                } else {
                    messages.post(ListMessage.LinkCreated(result.shortURL, result.title))
                    AddUrlOutcome.Saved
                }
            }
        }

    private fun outcomeOf(
        error: GenerateURLError,
        provider: ShorteningProvider,
    ): AddUrlOutcome.Result =
        when (error) {
            is GenerateURLError.URLTooLong -> rejectInput(LinkInputError.TooLong(error.providerName, error.maxLength), aliasError = null)
            GenerateURLError.AliasAlreadyExists -> rejectInput(linkError = null, AliasInputError.Taken)
            GenerateURLError.InvalidAlias -> rejectInput(linkError = null, AliasInputError.NotAccepted(provider.name))
            is GenerateURLError.ServiceError -> AddUrlOutcome.Failed(provider.name, error)
        }

    private fun complete(result: AddUrlOutcome.Result) {
        // The fields take the focus for a rejected input only after the loading state has enabled them.
        state.update { it.copy(isLoading = false) }
        outcome.value = result
    }

    companion object {
        /** A link that another app shared; without it the page starts with the last entries. */
        const val KEY_URL = "url"
    }
}

data class AddUrlUiState(
    val selectedProvider: ShorteningProvider = ShortURLProviderCompanion.default,
    val initialURL: String = "",
    val initialAlias: String = "",
    val initialDescription: String = "",
    val isLoading: Boolean = false,
    val loadingMessageRes: Int = 0,
    val cleaningFeatures: Set<CleaningFeature> = emptySet(),
    val cleaned: ProcessedURL? = null,
    val isLinkEmpty: Boolean = true,
    val linkError: LinkInputError? = null,
    val aliasError: AliasInputError? = null,
    /** Null until the stored keys are read. */
    val servicesWithKey: Set<KeyService>? = null,
) {
    /** The service whose missing key keeps [selectedProvider] from creating links. */
    val missingKey: KeyService?
        get() = servicesWithKey?.let(selectedProvider::missingKey)
}

/** The outcome of a [AddURLViewModel.submit]. The activity acts on a [Result] and then reports it handled. */
sealed interface AddUrlOutcome {
    sealed interface Result : AddUrlOutcome

    data object None : AddUrlOutcome

    data class AlreadyShortened(val shortURL: String) : Result

    /** The state holds the reason as its `linkError` or `aliasError`. */
    data object InputRejected : Result

    data class Failed(val providerName: String, val error: GenerateURLError.ServiceError) : Result

    data class Copy(val shortURL: String, val title: String) : Result

    data object Saved : Result
}
