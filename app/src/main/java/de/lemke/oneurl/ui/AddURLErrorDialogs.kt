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

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import de.lemke.commonutils.ui.utils.openURL
import de.lemke.commonutils.ui.utils.singleLaunchActivity
import de.lemke.commonutils.ui.utils.toast
import de.lemke.oneurl.R
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.HttpStatusCode
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.commonutils.R as commonutilsR
import de.lemke.commonutils.android.R as commonutilsAndroidR

private const val MAX_PROVIDER_TEXT_LENGTH = 150
private const val MARKUP_AND_LINE_BREAKS = "<{[\r\n\u0085\u2028\u2029"
private const val MIN_HTTP_STATUS = 100
private const val MAX_HTTP_STATUS = 599
private val HTTP_STATUS_RANGE = MIN_HTTP_STATUS..MAX_HTTP_STATUS
private val SERVER_ERROR_RANGE = HttpStatusCode.INTERNAL_SERVER_ERROR..MAX_HTTP_STATUS

/** What happened, as a [title] that takes the name of the provider, and what to do next. */
private class FailureTexts(
    @StringRes val title: Int,
    @StringRes val advice: Int = R.string.error_advice_try_again,
    val reason: String? = null,
    val statusCode: Int? = null,
)

internal fun AlertDialog.Builder.configureFor(
    failure: AddUrlOutcome.Failed,
    onChangeProvider: () -> Unit,
    onTryAgain: () -> Unit,
) {
    val error = failure.error
    if (error is GenerateURLError.BlacklistedURL && error.message != null) {
        configureReportedLink(error)
        return
    }
    configureTexts(failure.providerName, context.textsOf(error, failure.providerName))
    when (error) {
        is GenerateURLError.KeyMissing -> setKeyPageButton(R.string.set_up, error.service)
        is GenerateURLError.KeyRejected -> setKeyPageButton(R.string.manage_api_key, error.service)
        else -> setPositiveButton(R.string.try_again) { _, _ -> onTryAgain() }
    }
    if (error == GenerateURLError.NoInternet) {
        setNegativeButton(commonutilsR.string.commonutils_settings) { _, _ -> context.openWirelessSettings() }
    } else {
        setNegativeButton(R.string.change_provider) { _, _ -> onChangeProvider() }
    }
}

private fun AlertDialog.Builder.setKeyPageButton(
    @StringRes label: Int,
    service: KeyService,
) {
    setPositiveButton(label) { _, _ -> this.context.singleLaunchActivity(KeyActivity.intent(this.context, service)) }
}

private fun Context.openWirelessSettings() {
    try {
        singleLaunchActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
    } catch (e: ActivityNotFoundException) {
        Log.e("AddURLErrorDialogs", "could not open wireless settings", e)
        toast(commonutilsAndroidR.string.commonutils_error)
    }
}

private fun AlertDialog.Builder.configureReportedLink(error: GenerateURLError.BlacklistedURL) {
    setTitle(R.string.error_link_reported)
    setMessage(error.message)
    setNeutralButton(commonutilsAndroidR.string.commonutils_ok, null)
    if (error.urlhausLink != null) setPositiveButton(R.string.url_safety_urlhaus) { _, _ -> this.context.openURL(error.urlhausLink) }
    if (error.virustotalLink != null) {
        setNegativeButton(R.string.url_safety_virustotal) { _, _ -> this.context.openURL(error.virustotalLink) }
    }
}

private fun AlertDialog.Builder.configureTexts(
    providerName: String,
    texts: FailureTexts,
) {
    setTitle(context.getString(texts.title, providerName))
    setMessage(
        listOfNotNull(texts.reason, context.getString(texts.advice), texts.statusCode?.let(context::codeText)).joinToString("\n"),
    )
}

private fun Context.textsOf(
    error: GenerateURLError.ServiceError,
    providerName: String,
): FailureTexts =
    when (error) {
        GenerateURLError.NoInternet -> FailureTexts(R.string.no_internet, R.string.entries_kept)
        is GenerateURLError.Timeout -> unansweredTexts(R.string.error_not_responding)
        GenerateURLError.ServiceOffline -> unansweredTexts(R.string.error_unreachable, R.string.error_advice_connection)
        is GenerateURLError.ServiceTemporarilyUnavailable -> FailureTexts(R.string.error_service_unavailable)
        GenerateURLError.RateLimitExceeded -> FailureTexts(R.string.error_limit_reached, R.string.error_advice_wait)
        GenerateURLError.InvalidURL -> FailureTexts(R.string.error_link_not_accepted, R.string.error_advice_check_link)
        GenerateURLError.InvalidURLOrAlias -> FailureTexts(R.string.error_input_not_accepted, R.string.error_advice_without_alias)
        is GenerateURLError.BlacklistedURL -> FailureTexts(R.string.error_link_blocked, R.string.error_advice_change_provider)
        is GenerateURLError.KeyMissing -> keyTexts(R.string.error_key_missing, error.service)
        is GenerateURLError.KeyRejected -> keyTexts(R.string.error_key_rejected, error.service)
        is GenerateURLError.Custom -> statusTexts(error.statusCode, replyOf(providerName, error.customMessage))
        is GenerateURLError.Unknown -> statusTexts(error.statusCode, reason = null)
    }

/** The request may have arrived: Volley reports a connection that drops after sending like one that never opened. */
private fun Context.unansweredTexts(
    @StringRes title: Int,
    @StringRes advice: Int = R.string.error_advice_try_again,
): FailureTexts = FailureTexts(title, advice, getString(R.string.error_may_exist))

private fun Context.keyTexts(
    @StringRes reason: Int,
    service: KeyService,
): FailureTexts = FailureTexts(R.string.error_not_shortened, R.string.entries_kept, getString(reason, service.title))

private fun statusTexts(
    statusCode: Int?,
    reason: String?,
): FailureTexts =
    when (statusCode) {
        HttpStatusCode.TOO_MANY_REQUESTS -> {
            FailureTexts(R.string.error_limit_reached, R.string.error_advice_wait, reason, statusCode)
        }

        HttpStatusCode.NOT_FOUND, in SERVER_ERROR_RANGE -> {
            FailureTexts(R.string.error_service_unavailable, reason = reason, statusCode = statusCode)
        }

        else -> {
            FailureTexts(R.string.error_not_shortened, reason = reason, statusCode = statusCode)
        }
    }

private fun Context.replyOf(
    providerName: String,
    reply: String,
): String? = reply.trim().takeIf(String::isShortPlainText)?.let { getString(R.string.error_reply, providerName, it) }

private fun Context.codeText(statusCode: Int): String =
    getString(if (statusCode in HTTP_STATUS_RANGE) R.string.error_http_status else R.string.error_code, statusCode)

private fun String.isShortPlainText(): Boolean = isNotEmpty() && length <= MAX_PROVIDER_TEXT_LENGTH && none { it in MARKUP_AND_LINE_BREAKS }
