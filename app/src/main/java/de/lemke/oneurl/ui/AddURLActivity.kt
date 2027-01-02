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

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.SeslScrollable
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.Lifecycle.State.RESUMED
import dagger.hilt.android.AndroidEntryPoint
import de.lemke.commonutils.ui.utils.collectState
import de.lemke.commonutils.ui.utils.copyToClipboard
import de.lemke.commonutils.ui.utils.onSingleLaunchClick
import de.lemke.commonutils.ui.utils.openURL
import de.lemke.commonutils.ui.utils.showOnce
import de.lemke.commonutils.ui.utils.singleLaunchActivity
import de.lemke.commonutils.ui.utils.toast
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.ActivityAddUrlBinding
import de.lemke.oneurl.domain.model.AliasConfig
import de.lemke.oneurl.domain.model.CleaningFeature
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.ProcessedURL
import de.lemke.oneurl.domain.model.RemovalReason
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.ui.ProviderInfoBottomSheet.Companion.showProviderInfoBottomSheet
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import dev.oneuiproject.oneui.app.AbsFloatingScrollActivity
import dev.oneuiproject.oneui.layout.ToolbarLayout
import dev.oneuiproject.oneui.widget.SwitchItemView
import de.lemke.commonutils.R as commonutilsR
import de.lemke.commonutils.android.R as commonutilsAndroidR
import dev.oneuiproject.oneui.design.R as oneuiDesignR

