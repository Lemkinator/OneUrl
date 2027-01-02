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

import android.os.Bundle
import android.text.InputFilter
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.format.DateFormat
import android.view.View
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.inputmethod.EditorInfo.IME_ACTION_DONE
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.addTextChangedListener
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import de.lemke.commonutils.ui.utils.collectState
import de.lemke.commonutils.ui.utils.onSingleLaunchClick
import de.lemke.commonutils.ui.utils.openURL
import de.lemke.commonutils.ui.utils.showOnce
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.FragmentKeyBinding
import de.lemke.oneurl.databinding.ViewKeyStepBinding
import de.lemke.oneurl.domain.model.KeyService
import dev.oneuiproject.oneui.ktx.hideSoftInput
import java.util.Date
import dev.oneuiproject.oneui.design.R as designR

/** Explains how to get the API key of a [KeyService] and takes, checks, replaces or removes it. The host scrolls it. */
@AndroidEntryPoint
class KeyFragment : Fragment(R.layout.fragment_key) {
    private val viewModel: KeyViewModel by viewModels()

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentKeyBinding.bind(view)
        binding.bindGuide(viewModel.service)
        binding.bindInput()
        collectState(viewModel.state) { binding.render(it) }
    }

    override fun onDestroyView() {
        hideFromScreenshots(false)
        super.onDestroyView()
    }

    private fun FragmentKeyBinding.bindGuide(service: KeyService) {
        ViewCompat.setAccessibilityHeading(keyGuideTitle, true)
        keyGuideReason.setText(service.reason)
        resources.getTextArray(service.steps).forEachIndexed { index, step ->
            val row = ViewKeyStepBinding.inflate(layoutInflater, keySteps, true)
            row.keyStepNumber.text = String.format(resources.configuration.locales[0], "%d", index + 1)
            row.keyStepText.text = step
            ViewCompat.setScreenReaderFocusable(row.root, true)
        }
        openKeyPage.text = getString(R.string.open_service_page, service.title)
        openKeyPage.onSingleLaunchClick { openURL(service.keyPageURL) }
    }

    private fun FragmentKeyBinding.bindInput() {
        keyInput.filters += WhitespaceFilter
        keyInput.addTextChangedListener { viewModel.onKeyTyped(it.toString()) }
        keyInput.setOnEditorActionListener { _, action, _ -> (action == IME_ACTION_DONE).also { if (it) check() } }
        pasteKey.setOnClickListener { viewModel.onPaste(requireContext().clipboardText().orEmpty()) }
        checkKey.setOnClickListener { check() }
        checkKeyAgain.setOnClickListener { check() }
        cancelReplace.setOnClickListener { viewModel.onCancelReplace() }
        replaceKey.setOnClickListener { viewModel.onReplace() }
        removeKey.onSingleLaunchClick { showRemoveDialog() }
    }

    private fun FragmentKeyBinding.check() {
        hideSoftInput()
        viewModel.onCheck()
    }

    private fun showRemoveDialog() {
        AlertDialog
            .Builder(requireContext())
            .setTitle(R.string.remove_key_title)
            .setMessage(getString(R.string.remove_key_message, viewModel.service.title))
            .setNegativeButton(designR.string.oui_des_common_cancel, null)
            .setPositiveButton(R.string.remove) { _, _ -> viewModel.onRemove() }
            .showOnce(REMOVE_DIALOG_TAG)
    }

    private fun FragmentKeyBinding.render(state: KeyUiState) {
        val editing = state as? KeyUiState.Editing
        // Digital assistants read hidden fields too, so the key goes before the ban on screenshots does.
        if (editing == null) keyInput.setText("")
        hideFromScreenshots(editing != null)
        val needsKey = editing != null && editing.savedKey == null
        keyGuideTitle.text = getString(if (needsKey) R.string.service_needs_key else R.string.service_key, viewModel.service.title)
        keyCard.isVisible = state != KeyUiState.Loading
        keyEditor.isVisible = editing != null
        savedKey.isVisible = state is KeyUiState.Saved
        val wasChecked = editing?.problem?.followsCheck == true
        checkKey.isVisible = editing != null && !wasChecked
        checkKeyAgain.isVisible = wasChecked
        if (editing != null) renderEditor(editing)
        if (state is KeyUiState.Saved) renderSavedKey(state)
    }

    /** Keeps the readable key out of screenshots and the picture in the recent apps. */
    private fun hideFromScreenshots(hide: Boolean) {
        requireActivity().window.setFlags(if (hide) FLAG_SECURE else 0, FLAG_SECURE)
    }

    private fun FragmentKeyBinding.renderEditor(state: KeyUiState.Editing) {
        if (keyInput.text.toString() != state.text) {
            keyInput.setText(state.text)
            keyInput.setSelection(state.text.length)
        }
        keyInput.isEnabled = !state.isChecking
        pasteKey.isVisible = state.text.isEmpty()
        keyInputLayout.error = state.problem?.let { getString(it.text, viewModel.service.title) }
        // An enabled error keeps an empty line below the field.
        keyInputLayout.isErrorEnabled = state.problem != null
        keyHint.isVisible = state.problem == null
        keyHint.setText(if (state.savedKey != null) R.string.key_kept_until_replaced else R.string.key_stays_on_device)
        cancelReplace.isVisible = state.savedKey != null
        cancelReplace.isEnabled = !state.isChecking
        checkKey.isEnabled = !state.isChecking
        checkKey.setText(if (state.isChecking) R.string.checking_key else R.string.check_and_save)
    }

    private fun FragmentKeyBinding.renderSavedKey(state: KeyUiState.Saved) {
        savedKeyText.text = getString(R.string.hidden_key, state.ending).trim()
        savedKeyText.contentDescription =
            if (state.ending.isEmpty()) getString(R.string.key_saved_spoken) else getString(R.string.key_ends_with, state.ending)
        savedKeyState.text =
            when (state.checkedAt) {
                null -> getString(R.string.key_saved)
                else -> getString(R.string.key_works, DateFormat.getTimeFormat(requireContext()).format(Date.from(state.checkedAt)))
            }
        keyNotRemoved.isVisible = state.removeFailed
    }

    companion object {
        private const val REMOVE_DIALOG_TAG = "removeKeyDialog"

        fun newInstance(service: KeyService): KeyFragment =
            KeyFragment().apply { arguments = bundleOf(KeyViewModel.KEY_SERVICE to service.name) }
    }
}

private object WhitespaceFilter : InputFilter {
    override fun filter(
        source: CharSequence,
        start: Int,
        end: Int,
        dest: Spanned,
        dstart: Int,
        dend: Int,
    ): CharSequence? {
        // The copy constructor drops NoCopySpans such as the keyboard's composing span; append keeps them.
        val kept = SpannableStringBuilder().append(source, start, end)
        for (index in kept.indices.reversed()) {
            if (kept[index].isWhitespace()) kept.delete(index, index + 1)
        }
        return if (kept.length == end - start) null else kept
    }
}
