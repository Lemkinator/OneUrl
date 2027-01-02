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
import android.graphics.Bitmap
import android.os.Bundle
import android.text.style.UnderlineSpan
import android.view.Menu
import android.view.MenuItem
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.SeslScrollable
import androidx.lifecycle.Lifecycle.State.RESUMED
import com.skydoves.bundler.bundleValue
import dagger.hilt.android.AndroidEntryPoint
import de.lemke.commonutils.ui.utils.BitmapExport
import de.lemke.commonutils.ui.utils.InAppReview
import de.lemke.commonutils.ui.utils.SingleLaunchResultLauncher
import de.lemke.commonutils.ui.utils.collectState
import de.lemke.commonutils.ui.utils.copyToClipboard
import de.lemke.commonutils.ui.utils.launchBitmapExport
import de.lemke.commonutils.ui.utils.onSingleLaunchClick
import de.lemke.commonutils.ui.utils.openURL
import de.lemke.commonutils.ui.utils.registerForSingleLaunchResult
import de.lemke.commonutils.ui.utils.shareText
import de.lemke.commonutils.ui.utils.showInAppReviewOnBack
import de.lemke.commonutils.ui.utils.showOnce
import de.lemke.commonutils.ui.utils.singleLaunch
import de.lemke.commonutils.ui.utils.singleLaunchActivity
import de.lemke.commonutils.ui.utils.singleLaunchMenuItem
import de.lemke.commonutils.ui.utils.toDocumentPick
import de.lemke.commonutils.ui.utils.toast
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.ActivityUrlBinding
import de.lemke.oneurl.domain.model.URL
import de.lemke.oneurl.domain.model.hasStatisticsPage
import de.lemke.oneurl.domain.urlEncode
import de.lemke.oneurl.domain.withHttps
import de.lemke.oneurl.ui.ProviderInfoBottomSheet.Companion.showProviderInfoBottomSheet
import de.lemke.oneurl.ui.QRBottomSheet.Companion.createQRBottomSheet
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import de.lemke.oneurl.ui.statistics.StatisticsActivity
import de.lemke.oneurl.ui.statistics.StatisticsUiState
import de.lemke.oneurl.ui.statistics.StatisticsViewModel
import dev.oneuiproject.oneui.app.AbsFloatingScrollActivity
import dev.oneuiproject.oneui.layout.ToolbarLayout
import dev.oneuiproject.oneui.utils.SearchHighlighter
import java.text.NumberFormat
import javax.inject.Inject
import de.lemke.commonutils.R as commonutilsR
import dev.oneuiproject.oneui.design.R as designR

@AndroidEntryPoint
class URLActivity : AbsFloatingScrollActivity() {
    @Inject
    lateinit var inAppReview: InAppReview

    private lateinit var binding: ActivityUrlBinding
    private val viewModel: URLViewModel by viewModels()
    private val qrViewModel: ShortURLQRCodeViewModel by viewModels()
    private val statisticsViewModel: StatisticsViewModel by viewModels()
    private lateinit var searchHighlighter: SearchHighlighter
    private var lastBoundShortURL: String? = null
    private var lastBoundQrCode: Bitmap? = null
    private val qrCode: Bitmap?
        get() = qrViewModel.state.value.qrCode
    private val exportQRCodeResultLauncher: SingleLaunchResultLauncher<Intent> =
        registerForSingleLaunchResult(StartActivityForResult()) { qrViewModel.onDocumentPicked(it.toDocumentPick()) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityUrlBinding.inflate(layoutInflater)
        setContentView(binding.root)
        showInAppReviewOnBack(inAppReview)
        searchHighlighter = SearchHighlighter(this)
        initQrControls()
        collectState()
        collectState(statisticsViewModel.state) { renderVisits(it) }
        collectState(qrViewModel.state) { bindQrCode() }
        collectState(qrViewModel.export) { renderQrControls() }
        collectState(qrViewModel.export, minActiveState = RESUMED) { onExport(it) }
        collectState(viewModel.exit, minActiveState = RESUMED) { if (it is UrlDetailExit.Reason) onExit(it) }
    }

    override fun onStart() {
        super.onStart()
        statisticsViewModel.onShown()
    }

    override fun getLayout(): ToolbarLayout = binding.root

    override fun getScrollingView(): SeslScrollable = binding.details

    override fun autoApplyBottomPadding(): Boolean = true

