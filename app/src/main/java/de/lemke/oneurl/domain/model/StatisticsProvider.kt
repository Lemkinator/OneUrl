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

import android.util.Log
import com.android.volley.NetworkResponse
import com.android.volley.Request
import com.android.volley.Response
import com.android.volley.VolleyError
import java.time.Clock
import java.time.DateTimeException
import java.time.Duration
import org.json.JSONException
import org.json.JSONObject

/** The code of spoo.me in the answer for a link whose statistics need the password of the link. */
private const val PASSWORD_REQUIRED = "password_required"

/** A service that tells an app how often its links were visited. */
interface StatisticsProvider : ShortURLProvider {
    /** Whether the service tells the day of each visit, not only their number. */
    val hasDailyClicks: Boolean
        get() = true

    fun getStatisticsRequest(
        url: URL,
        clock: Clock,
        callback: (result: StatisticsResult) -> Unit,
    ): Request<*>
}

/** Whether the app can show a statistics page for the links of this provider. */
val ShortURLProvider.hasStatisticsPage: Boolean
    get() = this is StatisticsProvider && hasDailyClicks

sealed interface StatisticsResult {
    data class Success(
        val statistics: LinkStatistics,
    ) : StatisticsResult

    /** @property retryAfter How long the service asks to wait, null if it does not tell. */
    data class Failure(
        val error: StatisticsError,
        val retryAfter: Duration? = null,
    ) : StatisticsResult
}

enum class StatisticsError { Offline, TooManyRequests, UnknownLink, Protected, NoAnswer }

internal fun ShortURLProvider.jsonStatisticsRequest(
    requestURL: String,
    callback: (result: StatisticsResult) -> Unit,
    parse: (response: JSONObject) -> LinkStatistics,
): Request<*> = textStatisticsRequest(requestURL, callback) { response -> parse(JSONObject(response)) }

/** [parse] runs on the network thread, because an answer can list every visit a link ever had. */
internal fun ShortURLProvider.textStatisticsRequest(
    requestURL: String,
    callback: (result: StatisticsResult) -> Unit,
    parse: (response: String) -> LinkStatistics,
): Request<*> {
    Log.d(statisticsTag, "start request")
    return object : Request<StatisticsResult>(Method.GET, requestURL, { error -> callback(failure(error)) }) {
        override fun parseNetworkResponse(response: NetworkResponse): Response<StatisticsResult> =
            Response.success(parsed { parse(String(response.data)) }, null)

        override fun deliverResponse(response: StatisticsResult) = callback(response)
    }
}

private val ShortURLProvider.statisticsTag get() = "Statistics_$name"

private fun ShortURLProvider.parsed(parse: () -> LinkStatistics): StatisticsResult =
    try {
        StatisticsResult.Success(parse())
    } catch (e: JSONException) {
        unreadable(e)
    } catch (e: DateTimeException) {
        unreadable(e)
    } catch (e: NumberFormatException) {
        unreadable(e)
    }

private fun ShortURLProvider.unreadable(e: Exception): StatisticsResult {
    Log.e(statisticsTag, "error parsing the response: ${e.javaClass.simpleName}")
    return StatisticsResult.Failure(StatisticsError.NoAnswer)
}

private fun ShortURLProvider.failure(error: VolleyError): StatisticsResult {
    val response = error.networkResponse
    Log.e(statisticsTag, "error: ${error.javaClass.simpleName}, status: ${response?.statusCode}")
    return when (response?.statusCode) {
        HttpStatusCode.UNAUTHORIZED -> {
            val isProtected = PASSWORD_REQUIRED in error.responseBody
            StatisticsResult.Failure(if (isProtected) StatisticsError.Protected else StatisticsError.NoAnswer)
        }

        HttpStatusCode.TOO_MANY_REQUESTS -> {
            val seconds = response.headers?.get("Retry-After")?.toLongOrNull()
            StatisticsResult.Failure(StatisticsError.TooManyRequests, seconds?.let(Duration::ofSeconds))
        }

        HttpStatusCode.NOT_FOUND -> {
            StatisticsResult.Failure(StatisticsError.UnknownLink)
        }

        else -> {
            StatisticsResult.Failure(StatisticsError.NoAnswer)
        }
    }
}
