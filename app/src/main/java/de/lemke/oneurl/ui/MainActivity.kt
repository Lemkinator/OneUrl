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

import android.app.SearchManager.QUERY
import android.content.Intent
import android.content.Intent.ACTION_PROCESS_TEXT
import android.content.Intent.ACTION_SEARCH
import android.content.Intent.ACTION_SEND
import android.content.Intent.EXTRA_PROCESS_TEXT
import android.content.Intent.EXTRA_TEXT
import android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
import android.os.Bundle
import android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH
import android.view.Menu
import android.view.MenuItem
import android.view.ViewGroup.MarginLayoutParams
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.annotation.VisibleForTesting.Companion.PRIVATE
import androidx.appcompat.widget.SearchView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.SeslScrollable
import androidx.lifecycle.Lifecycle.State.RESUMED
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper.END
import androidx.recyclerview.widget.ItemTouchHelper.START
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView.NO_POSITION
import dagger.hilt.android.AndroidEntryPoint
import de.lemke.commonutils.data.SettingsRepository
import de.lemke.commonutils.ui.activity.CommonUtilsAboutActivity
import de.lemke.commonutils.ui.activity.CommonUtilsAboutMeActivity
import de.lemke.commonutils.ui.activity.CommonUtilsSettingsActivity
import de.lemke.commonutils.ui.utils.badgeOnAppUpdate
import de.lemke.commonutils.ui.utils.collectState
import de.lemke.commonutils.ui.utils.onSingleLaunchClick
import de.lemke.commonutils.ui.utils.onSingleLaunchItemSelected
import de.lemke.commonutils.ui.utils.onboardIfNeeded
import de.lemke.commonutils.ui.utils.popOverOrStartActivity
import de.lemke.commonutils.ui.utils.putTappedFile
import de.lemke.commonutils.ui.utils.restoreSearchAndActionMode
import de.lemke.commonutils.ui.utils.saveSearchAndActionMode
import de.lemke.commonutils.ui.utils.setupAdaptiveNavigation
import de.lemke.commonutils.ui.utils.setupHeaderAndNavRail
import de.lemke.commonutils.ui.utils.showSoftInput
import de.lemke.commonutils.ui.utils.singleLaunch
import de.lemke.commonutils.ui.utils.singleLaunchActivity
import de.lemke.commonutils.ui.utils.startSelectionFromLongClick
import de.lemke.commonutils.ui.utils.tappedFile
import de.lemke.commonutils.ui.utils.toast
import de.lemke.oneurl.BuildConfig
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.ActivityMainBinding
import de.lemke.oneurl.domain.GetQRCodeThumbnailUseCase
import de.lemke.oneurl.openLeakCanary
import de.lemke.oneurl.ui.AddURLViewModel.Companion.KEY_URL
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import de.lemke.oneurl.ui.URLActivity.Companion.KEY_HIGHLIGHT_TEXT
import dev.oneuiproject.oneui.app.AbsFloatingScrollActivity
import dev.oneuiproject.oneui.ktx.dpToPx
import dev.oneuiproject.oneui.ktx.hideSoftInput
import dev.oneuiproject.oneui.ktx.setSearchableInfoFrom
import dev.oneuiproject.oneui.layout.ToolbarLayout
import dev.oneuiproject.oneui.layout.ToolbarLayout.SearchModeOnBackBehavior.DISMISS
import dev.oneuiproject.oneui.layout.ToolbarLayout.SearchOnActionMode
import dev.oneuiproject.oneui.layout.startActionMode
import dev.oneuiproject.oneui.recyclerview.ktx.configureItemSwipeAnimator
import dev.oneuiproject.oneui.recyclerview.ktx.enableCoreSeslFeatures
import dev.oneuiproject.oneui.recyclerview.ktx.hideSoftInputOnScroll
import dev.oneuiproject.oneui.utils.ItemDecorRule.NONE
import dev.oneuiproject.oneui.utils.ItemDecorRule.SELECTED
import dev.oneuiproject.oneui.utils.SemItemDecoration
import java.time.Clock
import javax.inject.Inject
import de.lemke.commonutils.R as commonutilsR
import dev.oneuiproject.oneui.R as iconsR
import dev.oneuiproject.oneui.design.R as designR

