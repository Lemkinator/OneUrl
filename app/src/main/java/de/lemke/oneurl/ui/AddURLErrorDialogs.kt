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

internal fun AlertDialog.Builder.configureFor(error: GenerateURLError) {
    when (error) {
        GenerateURLError.NoInternet -> configureNoInternet()
        is GenerateURLError.BlacklistedURL -> configureBlacklisted(error)
        is GenerateURLError.ServiceTemporarilyUnavailable -> configureServiceUnavailable(error)
        is GenerateURLError.Custom -> configureProviderError(error.statusCode, error.customMessage)
        is GenerateURLError.Unknown -> configureProviderError(error.statusCode, providerText = null)
        GenerateURLError.RateLimitExceeded -> configureSimpleProviderError(R.string.error_rate_limit_exceeded)
        GenerateURLError.AliasAlreadyExists -> configureSimpleError(R.string.error_alias_already_exists)
        GenerateURLError.InvalidURL -> configureSimpleError(R.string.error_invalid_url)
        is GenerateURLError.URLTooLong -> configureURLTooLong(error)
        is GenerateURLError.Timeout -> configureTimeout(error)
        GenerateURLError.InvalidAlias -> configureSimpleError(R.string.error_invalid_alias)
        GenerateURLError.InvalidURLOrAlias -> configureSimpleError(R.string.error_invalid_url_or_alias)
        GenerateURLError.ServiceOffline -> configureSimpleError(R.string.error_service_offline)
        is GenerateURLError.KeyMissing -> configureKeyError(error.service, R.string.error_key_missing, R.string.set_up)
        is GenerateURLError.KeyRejected -> configureKeyError(error.service, R.string.error_key_rejected, R.string.manage_api_key)
    }
}

private fun AlertDialog.Builder.configureSimpleError(
    @StringRes messageRes: Int,
) {
    setTitle(commonutilsAndroidR.string.commonutils_error)
    setMessage(messageRes)
}

private fun AlertDialog.Builder.configureKeyError(
    service: KeyService,
    @StringRes messageRes: Int,
    @StringRes keyPageLabel: Int,
) {
    setTitle(commonutilsAndroidR.string.commonutils_error)
    setMessage(this.context.getString(messageRes, service.title))
    setPositiveButton(keyPageLabel) { _, _ -> this.context.singleLaunchActivity(KeyActivity.intent(this.context, service)) }
    setNegativeButton(R.string.other_provider) { _, _ ->
        this.context.singleLaunchActivity(ProviderActivity.intent(this.context, ProviderScreenMode.Select))
    }
}

private fun AlertDialog.Builder.configureSimpleProviderError(
    @StringRes messageRes: Int,
) {
    setTitle(commonutilsAndroidR.string.commonutils_error)
    setProviderErrorMessage(this.context.getString(messageRes))
}

private fun AlertDialog.Builder.configureURLTooLong(error: GenerateURLError.URLTooLong) {
    setTitle(commonutilsAndroidR.string.commonutils_error)
    setMessage(
        this.context.resources.getQuantityString(R.plurals.error_url_too_long, error.maxLength, error.providerName, error.maxLength),
    )
}

private fun AlertDialog.Builder.configureTimeout(error: GenerateURLError.Timeout) {
    setTitle(commonutilsAndroidR.string.commonutils_error)
    setMessage(this.context.getString(R.string.error_timeout, error.providerName))
}

private fun AlertDialog.Builder.configureNoInternet() {
    setTitle(R.string.no_internet)
    setMessage(R.string.no_internet_text)
    setPositiveButton(commonutilsR.string.commonutils_settings) { _, _ ->
        try {
            this.context.singleLaunchActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            Log.e("AddURLErrorDialogs", "could not open wireless settings", e)
            this.context.toast(commonutilsAndroidR.string.commonutils_error)
        }
    }
}

private fun AlertDialog.Builder.configureBlacklisted(error: GenerateURLError.BlacklistedURL) {
    setTitle(commonutilsAndroidR.string.commonutils_error)
    setMessage(error.message ?: this.context.getString(R.string.error_blacklisted_url))
    if (error.urlhausLink != null) setPositiveButton(R.string.url_safety_urlhaus) { _, _ -> this.context.openURL(error.urlhausLink) }
    if (error.virustotalLink != null) {
        setNegativeButton(R.string.url_safety_virustotal) { _, _ -> this.context.openURL(error.virustotalLink) }
    }
}

private fun AlertDialog.Builder.configureServiceUnavailable(error: GenerateURLError.ServiceTemporarilyUnavailable) {
    setTitle(R.string.error_service_unavailable)
    setProviderErrorMessage(this.context.getString(R.string.error_service_unavailable_text))
    setPositiveButton(commonutilsR.string.commonutils_more_information) { _, _ -> this.context.openURL(error.providerBaseURL) }
}

private fun AlertDialog.Builder.configureProviderError(
    statusCode: Int?,
    providerText: String?,
) {
    setTitle(
        when (statusCode) {
            null -> this.context.getString(commonutilsAndroidR.string.commonutils_error)
            in HTTP_STATUS_RANGE -> this.context.getString(R.string.error_with_http_status, statusCode)
            else -> this.context.getString(R.string.error_with_code, statusCode)
        },
    )
    setProviderErrorMessage(
        providerText.orEmpty().trim().takeIf(String::isShortPlainText) ?: this.context.getString(statusMessageRes(statusCode)),
    )
}

private fun AlertDialog.Builder.setProviderErrorMessage(message: String) {
    setMessage("$message\n${this.context.getString(R.string.error_try_another_provider)}")
}

private fun String.isShortPlainText(): Boolean = isNotEmpty() && length <= MAX_PROVIDER_TEXT_LENGTH && none { it in MARKUP_AND_LINE_BREAKS }

private fun statusMessageRes(statusCode: Int?): Int =
    when (statusCode) {
        HttpStatusCode.BAD_REQUEST -> R.string.error_request_rejected
        HttpStatusCode.UNAUTHORIZED, HttpStatusCode.FORBIDDEN -> R.string.error_access_refused
        HttpStatusCode.NOT_FOUND -> R.string.error_provider_cannot_handle_requests
        HttpStatusCode.TOO_MANY_REQUESTS -> R.string.error_rate_limit_exceeded
        in SERVER_ERROR_RANGE -> R.string.error_service_unavailable_text
        else -> R.string.error_unknown
    }
