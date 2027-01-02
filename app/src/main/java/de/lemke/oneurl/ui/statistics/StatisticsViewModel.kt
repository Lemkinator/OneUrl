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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.lemke.oneurl.domain.GetURLUseCase
import de.lemke.oneurl.domain.ObserveStatisticsUseCase
import de.lemke.oneurl.domain.RefreshStatisticsUseCase
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.StatisticsError
import de.lemke.oneurl.domain.model.StatisticsRange
import de.lemke.oneurl.domain.model.URL
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * @property selectedPeriod The index of the tapped bar in the periods of [range], null for the whole range.
 * @property isMissing Whether the link is gone, so the page has nothing to show and closes.
 */
data class StatisticsUiState(
    val url: URL? = null,
    val statistics: LinkStatistics? = null,
    val error: StatisticsError? = null,
    val isLoading: Boolean = false,
    val range: StatisticsRange = StatisticsRange.Month,
    val selectedPeriod: Int? = null,
    val isMissing: Boolean = false,
)

@HiltViewModel
class StatisticsViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val getURL: GetURLUseCase,
    private val observeStatistics: ObserveStatisticsUseCase,
    private val refreshStatistics: RefreshStatisticsUseCase,
) : ViewModel() {
    val state: StateFlow<StatisticsUiState>
        field = MutableStateFlow(StatisticsUiState(range = savedStateHandle[KEY_RANGE] ?: StatisticsRange.Month))

    init {
        viewModelScope.launch {
            val url = getURL(savedStateHandle.get<String>(KEY_SHORT_URL).orEmpty())
            if (url == null) {
                state.update { it.copy(isMissing = true) }
                return@launch
            }
            refreshStatistics(url, force = false)
            observeStatistics(url).collect { new ->
                state.update {
                    it.copy(
                        url = url,
                        statistics = new.statistics,
                        error = new.error,
                        isLoading = new.isLoading,
                        selectedPeriod = it.selectedPeriod.takeIf { _ -> new.statistics == it.statistics },
                    )
                }
            }
        }
    }

    /** Asks for new numbers if the stored ones are old. The page calls it when it shows again. */
    fun onShown() = refresh(force = false)

    fun refresh() = refresh(force = true)

    fun selectRange(range: StatisticsRange) {
        savedStateHandle[KEY_RANGE] = range
        state.update { it.copy(range = range, selectedPeriod = null) }
    }

    /** Selects the period at [index], or the whole range if it was selected before. */
    fun togglePeriod(index: Int) = state.update { it.copy(selectedPeriod = index.takeIf { _ -> index != it.selectedPeriod }) }

    /** Looks the link up again, because a request for a deleted one would store its numbers again. */
    private fun refresh(force: Boolean) {
        val shortURL = state.value.url?.shortURL ?: return
        viewModelScope.launch { getURL(shortURL)?.let { refreshStatistics(it, force) } }
    }

    private companion object {
        const val KEY_RANGE = "range"
    }
}