@AndroidEntryPoint
class MainActivity : AbsFloatingScrollActivity() {
    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var getQRCodeThumbnail: GetQRCodeThumbnailUseCase

    @Inject
    lateinit var clock: Clock

    @Inject
    lateinit var sharedLink: SharedLink

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    private val urlAdapter: URLAdapter by lazy {
        URLAdapter(
            this,
            getQRCodeThumbnail,
            lifecycleScope,
            onAllSelectorStateChanged = { viewModel.setAllSelectorState(it) },
            onBlockActionMode = ::launchActionMode,
        )
    }

    private val messageBar by lazy { ListMessageBar(this, onUndo = viewModel::restore, onHandled = viewModel::onMessageHandled) }
    private val linkCard by lazy { LinkCardDecoration(this) }
    private var hasDrawer = false

    private val searchModeListener =
        object : ToolbarLayout.SearchModeListener {
            private lateinit var searchView: SearchView

            override fun onSearchModeToggle(
                searchView: SearchView,
                isActive: Boolean,
            ) {
                this.searchView = searchView
                if (isActive) startEditing() else endEditing()
            }

            override fun onQueryTextChange(newText: String): Boolean {
                viewModel.setSearch(newText)
                urlAdapter.highlightWord = newText
                settings.search = newText
                return true
            }

            override fun onQueryTextSubmit(query: String): Boolean {
                searchView.clearFocus()
                return onQueryTextChange(query)
            }

            private fun startEditing() {
                binding.addFab.isVisible = false
                viewModel.setSearch(settings.search)
                searchView.queryHint = getString(R.string.search_links)
                searchView.setSearchableInfoFrom(this@MainActivity)
                searchView.setQuery(settings.search, false)
                searchView.showSoftInput()
            }

            private fun endEditing() {
                binding.addFab.isVisible = !binding.drawerLayout.isActionMode
                viewModel.setSearch(null)
                urlAdapter.highlightWord = ""
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        val appStart =
            onboardIfNeeded(
                BuildConfig.VERSION_CODE,
                BuildConfig.VERSION_NAME,
                settings,
                allowSkip = BuildConfig.FIRST_RUN_SKIPPABLE,
            )
        if (appStart == null) {
            linkText(intent)?.let(sharedLink::keep)
            return
        }
        splashScreen.setKeepOnScreenCondition { !viewModel.state.value.isUIReady }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        openMain(savedInstanceState)
    }

    override fun getLayout(): ToolbarLayout = binding.drawerLayout

    override fun getScrollingView(): SeslScrollable =
        if (binding.noEntryView.isVisible) binding.noEntryView.scrollingView else binding.urlList

    override fun autoApplyBottomPadding(): Boolean = true