    override fun onCreateOptionsMenu(menu: Menu?): Boolean {
        menuInflater.inflate(R.menu.url_toolbar, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val longURL =
            viewModel.state.value.url
                ?.target
                ?.value
        val urlScanTemplate = longURL?.let { urlScanTemplateFor(item.itemId) }
        return when {
            longURL == null -> {
                false
            }

            urlScanTemplate == null -> {
                super.onOptionsItemSelected(item)
            }

            else -> {
                singleLaunchMenuItem { openURL(urlScanTemplate(longURL.urlEncode())) }
            }
        }
    }

    private fun urlScanTemplateFor(itemId: Int): ((encodedURL: String) -> String)? =
        when (itemId) {
            R.id.url_toolbar_norton_safe_web -> { encoded -> "https://safeweb.norton.com/report/show?url=$encoded" }

            R.id.url_toolbar_google_safe_browsing -> { encoded ->
                "https://transparencyreport.google.com/safe-browsing/search?url=$encoded"
            }

            R.id.url_toolbar_link_shield -> { encoded -> "https://linkshieldapi.com/?url=$encoded" }

            R.id.url_toolbar_malshare -> { encoded -> "https://malshare.com/search.php?query=$encoded" }

            R.id.url_toolbar_urlhaus -> { encoded -> "https://urlhaus.abuse.ch/browse.php?search=$encoded" }

            R.id.url_toolbar_kaspersky -> { encoded -> "https://opentip.kaspersky.com/$encoded/?tab=lookup" }

            else -> null
        }

    private fun collectState() =
        collectState(viewModel.state) { state ->
            val url = state.url ?: return@collectState
            if (url.shortURL != lastBoundShortURL) {
                lastBoundShortURL = url.shortURL
                bindURL(url)
                qrViewModel.load()
            }
            renderFavorite(url)
            bindQrCode()
        }

    private fun bindURL(url: URL) {
        val highlightText: String = bundleValue(KEY_HIGHLIGHT_TEXT, "")
        binding.root.setTitle(url.shortURL)
        binding.urlShortButton.text =
            searchHighlighter(url.shortURL, highlightText).apply {
                setSpan(UnderlineSpan(), 0, url.shortURL.length, 0)
            }
        binding.urlShortButton.onSingleLaunchClick { openURL(url.shortURL.withHttps()) }
        binding.urlShortButton.setOnLongClickListener { copyToClipboard(url.shortURL, "Short link") }
        binding.urlShortCopyButton.setOnClickListener { copyToClipboard(url.shortURL, "Short link") }
        binding.urlShortShareButton.onSingleLaunchClick { shareText(url.shortURL) }
        binding.urlLongButton.text =
            searchHighlighter(url.longURL, highlightText).apply {
                setSpan(UnderlineSpan(), 0, url.longURL.length, 0)
            }
        binding.urlLongButton.onSingleLaunchClick { url.target?.let { target -> openURL(target.value) } }
        binding.urlLongButton.setOnLongClickListener { copyToClipboard(url.longURL, "Link") }
        binding.urlLongShareButton.onSingleLaunchClick { shareText(url.longURL) }
        binding.urlTitleLayout.isVisible = url.title.isNotBlank()
        binding.urlTitleDivider.isVisible = url.title.isNotBlank()
        if (url.title.isNotBlank()) binding.urlTitleTextview.text = searchHighlighter(url.title, highlightText)
        binding.urlDescriptionLayout.isVisible = url.description.isNotBlank()
        binding.urlDescriptionDivider.isVisible = url.description.isNotBlank()
        if (url.description.isNotBlank()) binding.urlDescriptionTextview.text = searchHighlighter(url.description, highlightText)
        binding.urlAddedTextview.text = searchHighlighter(url.addedFormatMedium, highlightText)
        binding.urlVisitsLabel.setText(url.shortURLProvider.clickCountPeriod.labelRes)
        if (url.shortURLProvider.hasStatisticsPage) binding.urlVisitsRow.onSingleLaunchClick { openStatistics(url) }
        binding.urlVisitsRefreshButton.setOnClickListener { statisticsViewModel.refresh() }
        binding.bottomTipView.setOnLinkClickListener { copyToClipboard(url.shortURL, "Short link") }
        binding.urlBnv.menu
            .findItem(R.id.url_bnv_analytics)
            .isVisible = url.shortURLProvider.hasStatisticsPage || url.shortURLProvider.getAnalyticsURL(url.alias) != null
        binding.urlBnv.setOnItemSelectedListener { item -> handleBnvItemSelected(item, url) }
    }

    private fun initQrControls() {
        binding.urlQrImageview.onSingleLaunchClick { showQRBottomSheet() }
        binding.urlQrImageview.setOnLongClickListener { copyQRCode() }
        binding.urlQrSaveButton.onSingleLaunchClick { qrViewModel.onSave() }
        binding.urlQrShareButton.onSingleLaunchClick { qrViewModel.onShare() }
    }

    private fun bindQrCode() {
        if (qrCode === lastBoundQrCode) return
        lastBoundQrCode = qrCode
        binding.urlQrImageview.setImageBitmap(qrCode)
        renderQrControls()
    }

    private fun renderQrControls() {
        val hasQrCode = qrCode != null
        val exportIdle = qrViewModel.export.value != BitmapExport.Running
        binding.urlQrImageview.isEnabled = hasQrCode
        binding.urlQrImageview.isLongClickable = exportIdle
        binding.urlQrSaveButton.isEnabled = hasQrCode && exportIdle
        binding.urlQrShareButton.isEnabled = hasQrCode && exportIdle
    }

    private fun showQRBottomSheet() {
        val url = viewModel.state.value.url ?: return
        createQRBottomSheet(url.shortURL).showOnce(supportFragmentManager, QR_BOTTOM_SHEET_TAG)
    }

    private fun copyQRCode(): Boolean {
        if (qrCode == null) return false
        singleLaunch { qrViewModel.onCopy() }
        return true
    }

    private fun onExport(export: BitmapExport) {
        if (export is BitmapExport.Result && launchBitmapExport(export, exportQRCodeResultLauncher)) qrViewModel.onExportHandled(export)
    }

    private fun handleBnvItemSelected(
        item: MenuItem,
        url: URL,
    ): Boolean =
        when (item.itemId) {
            R.id.url_bnv_analytics -> {
                if (url.shortURLProvider.hasStatisticsPage) return singleLaunchMenuItem { openStatistics(url) }
                val analyticsURL = url.shortURLProvider.getAnalyticsURL(url.alias) ?: return false
                singleLaunchMenuItem { openURL(analyticsURL) }
            }

            R.id.url_bnv_provider_info -> {
                singleLaunchMenuItem { showProviderInfoBottomSheet(url.shortURLProvider) }
            }

            R.id.url_bnv_add_to_fav -> {
                viewModel.toggleFavorite()
                true
            }

            R.id.url_bnv_remove_from_fav -> {
                viewModel.toggleFavorite()
                true
            }

            R.id.url_bnv_delete -> {
                singleLaunchMenuItem {
                    AlertDialog
                        .Builder(this@URLActivity)
                        .setTitle(commonutilsR.string.commonutils_delete)
                        .setMessage(R.string.delete_url_message)
                        .setPositiveButton(commonutilsR.string.commonutils_delete) { _, _ -> viewModel.delete() }
                        .setNegativeButton(designR.string.oui_des_common_cancel, null)
                        .showOnce(DELETE_DIALOG_TAG)
                }
            }

            else -> {
                false
            }
        }

    private fun openStatistics(url: URL) =
        singleLaunchActivity(Intent(this, StatisticsActivity::class.java).putExtra(KEY_SHORT_URL, url.shortURL))

    private fun renderFavorite(url: URL) {
        binding.urlBnv.menu
            .findItem(R.id.url_bnv_add_to_fav)
            .isVisible = !url.favorite
        binding.urlBnv.menu
            .findItem(R.id.url_bnv_remove_from_fav)
            .isVisible = url.favorite
    }

    private fun renderVisits(state: StatisticsUiState) {
        val visitCount = state.statistics?.total
        binding.urlVisitsDivider.isVisible = visitCount != null
        binding.urlVisitsLayout.isVisible = visitCount != null
        if (visitCount != null) {
            binding.urlVisitsTextview.text = NumberFormat.getIntegerInstance(resources.configuration.locales[0]).format(visitCount)
        }
        renderVisitCountRefresh(state.isLoading)
    }

    private fun renderVisitCountRefresh(isRefreshing: Boolean) {
        binding.urlVisitsRefreshButton.isEnabled = !isRefreshing
        binding.urlVisitsRefreshButton.alpha = if (isRefreshing) DISABLED_ALPHA else 1f
        if (isRefreshing) {
            binding.urlVisitsRefreshButton.rotation = 0f
            binding.urlVisitsRefreshButton
                .animate()
                .rotationBy(-REFRESH_SPIN_DEGREES)
                .setDuration(REFRESH_SPIN_DURATION_MS)
                .interpolator = AccelerateDecelerateInterpolator()
        }
    }

    private fun onExit(reason: UrlDetailExit.Reason) {
        when (reason) {
            UrlDetailExit.NotFound -> {
                toast(R.string.error_url_not_found)
                finishAfterTransition()
            }

            UrlDetailExit.Deleted -> {
                inAppReview.showOrFinish(this)
            }
        }
        viewModel.onExitHandled(reason)
    }

    companion object {
        const val KEY_HIGHLIGHT_TEXT = "key_highlight_text"
        private const val QR_BOTTOM_SHEET_TAG = "qrBottomSheet"
        private const val DELETE_DIALOG_TAG = "deleteDialog"
        private const val REFRESH_SPIN_DEGREES = 1080f
        private const val REFRESH_SPIN_DURATION_MS = 2500L
        private const val DISABLED_ALPHA = 0.5f
    }
}
