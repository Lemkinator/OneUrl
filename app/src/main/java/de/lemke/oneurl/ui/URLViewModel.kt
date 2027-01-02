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

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.lemke.oneurl.domain.DeleteURLUseCase
import de.lemke.oneurl.domain.GetURLUseCase
import de.lemke.oneurl.domain.GetVisitCountUseCase
import de.lemke.oneurl.domain.SetFavoriteUseCase
import de.lemke.oneurl.domain.model.URL
import de.lemke.oneurl.domain.model.stackTraceWithoutMessages
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import javax.inject.Inject
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class URLViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getURL: GetURLUseCase,
    private val setFavorite: SetFavoriteUseCase,
    private val deleteURL: DeleteURLUseCase,
    private val getVisitCount: GetVisitCountUseCase,
    private val messages: ListMessages,
) : ViewModel() {
    val state: StateFlow<UrlDetailUiState>
        field = MutableStateFlow(UrlDetailUiState())

    val exit: StateFlow<UrlDetailExit>
        field = MutableStateFlow<UrlDetailExit>(UrlDetailExit.None)

    init {
        val shortURL = savedStateHandle.get<String>(KEY_SHORT_URL).orEmpty()
        viewModelScope.launch {
            val url = getURL(shortURL)
            if (url == null) {
                exit.value = UrlDetailExit.NotFound
                return@launch
            }
            state.update { it.copy(url = url) }
            refreshVisitCount()
        }
    }

    fun toggleFavorite() {
        val url = state.value.url ?: return
        val updated = url.copy(favorite = !url.favorite)
        state.update { it.copy(url = updated) }
        viewModelScope.launch { setFavorite(updated.shortURL, updated.favorite) }
    }

    fun refreshVisitCount() {
        val url = state.value.url ?: return
        if (state.value.isRefreshingVisits) return
        state.update { it.copy(isRefreshingVisits = true) }
        viewModelScope.launch {
            @Suppress("TooGenericExceptionCaught")
            try {
                val count = getVisitCount(url)
                state.update { it.copy(visitCount = count, isRefreshingVisits = false) }
            } catch (e: Exception) {
                ensureActive()
                Log.e(TAG, "Failed to refresh visit count: ${e.stackTraceWithoutMessages}")
                state.update { it.copy(isRefreshingVisits = false) }
            }
        }
    }

    fun delete() {
        val url = state.value.url ?: return
        viewModelScope.launch {
            val deleted = deleteURL(url)
            if (deleted.count > 0) messages.post(ListMessage.LinksDeleted(deleted))
            exit.value = UrlDetailExit.Deleted
        }
    }

    fun onExitHandled(reason: UrlDetailExit.Reason) {
        exit.compareAndSet(reason, UrlDetailExit.None)
    }

    companion object {
        private const val TAG = "URLViewModel"
    }
}

data class UrlDetailUiState(
    val url: URL? = null,
    val visitCount: Int? = null,
    val isRefreshingVisits: Boolean = false,
)

/** Why the URL screen closes. The activity acts on a [Reason] and then reports it handled. */
sealed interface UrlDetailExit {
    sealed interface Reason : UrlDetailExit

    data object None : UrlDetailExit

    data object NotFound : Reason

    data object Deleted : Reason
}