    override fun onBottomOcclusionChanged(
        bottomOcclusion: Int,
        navBarInset: Int,
        ablCurrentHeight: Int,
    ) = placeAddButton()

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.saveSearchAndActionMode(
            isSearchMode = binding.drawerLayout.isSearchMode,
            isActionMode = binding.drawerLayout.isActionMode,
            selectedIds = urlAdapter.getSelectedIds(),
        )
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_SEARCH) onSearchIntent(intent)
        checkIntent(intent, hasOwnTask = false)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main, menu)
        if (hasDrawer) {
            menu.removeGroup(R.id.navigation_group)
        } else {
            menu.findItem(R.id.about_app_dest).badgeOnAppUpdate(this)
        }
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu?): Boolean {
        menu?.findItem(R.id.menu_item_show_all)?.isVisible = viewModel.filterFavorite.value
        menu?.findItem(R.id.menu_item_only_show_favorites)?.isVisible = !viewModel.filterFavorite.value
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.menu_item_show_all -> {
                viewModel.setFilterFavorite(false)
                invalidateOptionsMenu()
                true
            }

            R.id.menu_item_only_show_favorites -> {
                viewModel.setFilterFavorite(true)
                invalidateOptionsMenu()
                true
            }

            else -> {
                selectNavigationItem(item) || super.onOptionsItemSelected(item)
            }
        }

    /** Handles a tap on a menu entry. A tap that the launch latch drops is handled too. */
    private fun selectNavigationItem(item: MenuItem): Boolean {
        var handled = true
        singleLaunch { handled = onNavigationItemSelected(item) }
        return handled
    }

    private fun openMain(savedInstanceState: Bundle?) {
        binding.homeBackground.clock = clock
        initNavigation()
        initRecycler()
        initAddButton()
        savedInstanceState?.restoreSearchAndActionMode(
            onSearchMode = { startSearch() },
            onActionMode = { launchActionModeAfterLayout(it) },
        )
        showSearchPill()
        collectState()
        if (savedInstanceState == null && intent.flags and FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            checkIntent(intent, hasOwnTask = isTaskRoot)
            sharedLink.take()?.let { openAddUrl(it, hasOwnTask = isTaskRoot) }
        }
    }

    private fun collectState() {
        collectState(viewModel.message, minActiveState = RESUMED) { if (it is ListMessage.Content) messageBar.display(it) }
        collectState(viewModel.state) { state ->
            if (!state.isUIReady) return@collectState
            urlAdapter.submitList(state.urls) {
                binding.urlList.invalidateItemDecorations()
                revealPending()
            }
            updateRecyclerView(state.urls)
        }
    }

    private fun revealPending() {
        val shortURL = viewModel.state.value.reveal ?: return
        val position = urlAdapter.positionOf(shortURL)
        if (position != NO_POSITION) {
            binding.urlList.smoothScrollToPosition(position)
            viewModel.onRevealHandled(shortURL)
        } else if (urlAdapter.isCurrentList(viewModel.state.value.urls)) {
            viewModel.onRevealHandled(shortURL)
        }
    }

    /** [hasOwnTask] tells that [intent] created the task of this list. */
    private fun checkIntent(
        intent: Intent,
        hasOwnTask: Boolean,
    ) {
        linkText(intent)?.let { openAddUrl(it, hasOwnTask) }
        intent.tappedFile?.let { file ->
            val settings = Intent(this, CommonUtilsSettingsActivity::class.java).putTappedFile(this, file)
            openAboveList(settings, hasOwnTask) { popOverOrStartActivity(it) }
        }
    }

    /** The text that another app shared or the user selected. */
    private fun linkText(intent: Intent): String? {
        val text =
            when {
                intent.action == ACTION_SEND && intent.type == "text/plain" -> intent.getCharSequenceExtra(EXTRA_TEXT)
                intent.action == ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(EXTRA_PROCESS_TEXT)
                else -> null
            }
        return text?.takeUnless(CharSequence::isBlank)?.toString()
    }

    private fun openAddUrl(
        text: String,
        hasOwnTask: Boolean,
    ) = openAboveList(Intent(this, AddURLActivity::class.java).putExtra(KEY_URL, text), hasOwnTask) { singleLaunchActivity(it) }

    private fun openAboveList(
        target: Intent,
        hasOwnTask: Boolean,
        startHere: (Intent) -> Unit,
    ) {
        if (hasOwnTask) moveToLauncherTask(target) else startHere(target)
    }

    private fun startSearch() {
        // startSearchMode drops its listener when it ends an action mode itself.
        binding.drawerLayout.endActionMode()
        binding.drawerLayout.startSearchMode(searchModeListener, DISMISS)
    }

    private fun showSearchPill() =
        binding.drawerLayout.showHomeSearchView(
            searchModeListener,
            enableVoiceSearch = canRecognizeSpeech(),
            searchHint = getString(R.string.search_links),
            searchModeOnBackBehavior = DISMISS,
        )

    private fun canRecognizeSpeech(): Boolean = Intent(ACTION_RECOGNIZE_SPEECH).resolveActivity(packageManager) != null

    private fun onSearchIntent(intent: Intent) {
        if (binding.drawerLayout.isSearchMode) {
            binding.drawerLayout.setSearchQueryFromIntent(intent)
        } else {
            intent.getStringExtra(QUERY)?.let { settings.search = it }
            startSearch()
        }
    }

    private fun initAddButton() {
        binding.addFab.onSingleLaunchClick { singleLaunchActivity(Intent(this, AddURLActivity::class.java)) }
        binding.addFabContainer.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) binding.addFabContainer.post(::placeAddButton)
        }
    }

    private fun placeAddButton() {
        val density = resources.displayMetrics.density
        val pillTop = binding.drawerLayout.getBottomOcclusion() / density
        val placement =
            AddButtonPlacement.of(
                pageWidth = binding.addFabContainer.width / density,
                pillWidth = resources.getDimension(designR.dimen.oui_des_home_search_view_width) / density,
                pillTop = pillTop,
            )
        binding.addFab.updateLayoutParams<MarginLayoutParams> {
            marginEnd = placement.end.dpToPx(resources) - binding.addFabContainer.paddingEnd
        }
        binding.addFabContainer.updateLayoutParams<MarginLayoutParams> {
            bottomMargin = placement.bottom.dpToPx(resources) - binding.addFabContainer.paddingBottom
        }
        messageBar.floatAbove((if (binding.addFab.isVisible) placement.top else pillTop).dpToPx(resources))
        val spaceBelow = placement.spaceBelowLinks.dpToPx(resources)
        if (linkCard.spaceBelow == spaceBelow) return
        linkCard.spaceBelow = spaceBelow
        binding.urlList.invalidateItemDecorations()
    }

    private fun initNavigation() {
        binding.navigationView.onSingleLaunchItemSelected(::onNavigationItemSelected)
        binding.drawerLayout.setTitle(BuildConfig.APP_NAME)
        binding.drawerLayout.setupHeaderAndNavRail(getString(R.string.about_app))
        hasDrawer = binding.drawerLayout.setupAdaptiveNavigation(binding.navigationView)
    }

    @VisibleForTesting(otherwise = PRIVATE)
    internal fun onNavigationItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.qr_code_dest -> singleLaunchActivity(Intent(this, GenerateQRCodeActivity::class.java))
            R.id.provider_dest -> singleLaunchActivity(ProviderActivity.intent(this, ProviderScreenMode.Info))
            R.id.help_dest -> popOverOrStartActivity<HelpActivity>()
            R.id.about_app_dest -> popOverOrStartActivity<CommonUtilsAboutActivity>()
            R.id.about_me_dest -> popOverOrStartActivity<CommonUtilsAboutMeActivity>()
            R.id.leaks_dest -> openLeakCanary()
            R.id.settings_dest -> popOverOrStartActivity<CommonUtilsSettingsActivity>()
            else -> return false
        }
        return true
    }

    private fun initRecycler() {
        binding.urlList.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = urlAdapter.also { it.setupOnClickListeners() }
            itemAnimator = null
            addItemDecoration(linkCard)
            addItemDecoration(
                SemItemDecoration(context, SELECTED { it.bindingAdapterPosition < urlAdapter.itemCount - 1 }, NONE).apply {
                    setDividerInsetStart(85f.dpToPx(resources))
                },
            )
            enableCoreSeslFeatures(fillBottom = false, lastRoundedCorner = false, fillHorizontalPadding = false)
            hideSoftInputOnScroll()
            urlAdapter.configureWith(this)
        }
        configureItemSwipeAnimator()
    }

    private fun updateRecyclerView(urls: List<de.lemke.oneurl.domain.model.URL>) {
        binding.noEntryView.text =
            when {
                urls.isEmpty() && viewModel.search.value != null -> getString(commonutilsR.string.commonutils_no_results_found)
                urls.isEmpty() && viewModel.filterFavorite.value -> getString(R.string.no_favorite_urls)
                urls.isEmpty() -> getString(R.string.no_urls)
                else -> ""
            }
        if (binding.noEntryView.isVisible == urls.isEmpty()) return
        binding.noEntryView.updateVisibilityWith(urls, binding.urlList)
        rebindFloatingScrollView()
    }

    private fun URLAdapter.setupOnClickListeners() {
        onClickItem = { position, url, _ ->
            if (isActionMode) {
                toggleItem(url.id, position)
            } else {
                hideSoftInput()
                singleLaunchActivity(
                    Intent(this@MainActivity, URLActivity::class.java)
                        .putExtra(KEY_HIGHLIGHT_TEXT, viewModel.search.value)
                        .putExtra(KEY_SHORT_URL, url.shortURL),
                )
            }
        }
        onClickItemFavorite = { _, url -> viewModel.setFavorite(url, !url.favorite) }
        onLongClickItem = { row ->
            binding.urlList.startSelectionFromLongClick(row, { if (!isActionMode) launchActionMode() }) { toggleItem(getItemId(it), it) }
        }
    }

    private fun configureItemSwipeAnimator() {
        binding.urlList.configureItemSwipeAnimator(
            rightToLeftLabel = getString(R.string.add_to_fav),
            leftToRightLabel = getString(R.string.remove_from_fav),
            rightToLeftColor = getColor(R.color.primary_color),
            leftToRightColor = getColor(designR.color.oui_des_functional_red_color),
            rightToLeftDrawableRes = iconsR.drawable.ic_oui_favorite_off,
            leftToRightDrawableRes = R.drawable.ic_favorite_remove,
            isRightSwipeEnabled = { !urlAdapter.isActionMode },
            isLeftSwipeEnabled = { !urlAdapter.isActionMode },
            onSwiped = { position, swipeDirection, _ ->
                val url = urlAdapter.getItemByPosition(position)
                if (swipeDirection == START) {
                    toast(R.string.added_to_fav)
                    viewModel.setFavorite(url, true)
                }
                if (swipeDirection == END) {
                    toast(R.string.removed_from_fav)
                    viewModel.setFavorite(url, false)
                }
                true
            },
        )
    }

    private fun launchActionModeAfterLayout(selected: Set<Long>) {
        binding.root.post { launchActionMode(selected) }
    }

    private fun launchActionMode(initialSelected: Set<Long>? = null) {
        binding.addFab.isVisible = false
        urlAdapter.toggleActionMode(true, initialSelected)
        binding.drawerLayout.startActionMode(
            onInflateMenu = { menu, menuInflater -> menuInflater.inflate(R.menu.menu_select, menu) },
            onEnd = {
                urlAdapter.toggleActionMode(false)
                binding.addFab.isVisible = !binding.drawerLayout.isSearchMode
            },
            onSelectMenuItem = { menuItem ->
                val urls = viewModel.state.value.urls
                val selectedIds = urlAdapter.getSelectedIds()
                when (menuItem.itemId) {
                    R.id.menu_item_delete -> {
                        viewModel.delete(urls.filter { it.id in selectedIds })
                        binding.drawerLayout.endActionMode()
                        true
                    }

                    R.id.menu_item_add_to_favorites -> {
                        viewModel.setFavorites(urls.filter { it.id in selectedIds }, true)
                        binding.drawerLayout.endActionMode()
                        true
                    }

                    R.id.menu_item_remove_from_favorites -> {
                        viewModel.setFavorites(urls.filter { it.id in selectedIds }, false)
                        binding.drawerLayout.endActionMode()
                        true
                    }

                    else -> {
                        false
                    }
                }
            },
            onSelectAll = { isChecked: Boolean -> urlAdapter.onToggleSelectAll(isChecked) },
            allSelectorStateFlow = viewModel.allSelectorState,
            searchOnActionMode = SearchOnActionMode.NoDismiss,
        )
    }
}
