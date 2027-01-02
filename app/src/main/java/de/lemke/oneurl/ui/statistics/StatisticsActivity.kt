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

import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import androidx.activity.viewModels
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.SeslScrollable
import com.google.android.material.tabs.TabLayout
import dagger.hilt.android.AndroidEntryPoint
import de.lemke.commonutils.ui.utils.collectState
import de.lemke.commonutils.ui.utils.openURL
import de.lemke.commonutils.ui.utils.singleLaunch
import de.lemke.commonutils.ui.utils.toast
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.ActivityStatisticsBinding
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.StatisticsError
import de.lemke.oneurl.domain.model.StatisticsRange
import de.lemke.oneurl.domain.model.URL
import de.lemke.oneurl.domain.withoutHttps
import dev.oneuiproject.oneui.app.AbsFloatingScrollActivity
import dev.oneuiproject.oneui.layout.ToolbarLayout
import java.time.Clock
import javax.inject.Inject

@AndroidEntryPoint
class StatisticsActivity : AbsFloatingScrollActivity() {
    @Inject
    lateinit var clock: Clock

    private lateinit var binding: ActivityStatisticsBinding
    private lateinit var texts: StatisticsTexts
    private val viewModel: StatisticsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStatisticsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        texts = StatisticsTexts(this, clock)
        initTabs()
        stackColumnsForScreenReader()
        binding.statisticsCards.clicksCard.chart.onBarClick = viewModel::togglePeriod
        binding.statisticsTryAgain.setOnClickListener { viewModel.refresh() }
        binding.statisticsRefreshLayout.setOnRefreshListener {
            viewModel.refresh()
            // A refused request changes no state, so nothing else would end the animation of the pull.
            binding.statisticsRefreshLayout.isRefreshing = viewModel.state.value.isLoading
        }
        collectState(viewModel.state) { render(it) }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onShown()
    }

    override fun getLayout(): ToolbarLayout = binding.root

    override fun getScrollingView(): SeslScrollable = binding.statisticsScroll

    override fun autoApplyBottomPadding(): Boolean = true

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.statistics_toolbar, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId != R.id.statistics_refresh) return super.onOptionsItemSelected(item)
        viewModel.refresh()
        return true
    }

    private fun initTabs() {
        val tabs = binding.statisticsTabs
        val selected = viewModel.state.value.range
        StatisticsRange.entries.forEach { tabs.addTab(tabs.newTab().setText(texts.days(it.days)), it == selected) }
        tabs.emphasizeSelectedTab()
        tabs.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    tabs.emphasizeSelectedTab()
                    viewModel.selectRange(StatisticsRange.entries[tab.position])
                }

                override fun onTabUnselected(tab: TabLayout.Tab) { /* no-op */ }

                override fun onTabReselected(tab: TabLayout.Tab) { /* no-op */ }
            },
        )
    }

    /** In two columns, TalkBack goes from the last visible row of the first to the second and skips the rows below the screen edge. */
    private fun stackColumnsForScreenReader() {
        val columns = binding.statisticsCards.root
        val isTouchExploring = getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled
        if (columns.orientation == LinearLayout.VERTICAL || !isTouchExploring) return
        columns.orientation = LinearLayout.VERTICAL
        columns.children.forEach { column ->
            column.updateLayoutParams<LinearLayout.LayoutParams> {
                width = LinearLayout.LayoutParams.MATCH_PARENT
                weight = 0f
                marginStart = 0
                marginEnd = 0
            }
        }
    }

    private fun render(state: StatisticsUiState) {
        if (state.isMissing) {
            toast(R.string.error_url_not_found)
            finishAfterTransition()
        }
        val url = state.url ?: return
        val statistics = state.statistics
        val hasClicks = statistics != null && (statistics.total > 0 || statistics.lastVisit != null)
        binding.statisticsLinkTitle.text = url.title
        binding.statisticsLinkTitle.isVisible = url.title.isNotBlank()
        binding.statisticsLink.text = url.shortURL.withoutHttps()
        binding.statisticsProgress.isVisible = state.isLoading && statistics == null
        binding.statisticsRefreshLayout.isRefreshing = state.isLoading && statistics != null
        binding.statisticsTabs.isVisible = hasClicks && statistics.dailyClicks != null
        binding.statisticsCards.root.isVisible = hasClicks
        if (statistics != null && hasClicks) binding.statisticsCards.bind(statistics, state, texts)
        renderNotice(state, url)
        renderMessage(state, url, hasClicks)
        renderWebPage(state, url)
    }

    private fun renderWebPage(
        state: StatisticsUiState,
        url: URL,
    ) {
        val webPage = url.shortURLProvider.getAnalyticsURL(url.alias).takeIf { state.error != StatisticsError.UnknownLink }
        binding.statisticsWebPage.isVisible = webPage != null
        if (webPage == null) return
        binding.statisticsWebPage.setSummary(getString(R.string.statistics_web_page_hint, url.shortURLProvider.name))
        binding.statisticsWebPage.setOnLinkClickListener { singleLaunch { openURL(webPage) } }
    }

    private fun renderNotice(
        state: StatisticsUiState,
        url: URL,
    ) {
        val statistics = state.statistics
        val error = state.error
        val isShown = statistics != null && error != null
        binding.statisticsNotice.isVisible = isShown
        if (isShown) binding.statisticsNotice.text = texts.oldNumbers(error, url.shortURLProvider, statistics.fetchedAt)
    }

    private fun renderMessage(
        state: StatisticsUiState,
        url: URL,
        hasClicks: Boolean,
    ) {
        val statistics: LinkStatistics? = state.statistics
        val error = state.error.takeIf { statistics == null && !state.isLoading }
        val isEmpty = statistics != null && !hasClicks
        binding.statisticsMessage.isVisible = error != null || isEmpty
        binding.statisticsTryAgain.isVisible = error != null
        if (error != null) {
            binding.statisticsMessageTitle.setText(R.string.statistics_error)
            binding.statisticsMessageText.text = texts.error(error, url.shortURLProvider)
        } else if (isEmpty) {
            binding.statisticsMessageTitle.setText(R.string.statistics_empty)
            binding.statisticsMessageText.setText(R.string.statistics_empty_text)
        }
    }
}
