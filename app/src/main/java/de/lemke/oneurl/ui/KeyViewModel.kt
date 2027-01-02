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
import de.lemke.oneurl.data.ApiKeyStore
import de.lemke.oneurl.data.KeyWrite
import de.lemke.oneurl.data.StoredKey
import de.lemke.oneurl.domain.CheckAndSaveKeyUseCase
import de.lemke.oneurl.domain.KeySaveResult
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Enters, checks, replaces and removes the API key of one [KeyService]. */
@HiltViewModel
class KeyViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val apiKeys: ApiKeyStore,
    private val checkAndSaveKey: CheckAndSaveKeyUseCase,
    private val clock: Clock,
) : ViewModel() {
    val service: KeyService =
        KeyService.valueOf(checkNotNull(savedStateHandle.get<String>(KEY_SERVICE)) { "KeyFragment needs the $KEY_SERVICE argument" })

    val state: StateFlow<KeyUiState>
        field = MutableStateFlow<KeyUiState>(KeyUiState.Loading)

    private var acceptedKey: AcceptedKey? = null

    init {
        viewModelScope.launch { apiKeys.observe(service).collect(::onStoredKey) }
    }

    fun onKeyTyped(text: String) {
        edit { if (it.text == text) it else it.copy(text = text, problem = null) }
    }

    /** Takes [clipboardText] instead of the typed text; a key holds no white space, but a copied one often ends with some. */
    fun onPaste(clipboardText: String) {
        val key = clipboardText.filterNot(Char::isWhitespace)
        edit { if (key.isEmpty()) it.copy(problem = KeyProblem.EmptyClipboard) else it.copy(text = key, problem = null) }
    }

    fun onCheck() {
        val editing = (state.value as? KeyUiState.Editing)?.takeUnless { it.isChecking } ?: return
        val apiKey = ApiKey.ofOrNull(editing.text)
        if (apiKey == null) {
            edit { it.copy(problem = KeyProblem.Empty) }
        } else {
            edit { it.copy(isChecking = true, problem = null) }
            viewModelScope.launch { onChecked(apiKey, checkAndSaveKey(service, apiKey)) }
        }
    }

    fun onReplace() {
        state.update { if (it is KeyUiState.Saved) KeyUiState.Editing(savedKey = it.copy(removeFailed = false)) else it }
    }

    fun onCancelReplace() {
        state.update { (it as? KeyUiState.Editing)?.savedKey ?: it }
    }

    fun onRemove() {
        viewModelScope.launch {
            if (apiKeys.set(service, null) == KeyWrite.Failed) {
                state.update { if (it is KeyUiState.Saved) it.copy(removeFailed = true) else it }
            }
        }
    }

    private fun onStoredKey(stored: StoredKey) {
        when (stored) {
            is StoredKey.Key -> state.value = savedState(stored.apiKey)
            StoredKey.None -> state.value = KeyUiState.Editing()
            StoredKey.Unavailable -> state.value = KeyUiState.Editing(problem = KeyProblem.Unreadable)
        }
    }

    private fun onChecked(
        apiKey: ApiKey,
        result: KeySaveResult,
    ) {
        val problem =
            when (result) {
                KeySaveResult.Saved -> null
                KeySaveResult.UnknownKey -> KeyProblem.Unknown
                KeySaveResult.NoAccess -> KeyProblem.NoAccess
                KeySaveResult.NoConnection -> KeyProblem.NoConnection
                KeySaveResult.NoAnswer -> KeyProblem.NoAnswer
                KeySaveResult.StoreFailed -> KeyProblem.NotSaved
            }
        if (problem == null) {
            acceptedKey = AcceptedKey(apiKey, clock.instant())
            state.value = savedState(apiKey)
        } else {
            edit { it.copy(isChecking = false, problem = problem) }
        }
    }

    private fun savedState(apiKey: ApiKey) =
        KeyUiState.Saved(ending = apiKey.ending, checkedAt = acceptedKey?.takeIf { it.apiKey == apiKey }?.checkedAt)

    private fun edit(change: (KeyUiState.Editing) -> KeyUiState.Editing) {
        state.update { if (it is KeyUiState.Editing) change(it) else it }
    }

    private class AcceptedKey(
        val apiKey: ApiKey,
        val checkedAt: Instant,
    )

    companion object {
        const val KEY_SERVICE = "keyService"
    }
}

/** What the card with the key shows; no state holds a stored key. */
sealed interface KeyUiState {
    data object Loading : KeyUiState

    data class Editing(
        val text: String = "",
        val problem: KeyProblem? = null,
        val isChecking: Boolean = false,
        /** The older key, which stays stored until [text] is accepted. */
        val savedKey: Saved? = null,
    ) : KeyUiState {
        override fun toString() = "Editing(text=****, problem=$problem, isChecking=$isChecking, savedKey=$savedKey)"
    }

    data class Saved(
        val ending: String,
        /** When the service accepted the key, or null if that was before this page opened. */
        val checkedAt: Instant?,
        val removeFailed: Boolean = false,
    ) : KeyUiState
}

/** Why a key is not saved; [text] takes the name of the service. */
enum class KeyProblem(
    @param:StringRes val text: Int,
    /** The app tried to check the key, so the same key can be checked again. */
    val followsCheck: Boolean,
) {
    Empty(R.string.error_key_empty, followsCheck = false),
    EmptyClipboard(R.string.error_clipboard_empty, followsCheck = false),
    Unknown(R.string.error_key_unknown, followsCheck = true),
    NoAccess(R.string.error_key_no_access, followsCheck = true),
    NoConnection(R.string.error_key_no_connection, followsCheck = true),
    NoAnswer(R.string.error_key_no_answer, followsCheck = true),
    NotSaved(R.string.error_key_not_saved, followsCheck = true),
    Unreadable(R.string.error_key_unreadable, followsCheck = false),
}
