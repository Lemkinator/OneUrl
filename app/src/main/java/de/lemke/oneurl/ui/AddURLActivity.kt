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

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
import android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.SeslScrollable
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.Lifecycle.State.RESUMED
import com.google.android.material.textfield.TextInputLayout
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
import de.lemke.oneurl.domain.model.CleaningFeature
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.ProcessedURL
import de.lemke.oneurl.domain.model.RemovalReason
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.ui.AddURLViewModel.Companion.KEY_URL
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
    private val inputLayouts by lazy {
        listOf(
            binding.textInputLayoutURL,
            binding.textInputLayoutAlias,
            binding.textInputLayoutDescription,
        )
    }
    private var isInitialized = false
    private var renderedLink: ProcessedURL? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddUrlBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initFooterButton()
        if (intent.hasExtra(KEY_URL)) {
            window.setSoftInputMode(SOFT_INPUT_STATE_HIDDEN or (window.attributes.softInputMode and SOFT_INPUT_MASK_ADJUST))
        } else {
            focusAfterFirstLayout(binding.editTextURL, savedInstanceState)
        }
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
            binding.pasteButton.isVisible = state.isLinkEmpty
            renderLoadingState(state)
            renderInputErrors(state)
        }

    private fun onOutcome(result: AddUrlOutcome.Result) {
        when (result) {
            is AddUrlOutcome.AlreadyShortened -> {
                showAlreadyShortenedDialog(result.shortURL)
            }

            AddUrlOutcome.InputRejected -> {
                focusRejectedField()
            }

            is AddUrlOutcome.Failed -> {
                showErrorDialog(result)
            }

            is AddUrlOutcome.Copy -> {
                copyToClipboard(result.shortURL, result.title)
                finishAfterTransition()
            }

            AddUrlOutcome.Saved -> {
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
        binding.pasteButton.setOnClickListener { paste() }
        binding.form.viewTreeObserver.addOnGlobalFocusChangeListener { _, _ -> revealFocusedFieldAfterLayout() }
        binding.form.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) revealFocusedFieldAfterLayout()
        }
        initCleaningSwitches()
        binding.providerSelection.onSingleLaunchClick { selectProvider() }
    }

    private fun selectProvider() {
        singleLaunchActivity(ProviderActivity.intent(this, ProviderScreenMode.Select))
    }

    private fun revealFocusedFieldAfterLayout() {
        binding.form.post(::revealFocusedField)
    }

    /** With the keyboard open in landscape less than one field stays free, and One UI then leaves the field under a bar or off the page. */
    private fun revealFocusedField() {
        val field = inputLayouts.firstOrNull { it.hasFocus() } ?: return
        val belowButtonTop = field.bottomInWindow() - binding.addUrlFooterContainer.topInWindow()
        val belowPageTop = field.topInWindow() - binding.form.topInWindow()
        binding.form.scrollBy(0, belowButtonTop.coerceAtLeast(belowPageTop.coerceAtMost(0)))
    }

    private fun View.topInWindow(): Int = IntArray(2).also(::getLocationInWindow)[1]

    private fun View.bottomInWindow(): Int = topInWindow() + height

    private fun paste() {
        val text = clipboardText()
        if (text.isNullOrBlank()) {
            toast(R.string.nothing_to_paste)
        } else {
            binding.editTextURL.setText(text)
            binding.editTextURL.setSelection(binding.editTextURL.length())
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private fun clipboardText(): String? =
        try {
            getSystemService(ClipboardManager::class.java).primaryClip?.run { getItemAt(0).coerceToText(this@AddURLActivity).toString() }
        } catch (e: Exception) {
            Log.e(TAG, "could not read the clipboard", e)
            null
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
        viewModel.submit(
            longURLRaw = binding.editTextURL.text.toString(),
            alias = binding.editTextAlias.text.toString(),
            description = binding.editTextDescription.text.toString(),
        )
    }

    private fun focusRejectedField() {
        val state = viewModel.state.value
        when {
            state.linkError != null -> binding.editTextURL.requestFocus()
            state.aliasError != null -> binding.editTextAlias.requestFocus()
        }
    }

    private fun renderInputErrors(state: AddUrlUiState) {
        binding.textInputLayoutURL.showError(state.linkError?.text(resources))
        binding.textInputLayoutAlias.showError(state.aliasError?.text(resources))
    }

    private fun TextInputLayout.showError(text: String?) {
        error = text
        // An enabled error keeps an empty line below the field.
        isErrorEnabled = text != null
    }

    private fun showAlreadyShortenedDialog(shortURL: String) {
        AlertDialog
            .Builder(this)
            .setTitle(R.string.error_url_already_exists)
            .setNeutralButton(commonutilsAndroidR.string.commonutils_ok, null)
            .setPositiveButton(R.string.to_url) { _, _ ->
                singleLaunchActivity(Intent(this, URLActivity::class.java).putExtra(KEY_SHORT_URL, shortURL))
            }.showOnce(ALREADY_SHORTENED_DIALOG_TAG)
    }

    private fun showErrorDialog(failure: AddUrlOutcome.Failed) {
        AlertDialog
            .Builder(this)
            .apply { configureFor(failure, onChangeProvider = ::selectProvider, onTryAgain = ::submit) }
            .showOnce(ERROR_DIALOG_TAG)
    }

    companion object {
        private const val TAG = "AddURLActivity"
        private const val COMPACT_SCREEN_WIDTH_DP = 360
        private const val ALREADY_SHORTENED_DIALOG_TAG = "alreadyShortenedDialog"
        private const val ERROR_DIALOG_TAG = "errorDialog"
    }
}
