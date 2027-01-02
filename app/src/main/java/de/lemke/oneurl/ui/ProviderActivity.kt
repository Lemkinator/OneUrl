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

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import androidx.activity.viewModels
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.SeslScrollable
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle.State.RESUMED
import androidx.recyclerview.widget.LinearLayoutManager
import dagger.hilt.android.AndroidEntryPoint
import de.lemke.commonutils.ui.utils.collectState
import de.lemke.commonutils.ui.utils.singleLaunchActivity
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.ActivityProviderBinding
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.ui.ProviderInfoBottomSheet.Companion.showProviderInfoBottomSheet
import dev.oneuiproject.oneui.app.AbsFloatingScrollActivity
import dev.oneuiproject.oneui.layout.ToolbarLayout
import dev.oneuiproject.oneui.recyclerview.ktx.enableCoreSeslFeatures
import dev.oneuiproject.oneui.utils.ItemDecorRule.SELECTED
import dev.oneuiproject.oneui.utils.SemItemDecoration
import dev.oneuiproject.oneui.utils.SubheaderCorners

@AndroidEntryPoint
class ProviderActivity : AbsFloatingScrollActivity() {
    private lateinit var binding: ActivityProviderBinding
    private val viewModel: ProviderViewModel by viewModels()
    private val providerAdapter by lazy { ProviderAdapter(viewModel::onProviderClick, viewModel::onProviderInfoClick) }
    private val hasRoomForKeyPane: Boolean
        get() = resources.configuration.screenWidthDp >= TWO_PANE_WIDTH_DP

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ProviderScreenMode.fromName(intent.getStringExtra(KEY_MODE)) == null) {
            Log.w(TAG, "Finishing: the intent carries no valid provider screen mode")
            finish()
            return
        }
        binding = ActivityProviderBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initRecycler()
        ViewCompat.setAccessibilityHeading(binding.keyPaneTitle, true)
        binding.root.addOnBottomOcclusionChangedListener(this) { occlusion, _, _ -> binding.keyPane.updatePadding(bottom = occlusion) }
        collectState(viewModel.state) { render(it) }
        collectState(viewModel.navigation, minActiveState = RESUMED) { if (it is ProviderNavigation.Request) navigate(it) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        renderKeyPane(viewModel.state.value.keyPane)
    }

    override fun getLayout(): ToolbarLayout = binding.root

    override fun getScrollingView(): SeslScrollable = binding.providerList

    override fun autoApplyBottomPadding(): Boolean = true

    private fun render(state: ProviderUiState) {
        binding.root.setTitle(getString(state.mode.title))
        if (state.servicesWithKey != null) providerAdapter.submitList(state.entries)
        renderKeyPane(state.keyPane)
        state.scrollToPosition?.let {
            binding.providerList.scrollToPosition(it)
            // The list gets its bottom padding after the first layout, which can push the row behind the navigation bar.
            binding.providerList.post { binding.providerList.scrollToPosition(it) }
            viewModel.onScrolledToSelected()
        }
    }

    private fun renderKeyPane(service: KeyService?) {
        binding.keyPane.isVisible = service != null && hasRoomForKeyPane
        if (service == null) return
        binding.keyPaneTitle.text = getString(R.string.set_up_service, service.title)
        val page = supportFragmentManager.findFragmentByTag(service.name)
        when {
            // Now, because a second render before a posted commit would add a second page.
            page == null && hasRoomForKeyPane -> {
                supportFragmentManager.commitNow { replace(R.id.key_content, KeyFragment.newInstance(service), service.name) }
            }

            page != null && page.isDetached == hasRoomForKeyPane -> {
                // A page without room gives up its view, and with it the ban on screenshots; its typed key stays.
                supportFragmentManager.commitNow { if (hasRoomForKeyPane) attach(page) else detach(page) }
            }
        }
    }

    private fun navigate(request: ProviderNavigation.Request) {
        when (request) {
            is ProviderNavigation.ShowInfo -> showProviderInfoBottomSheet(request.provider)
            is ProviderNavigation.ShowKeyPage -> showKeyPage(request.service)
            ProviderNavigation.Finish -> finishAfterTransition()
        }
        viewModel.onNavigationHandled(request)
    }

    private fun showKeyPage(service: KeyService) {
        if (hasRoomForKeyPane) viewModel.onKeyPaneOpened(service) else singleLaunchActivity(KeyActivity.intent(this, service))
    }

    private fun initRecycler() {
        binding.providerList.apply {
            layoutManager = LinearLayoutManager(this@ProviderActivity)
            adapter = providerAdapter
            itemAnimator = null
            addItemDecoration(
                SemItemDecoration(
                    this@ProviderActivity,
                    dividerRule = SELECTED { it is ProviderAdapter.ServiceViewHolder },
                    subHeaderRule = SELECTED { it is ProviderAdapter.HeaderViewHolder },
                    subHeaderCorners = { if (it.bindingAdapterPosition == 0) SubheaderCorners.BOTTOM else SubheaderCorners.BOTH },
                ),
            )
            enableCoreSeslFeatures()
        }
    }

    companion object {
        const val KEY_MODE = "providerScreenMode"
        private const val TAG = "ProviderActivity"
        private const val TWO_PANE_WIDTH_DP = 840

        fun intent(
            context: Context,
            mode: ProviderScreenMode,
        ): Intent = Intent(context, ProviderActivity::class.java).putExtra(KEY_MODE, mode.name)
    }
}