@AndroidEntryPoint
class AddURLActivity : AbsFloatingScrollActivity() {
    private lateinit var binding: ActivityAddUrlBinding
    private val providerRow by lazy { ProviderRow(binding.providerSelection) }
    private val viewModel: AddURLViewModel by viewModels()
    private var isInitialized = false
    private var renderedLink: ProcessedURL? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddUrlBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initFooterButton()
        focusAfterFirstLayout(binding.editTextURL, savedInstanceState)
        collectState()
        collectState(viewModel.outcome, minActiveState = RESUMED) { if (it is AddUrlOutcome.Result) onOutcome(it) }
    }

    override fun getLayout(): ToolbarLayout = binding.root

    override fun getScrollingView(): SeslScrollable = binding.form

    override fun autoApplyBottomPadding(): Boolean = true

    private fun collectState() =
        collectState(viewModel.state) { state ->
            if (!isInitialized) {
                isInitialized = true
                initViews(state)
            }
            updateProvider(state.selectedProvider)
            renderMissingKey(state.missingKey)
            renderCleaningSwitches(state.cleaningFeatures)
            renderCleanedLink(state.cleaned)
            renderLoadingState(state)
        }

    private fun onOutcome(result: AddUrlOutcome.Result) {
        when (result) {
            is AddUrlOutcome.AlreadyShortened -> {
                showAlreadyShortenedDialog(result.shortURL)
            }

            is AddUrlOutcome.Failed -> {
                showErrorDialog(result.error)
            }

            is AddUrlOutcome.Copy -> {
                copyToClipboard(result.shortURL, result.title)
                finishAfterTransition()
            }

            AddUrlOutcome.Saved -> {
                toast(R.string.url_added)
                finishAfterTransition()
            }
        }
        viewModel.onOutcomeHandled(result)
    }

    private fun initViews(state: AddUrlUiState) {
        binding.editTextURL.setText(state.initialURL)
        binding.editTextURL.selectAll()
        binding.editTextAlias.setText(state.initialAlias)
        binding.editTextDescription.setText(state.initialDescription)
        binding.editTextURL.addTextChangedListener { text -> viewModel.onLongURLChanged(text.toString()) }
        binding.editTextAlias.addTextChangedListener { text -> viewModel.onAliasChanged(text.toString()) }
        binding.editTextDescription.addTextChangedListener { text -> viewModel.onDescriptionChanged(text.toString()) }
        initCleaningSwitches()
        binding.providerSelection.onSingleLaunchClick { singleLaunchActivity(ProviderActivity.intent(this, ProviderScreenMode.Select)) }
    }

    private fun updateProvider(provider: ShorteningProvider) {
        providerRow.bind(provider) { showProviderInfoBottomSheet(provider) }
        binding.textInputLayoutAlias.isVisible = provider.aliasConfig != null
        val tipsCardInfo = provider.getTipsCardTitleAndInfo(this)
        if (tipsCardInfo != null) {
            binding.addUrlBottomTip.setTitle(tipsCardInfo.first)
            binding.addUrlBottomTip.setSummary(tipsCardInfo.second)
            binding.addUrlBottomTip.setLink(commonutilsR.string.commonutils_more_information) { openURL(provider.infoURL) }
            binding.addUrlBottomTip.isVisible = true
        } else {
            binding.addUrlBottomTip.isVisible = false
        }
    }

    private fun renderMissingKey(service: KeyService?) {
        binding.missingKey.isVisible = service != null
        if (service == null) return
        binding.missingKeyText.text = getString(R.string.service_needs_key, service.title)
        binding.missingKeySetUp.contentDescription = getString(R.string.set_up_service, service.title)
        binding.missingKeySetUp.onSingleLaunchClick { singleLaunchActivity(KeyActivity.intent(this, service)) }
    }

    private fun initCleaningSwitches() {
        CleaningFeature.entries.forEach { feature ->
            val row = switchRowOf(feature)
            // SwitchItemView keeps its switch clickable and focusable, which gives a screen reader a second item per row.
            row.findViewById<View>(oneuiDesignR.id.switch_widget).apply {
                isClickable = false
                isFocusable = false
            }
            row.setOnClickListener { viewModel.onCleaningSwitched(feature, row.isChecked) }
        }
    }

    private fun switchRowOf(feature: CleaningFeature): SwitchItemView =
        when (feature) {
            CleaningFeature.FindLinkInText -> binding.findLinkInTextSwitch
            CleaningFeature.UnwrapRedirects -> binding.unwrapRedirectsSwitch
            CleaningFeature.RemoveTracking -> binding.removeTrackingSwitch
            CleaningFeature.RemoveAffiliateCodes -> binding.removeAffiliateCodesSwitch
        }

    private fun renderCleaningSwitches(enabled: Set<CleaningFeature>) {
        CleaningFeature.entries.forEach { switchRowOf(it).isChecked = it in enabled }
    }

    private fun renderCleanedLink(cleaned: ProcessedURL?) {
        // A switch can change only what is crossed out, and setting a text again makes a screen reader read it again.
        if (cleaned == renderedLink) return
        renderedLink = cleaned
        if (cleaned != null) {
            // Both before the view shows: a hidden view sends no accessibility event.
            binding.cleanedLink.contentDescription = descriptionOf(cleaned)
            binding.cleanedLink.text = cleaned.toStyledText(getColor(R.color.removed_link_part))
        }
        binding.cleanedLink.isVisible = cleaned != null
    }

    /** A screen reader does not say that text is crossed out, so it gets the clean link and the names of the removed parts. */
    private fun descriptionOf(cleaned: ProcessedURL): String {
        val link = getString(R.string.cleaned_link, cleaned.result.value)
        val removed = getString(R.string.removed_parts, cleaned.removalReasons.joinToString { labelOf(it) })
        return "$link\n$removed"
    }

    private fun labelOf(reason: RemovalReason): String =
        when (reason) {
            RemovalReason.SurroundingText -> getString(R.string.removed_surrounding_text)
            is RemovalReason.Redirect -> getString(R.string.removed_redirect, reason.host)
            is RemovalReason.Parameter -> reason.name
        }

    private fun renderLoadingState(state: AddUrlUiState) {
        val loading = state.isLoading
        binding.addUrlFooterProgressText.text = if (loading) getString(state.loadingMessageRes) else ""
        binding.addUrlFooterProgress.isVisible = loading
        binding.addUrlFooterButton.isVisible = !loading
        binding.providerSelection.isEnabled = !loading
        binding.editTextURL.isEnabled = !loading
        CleaningFeature.entries.forEach { switchRowOf(it).isEnabled = !loading }
        binding.editTextAlias.isEnabled = !loading
        binding.editTextDescription.isEnabled = !loading
    }

    private fun initFooterButton() {
        if (resources.configuration.screenWidthDp < COMPACT_SCREEN_WIDTH_DP) {
            binding.addUrlFooterButton.layoutParams.width = MATCH_PARENT
        }
        binding.addUrlFooterButton.setOnClickListener { submit() }
    }

    private fun submit() {
        val longURLRaw = binding.editTextURL.text.toString()
        if (longURLRaw.isBlank()) {
            binding.editTextURL.error = getString(R.string.error_empty_url)
            return
        }
        val alias =
            binding.editTextAlias.text
                .toString()
                .trim()
        val provider = viewModel.state.value.selectedProvider
        val aliasConfig = provider.aliasConfig
        if (alias.isNotBlank() && aliasConfig != null && !isAliasValid(alias, aliasConfig)) return
        viewModel.submit(longURLRaw, alias, binding.editTextDescription.text.toString())
    }

    private fun isAliasValid(
        alias: String,
        config: AliasConfig,
    ): Boolean =
        when {
            config.aliasLength(alias) < config.minAliasLength -> {
                binding.editTextAlias.error =
                    resources.getQuantityString(R.plurals.error_alias_too_short, config.minAliasLength, config.minAliasLength)
                false
            }

            config.aliasLength(alias) > config.maxAliasLength -> {
                binding.editTextAlias.error = getString(R.string.error_alias_too_long, config.maxAliasLength)
                false
            }

            !config.isAliasValid(alias) -> {
                binding.editTextAlias.error = getString(R.string.error_invalid_alias_allowed_characters, config.allowedAliasCharacters)
                false
            }

            else -> {
                true
            }
        }

    private fun showAlreadyShortenedDialog(shortURL: String) {
        AlertDialog
            .Builder(this)
            .setTitle(commonutilsAndroidR.string.commonutils_error)
            .setMessage(R.string.error_url_already_exists)
            .setNeutralButton(commonutilsAndroidR.string.commonutils_ok, null)
            .setPositiveButton(R.string.to_url) { _, _ ->
                singleLaunchActivity(Intent(this, URLActivity::class.java).putExtra(KEY_SHORT_URL, shortURL))
            }.showOnce(ALREADY_SHORTENED_DIALOG_TAG)
    }

    private fun showErrorDialog(error: GenerateURLError) {
        AlertDialog
            .Builder(this)
            .setNeutralButton(commonutilsAndroidR.string.commonutils_ok, null)
            .apply { configureFor(error) }
            .showOnce(ERROR_DIALOG_TAG)
    }

    companion object {
        private const val COMPACT_SCREEN_WIDTH_DP = 360
        private const val ALREADY_SHORTENED_DIALOG_TAG = "alreadyShortenedDialog"
        private const val ERROR_DIALOG_TAG = "errorDialog"
    }
}
