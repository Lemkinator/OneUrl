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
import com.android.volley.ParseError
import com.android.volley.VolleyError
import com.android.volley.toolbox.JsonObjectRequest
import de.lemke.oneurl.R
import org.json.JSONObject

/*
https://t.ly/docs
POST https://api.t.ly/api/v1/link/shorten
{
  "long_url":"https://example.com",
  "domain":"https://ibit.ly/"
}
A key works with t.ly, shorturl.ly, ibit.ly, jpeg.ly and the own domains of the account.

errors:
401 { "message": "API key is not valid." }
422 {
  "message": "The long url field is required.",
  "errors": {
    "long_url": [
      "The long url field is required."
    ]
  }
}
429 { "message": "Your account has reached its monthly short link limit. Upgrade your plan to create more short links." }
 */
sealed class Tly : KeyedProvider {
    abstract val domain: String
    final override val group = "t.ly"
    final override val baseURL = "https://t.ly"
    final override val apiURL = "https://api.t.ly/api/v1/link/shorten"
    final override val privacyURL = "$baseURL/privacy"
    final override val termsURL = "$baseURL/terms"
    final override val keyService = KeyService.Tly

    override fun getInfoContents(context: Context): List<ProviderInfo> =
        listOf(
            ProviderInfo(
                R.drawable.ic_key,
                context.getString(R.string.tly_key_title),
                context.getString(R.string.tly_key_info),
            ),
        )

    final override fun getCreateRequest(
        apiKey: ApiKey,
        longURL: TargetURL,
        alias: String,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ): JsonObjectRequest {
        val tag = "CreateRequest_$name"
        Log.d(tag, "start request")
        return object : JsonObjectRequest(
            Method.POST,
            apiURL,
            JSONObject(mapOf("long_url" to longURL.value, "domain" to "https://$domain/")),
            { response ->
                val shortURL = response.optStringOrNull("short_url")?.trim()
                if (shortURL != null) {
                    successCallback(shortURL)
                } else {
                    Log.e(tag, "error: no shortURL in response")
                    errorCallback(GenerateURLError.Unknown(HttpStatusCode.OK))
                }
            },
            { error -> errorCallback(toGenerateURLError(tag, error)) },
        ) {
            override fun getHeaders() =
                mapOf(
                    "accept" to "application/json",
                    "content-type" to "application/json;charset=UTF-8",
                    "authorization" to "Bearer ${apiKey.token}",
                )
        }
    }

    private fun toGenerateURLError(
        tag: String,
        error: VolleyError,
    ): GenerateURLError {
        val networkResponse = error.networkResponse
        val statusCode = networkResponse?.statusCode
        val data = error.responseBody
        val message = data.takeIf { it.isNotBlank() }?.let { runCatching { JSONObject(it).optStringOrNull("message") }.getOrNull() }
        Log.e(tag, "error: ${error.javaClass.simpleName}, status: $statusCode")
        return when {
            error is NoConnectionError -> GenerateURLError.ServiceOffline
            error is ParseError -> GenerateURLError.ServiceTemporarilyUnavailable(baseURL)
            statusCode == null -> error.errorWithoutResponse(name)
            statusCode == HttpStatusCode.UNAUTHORIZED -> GenerateURLError.KeyRejected(keyService)
            statusCode == HttpStatusCode.SERVICE_UNAVAILABLE -> GenerateURLError.ServiceTemporarilyUnavailable(baseURL)
            data.isBlank() || message.isNullOrBlank() -> GenerateURLError.Unknown(statusCode)
            message.contains("long url field is required", true) -> GenerateURLError.InvalidURL
            else -> GenerateURLError.Custom(statusCode, message)
        }
    }

    object Default : Tly() {
        override val name = "t.ly"
        override val domain = "t.ly"
    }

    object Ibitly : Tly() {
        override val name = "t.ly (ibit.ly)"
        override val domain = "ibit.ly"
    }

    object Jpegly : Tly() {
        override val name = "t.ly (jpeg.ly)"
        override val domain = "jpeg.ly"
    }
}
