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

package de.lemke.oneurl.domain.model

import android.content.Context
import android.util.Log
import com.android.volley.NoConnectionError
import com.android.volley.Request
import com.android.volley.VolleyError
import com.android.volley.toolbox.StringRequest
import de.lemke.oneurl.R
import de.lemke.oneurl.data.VolleyQueue

/*
https://da.gd/help
example: https://da.gd/shorten?url=http://some_long_url&shorturl=slug

errors:
400: Long URL cannot be empty                           //should not happen, checked before
400: Long URL must have http:// or https:// scheme.     //should not happen, checked before
400: Long URL is not a valid URL.
400: Short URL already taken. Pick a different one.
400: Custom short URL contained invalid characters.     //should not happen, checked before
 */

object Dagd : OpenProvider {
    private const val MAX_ALIAS_LENGTH = 10

    override val name = "da.gd"
    override val features = setOf(ProviderFeature.PreviewPage, ProviderFeature.Statistics)
    override val baseURL = "https://da.gd"
    override val apiURL = "$baseURL/shorten"
    override val aliasConfig =
        object : AliasConfig {
            override val minAliasLength = 0
            override val maxAliasLength = MAX_ALIAS_LENGTH
            override val allowedAliasCharacters = "a-z, A-Z, 0-9, _"

            override fun isAliasValid(alias: String) = alias.matches(Regex("[a-zA-Z0-9_]+"))
        }

    override fun getInfoContents(context: Context): List<ProviderInfo> =
        listOf(
            ProviderInfo(
                dev.oneuiproject.oneui.R.drawable.ic_oui_confirm_before_next_action,
                context.getString(R.string.redirect_hint),
                context.getString(R.string.redirect_hint_text_dagd),
            ),
            ProviderInfo(
                dev.oneuiproject.oneui.R.drawable.ic_oui_pen_drawing,
                context.getString(R.string.alias),
                context.getString(
                    R.string.alias_text,
                    aliasConfig.minAliasLength,
                    aliasConfig.maxAliasLength,
                    aliasConfig.allowedAliasCharacters,
                ),
            ),
            ProviderInfo(
                dev.oneuiproject.oneui.R.drawable.ic_oui_report,
                context.getString(R.string.statistics),
                context.getString(R.string.statistics_dagd),
            ),
        )

    override fun getAnalyticsURL(alias: String) = "$baseURL/stats/$alias"

    override fun getCreateRequest(
        queue: VolleyQueue,
        longURL: TargetURL,
        alias: String,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ): StringRequest {
        val tag = "CreateRequest_create_$name"
        val url = apiRequestURL(apiURL, "url" to longURL.value, "shorturl" to alias.takeIf { it.isNotBlank() })
        Log.d(tag, "start request")
        return StringRequest(
            Request.Method.GET,
            url,
            { response ->
                if (response.startsWith("https://da.gd")) {
                    val shortURL = response.trim()
                    successCallback(shortURL)
                } else {
                    Log.e(tag, "error, response does not start with https://da.gd")
                    errorCallback(GenerateURLError.Unknown(HttpStatusCode.OK))
                }
            },
            { error ->
                Log.e(tag, "error: ${error.javaClass.simpleName}, status: ${error.networkResponse?.statusCode}")
                val generateURLError = toGenerateURLError(error)
                if (generateURLError == GenerateURLError.AliasAlreadyExists && alias.isNotBlank()) {
                    queue.add(takenAliasRequest(longURL, alias, successCallback, errorCallback))
                } else {
                    errorCallback(generateURLError)
                }
            },
        )
    }

    /**
     * Succeeds when the taken [alias] already leads to [longURL]. da.gd can ban an IP for lookups of links that do not exist, so this
     * is only for an alias da.gd reported as taken.
     */
    private fun takenAliasRequest(
        longURL: TargetURL,
        alias: String,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ): StringRequest {
        val tag = "CreateRequest_check_$name"
        Log.d(tag, "start request")
        return StringRequest(
            Request.Method.GET,
            "$baseURL/coshorten/$alias",
            { response ->
                if (TargetURL.from(response)?.canonical == longURL.canonical) {
                    Log.d(tag, "shortURL already exists (but is not in local db)")
                    successCallback("$baseURL/$alias")
                } else {
                    Log.e(tag, "error, shortURL already exists, but has different longURL")
                    errorCallback(GenerateURLError.AliasAlreadyExists)
                }
            },
            { error ->
                Log.w(tag, "error: ${error.javaClass.simpleName}, status: ${error.networkResponse?.statusCode}")
                errorCallback(GenerateURLError.AliasAlreadyExists)
            },
        )
    }

    private fun toGenerateURLError(error: VolleyError): GenerateURLError {
        val statusCode = error.networkResponse?.statusCode
        val data = error.responseBody
        return when {
            error is NoConnectionError -> GenerateURLError.ServiceOffline
            statusCode == null -> error.errorWithoutResponse(name)
            data.isBlank() -> GenerateURLError.Unknown(statusCode)
            data.contains("Long URL cannot be empty", true) -> GenerateURLError.InvalidURL
            data.contains("Long URL must have http:// or https://", true) -> GenerateURLError.InvalidURL
            data.contains("Long URL is not a valid URL", true) -> GenerateURLError.InvalidURL
            data.contains("Short URL already taken", true) -> GenerateURLError.AliasAlreadyExists
            data.contains("Custom short URL contained invalid", true) -> GenerateURLError.InvalidAlias
            else -> GenerateURLError.Custom(statusCode, data)
        }
    }
}
