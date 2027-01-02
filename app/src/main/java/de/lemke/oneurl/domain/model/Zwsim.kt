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
import android.net.Uri
import android.util.Log
import com.android.volley.NoConnectionError
import com.android.volley.ParseError
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import de.lemke.oneurl.R
import de.lemke.oneurl.data.VolleyQueue
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import org.json.JSONObject

/*
docs: https://zws.im/api-docs
https://zws.im/stats
example: https://api.zws.im/ {"url": "https://example.com"}

answer:
{
    "short": "󠁭󠁳󠁤󠁡󠁤󠁯󠁲",
    "url": "https://zws.im/%F3%A0%81%AD%F3%A0%81%B3%F3%A0%81%A4%F3%A0%81%A1%F3%A0%81%A4%F3%A0%81%AF%F3%A0%81%B2"
}

{
    "message": ["url: Invalid url"],
    "error": "Unprocessable Entity",
    "statusCode": 422
}

statistics: https://api.zws.im/{short}/stats
{
    "url": "https://example.com",
    "visits": ["2027-01-01T17:20:00.000Z"]
}
 */
object Zwsim :
    OpenProvider,
    StatisticsProvider {
    private const val MAX_LONG_URL_LENGTH = 500

    override val name = "zws.im"
    override val features = setOf(ProviderFeature.Statistics)
    override val baseURL = "https://zws.im"
    override val apiURL = "https://api.zws.im"
    override val maxLongURLLength = MAX_LONG_URL_LENGTH

    override fun getInfoContents(context: Context) =
        listOf(
            ProviderInfo(
                dev.oneuiproject.oneui.R.drawable.ic_oui_keyboard_btn_space,
                "zws",
                context.getString(R.string.zwsim_zws),
            ),
            ProviderInfo(
                dev.oneuiproject.oneui.R.drawable.ic_oui_report,
                context.getString(R.string.statistics),
                context.getString(R.string.statistics_text),
            ),
        )

    override fun getTipsCardTitleAndInfo(context: Context) =
        Pair(
            context.getString(R.string.info),
            context.getString(R.string.zwsim_zws),
        )

    override fun getStatisticsRequest(
        url: URL,
        clock: Clock,
        callback: (result: StatisticsResult) -> Unit,
    ): Request<*> {
        // A saved short URL holds its invisible characters as such or percent-encoded.
        val short = Uri.encode(Uri.decode(url.alias))
        return jsonStatisticsRequest("$apiURL/$short/stats", callback) { response ->
            val list = response.getJSONArray("visits")
            val visits = List(list.length()) { Instant.parse(list.getString(it)) }
            val firstDay = LocalDate.now(clock).minusDays(STATISTICS_DAYS - 1L)
            LinkStatistics(
                fetchedAt = clock.instant(),
                total = visits.size.toLong(),
                dailyClicks =
                    visits
                        .map { it.atZone(clock.zone).toLocalDate() }
                        .filter { it >= firstDay }
                        .groupingBy { it }
                        .eachCount(),
                lastVisit = visits.maxOrNull(),
            )
        }
    }

    private fun handleResponse(
        tag: String,
        response: JSONObject,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ) {
        val short = response.optStringOrNull("short")
        val url = response.optStringOrNull("url")
        when {
            short != null -> {
                successCallback("https://zws.im/$short")
            }

            url != null -> {
                successCallback(url)
            }

            else -> {
                Log.e(tag, "error, response does not contain short url")
                errorCallback(GenerateURLError.Unknown(HttpStatusCode.OK))
            }
        }
    }

    override fun getCreateRequest(
        queue: VolleyQueue,
        longURL: TargetURL,
        alias: String,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ): JsonObjectRequest {
        val tag = "CreateRequest_$name"
        Log.d(tag, "start request")
        return JsonObjectRequest(
            Request.Method.POST,
            apiURL,
            JSONObject(mapOf("url" to longURL.value)),
            { response -> handleResponse(tag, response, successCallback, errorCallback) },
            { error ->
                val networkResponse = error.networkResponse
                val statusCode = networkResponse?.statusCode
                val data = error.responseBody
                Log.e(tag, "error: ${error.javaClass.simpleName}, status: $statusCode")
                when {
                    error is NoConnectionError -> {
                        errorCallback(GenerateURLError.ServiceOffline)
                    }

                    error is ParseError -> {
                        errorCallback(GenerateURLError.ServiceTemporarilyUnavailable(baseURL))
                    }

                    statusCode == null -> {
                        errorCallback(error.errorWithoutResponse(name))
                    }

                    data.isBlank() -> {
                        errorCallback(GenerateURLError.Unknown(statusCode))
                    }

                    statusCode == HttpStatusCode.UNPROCESSABLE_ENTITY && data.contains("Invalid url") -> {
                        errorCallback(GenerateURLError.InvalidURL)
                    }

                    statusCode == HttpStatusCode.SERVICE_UNAVAILABLE -> {
                        errorCallback(GenerateURLError.ServiceTemporarilyUnavailable(baseURL))
                    }

                    else -> {
                        errorCallback(GenerateURLError.Custom(statusCode, data))
                    }
                }
            },
        )
    }
}
