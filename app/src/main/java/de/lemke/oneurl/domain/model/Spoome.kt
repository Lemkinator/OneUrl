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
import com.android.volley.Request
import com.android.volley.VolleyError
import com.android.volley.toolbox.JsonObjectRequest
import de.lemke.oneurl.R
import de.lemke.oneurl.data.VolleyQueue
import de.lemke.oneurl.domain.urlEncode
import java.time.Clock
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val ISO_DATE_LENGTH = 10
private const val MIN_ALIAS_LENGTH_DEFAULT = 3
private const val MAX_ALIAS_LENGTH_DEFAULT = 16
private const val MAX_ALIAS_LENGTH_EMOJI = 15

/*
https://spoo.me/docs/api-reference/url-shortening/create-shortened-url.md
example:
POST https://spoo.me/api/v1/shorten {"long_url": "https://example.com", "alias": "abc"}
No API key. Anonymous create limit: 20 requests per minute.

response (201):
{
    "alias": "abc",
    "short_url": "https://spoo.me/abc",
    "long_url": "https://example.com"
}

Errors ({"error", "code", "field"}):
400/422 field "long_url"  {"error":"URL is not allowed or invalid","code":"validation_error","field":"long_url"}
400/422 field "alias"     {"error":"alias: Value error, alphanumeric alias must be 3-16 characters",
                          "code":"validation_error","field":"alias"}
409                       {"error":"Alias is already in use","code":"conflict"}
429                       rate limit exceeded
422 (validation)          {"detail":[{"loc":["body","alias"],"msg":"...","type":"..."}]}

Emoji links use an emoji-only alias, or "alias_type": "emoji" without alias for a generated one.

Statistics: GET https://spoo.me/api/v1/public/stats/{alias}?start_date={ISO 8601}&end_date={ISO 8601}&timezone={IANA name}
Anonymous limit: 20 requests per minute, 500 per day; 429 with Retry-After.
{"generation": "v2", "stats": {
    "summary": {"total_clicks": 0, "unique_clicks": 0, "last_click": "2027-01-01T18:20:00+01:00"},
    "metrics": {"clicks_by_time": [{"time": "2027-01-01", "clicks": 0}], "clicks_by_country": [{"country": "DE", "clicks": 0}],
                "clicks_by_referrer": [{"referrer": "Direct", "clicks": 0}], "clicks_by_device": [{"device": "mobile", "clicks": 0}]}}}
Devices: mobile, tablet, desktop, unknown. Country XX: unknown.
Without start_date only the last 7 days count. The service cuts off what is more than 90 days old.
401 {"code":"password_required"}: the link and its statistics have a password.
Every day of the range has an entry for "v2"; an empty list means that the count failed on the server.
Links of the old API ("generation": "v1") list only days with clicks. Their summary, countries and referrers cover the whole life of the
link, and the referrers have "_" for ".".
 */
sealed class Spoome :
    OpenProvider,
    StatisticsProvider {
    final override val group = "spoo.me, spoo.me (emoji)"
    final override val baseURL = "https://spoo.me"
    final override val apiURL = "$baseURL/api/v1/shorten"

    final override val clickCountPeriod = ClickCountPeriod.Last90Days
    protected open val generatedAliasType: String? = null

    override fun getStatisticsRequest(
        url: URL,
        clock: Clock,
        callback: (result: StatisticsResult) -> Unit,
    ): Request<*> {
        val now = clock.instant()
        val end = now.truncatedTo(ChronoUnit.MILLIS)
        val today = LocalDate.now(clock)
        val firstDay = today.minusDays(STATISTICS_DAYS - 1L)
        // The start of the first day is more than 90 days ago when one of the days has 25 hours.
        val start = maxOf(firstDay.atStartOfDay(clock.zone).toInstant(), end.minus(STATISTICS_DAYS.toLong(), ChronoUnit.DAYS))
        val requestURL =
            "$baseURL/api/v1/public/stats/${url.alias.urlEncode()}?start_date=${start.toString().urlEncode()}" +
                "&end_date=${end.toString().urlEncode()}&timezone=${clock.zone.id.urlEncode()}"
        return jsonStatisticsRequest(requestURL, callback) { response -> statisticsOf(response, now, firstDay..today) }
    }

    override fun getAnalyticsURL(alias: String) = "$baseURL/stats/$alias"

    override fun getCreateRequest(
        queue: VolleyQueue,
        longURL: TargetURL,
        alias: String,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ): JsonObjectRequest {
        val body = JSONObject().put("long_url", longURL.value)
        if (alias.isNotBlank()) {
            body.put("alias", alias)
        } else {
            generatedAliasType?.let { body.put("alias_type", it) }
        }
        return createRequest(apiURL, body, successCallback, errorCallback)
    }

    protected fun createRequest(
        requestURL: String,
        body: JSONObject?,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ): JsonObjectRequest {
        val tag = "SpoomeCreateRequest_$name"
        Log.d(tag, "start request")
        return object : JsonObjectRequest(
            Method.POST,
            requestURL,
            body,
            { response -> handleResponse(tag, response, successCallback, errorCallback) },
            { error -> handleError(tag, error, errorCallback) },
        ) {
            override fun getHeaders() = mapOf("Accept" to "application/json")
        }
    }

    private fun statisticsOf(
        response: JSONObject,
        now: Instant,
        range: ClosedRange<LocalDate>,
    ): LinkStatistics {
        val stats = response.getJSONObject("stats")
        val summary = stats.optJSONObject("summary") ?: JSONObject()
        val metrics = stats.optJSONObject("metrics") ?: JSONObject()
        val isOldLink = response.optString("generation") == "v1"
        val dailyClicks = metrics.dailyClicks(range)
        // The plain count of an old link covers its whole life, so it cannot stand in for the count of the range.
        val hasNoDays = if (isOldLink) dailyClicks == null else metrics.optJSONArray("clicks_by_time")?.length() == 0
        if (hasNoDays) throw JSONException("no days")
        return LinkStatistics(
            fetchedAt = now,
            total = if (dailyClicks == null) summary.getLong("total_clicks") else dailyClicks.clicks.values.sumOf { it.toLong() },
            dailyClicks = dailyClicks,
            lastVisit = summary.optStringOrNull("last_click")?.let(::instantOrNull),
            visitors = if (isOldLink) null else summary.optIntOrNull("unique_clicks"),
            countries = metrics.counts("country"),
            referrers = metrics.counts("referrer").map { if (isOldLink) it.copy(name = it.name.replace('_', '.')) else it },
            devices = metrics.counts("device"),
            breakdownPeriod = if (isOldLink) ClickCountPeriod.AllTime else ClickCountPeriod.Last90Days,
        )
    }

    /** The clicks in [range], or null if the service changed how it names the days. */
    private fun JSONObject.dailyClicks(range: ClosedRange<LocalDate>): DailyClicks? =
        try {
            val days = getJSONArray("clicks_by_time")
            val clicks =
                List(days.length()) { days.getJSONObject(it) }
                    .associate { LocalDate.parse(it.getString("time").take(ISO_DATE_LENGTH)) to it.getInt("clicks") }
                    .filter { (day, count) -> count > 0 && day in range }
            DailyClicks(range.endInclusive, clicks)
        } catch (e: JSONException) {
            unusable("days", e)
        } catch (e: DateTimeException) {
            unusable("days", e)
        }

    private fun instantOrNull(text: String): Instant? =
        try {
            OffsetDateTime.parse(text).toInstant()
        } catch (e: DateTimeException) {
            unusable("last visit", e)
        }

    private fun unusable(
        part: String,
        e: Exception,
    ): Nothing? {
        Log.e("Statistics_$name", "unusable $part: ${e.javaClass.simpleName}")
        return null
    }

    private fun JSONObject.counts(dimension: String): List<NamedCount> {
        val rows = optJSONArray("clicks_by_$dimension") ?: JSONArray()
        return List(rows.length()) { rows.optJSONObject(it)?.namedCount(dimension) }.filterNotNull()
    }

    private fun JSONObject.namedCount(dimension: String): NamedCount? =
        optStringOrNull(dimension)?.let { name -> optIntOrNull("clicks")?.let { NamedCount(name, it) } }

    private fun JSONObject.optIntOrNull(name: String): Int? = (opt(name) as? Number)?.toInt()

    private fun handleResponse(
        tag: String,
        response: JSONObject,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ) {
        val shortURL = response.optStringOrNull("short_url")?.trim()
        if (shortURL != null) {
            successCallback("https://" + shortURL.removePrefix("http://").removePrefix("https://"))
        } else {
            Log.e(tag, "error: response does not contain short_url")
            errorCallback(GenerateURLError.Unknown(HttpStatusCode.OK))
        }
    }

    private fun handleError(
        tag: String,
        error: VolleyError,
        errorCallback: (error: GenerateURLError) -> Unit,
    ) {
        val networkResponse = error.networkResponse
        val statusCode = networkResponse?.statusCode
        val data = error.responseBody
        val response = runCatching { JSONObject(data) }.getOrNull()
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

            statusCode == HttpStatusCode.TOO_MANY_REQUESTS -> {
                errorCallback(GenerateURLError.RateLimitExceeded)
            }

            statusCode == HttpStatusCode.CONFLICT -> {
                errorCallback(GenerateURLError.AliasAlreadyExists)
            }

            response?.concerns("long_url") == true -> {
                errorCallback(GenerateURLError.InvalidURL)
            }

            response?.concerns("alias") == true -> {
                errorCallback(GenerateURLError.InvalidAlias)
            }

            data.isBlank() || response == null -> {
                errorCallback(GenerateURLError.Unknown(statusCode))
            }

            else -> {
                errorCallback(GenerateURLError.Custom(statusCode, response.optStringOrNull("error") ?: data))
            }
        }
    }

    private fun JSONObject.concerns(field: String): Boolean {
        val detail = optJSONArray("detail") ?: JSONArray()
        return optString("field") == field ||
            (0 until detail.length()).any { i ->
                val loc = detail.optJSONObject(i)?.optJSONArray("loc") ?: JSONArray()
                (0 until loc.length()).any { loc.optString(it) == field }
            }
    }

    object Default : Spoome() {
        override val name = "spoo.me"
        override val features = setOf(ProviderFeature.Statistics)
        override val aliasConfig =
            object : AliasConfig {
                override val minAliasLength = MIN_ALIAS_LENGTH_DEFAULT
                override val maxAliasLength = MAX_ALIAS_LENGTH_DEFAULT
                override val allowedAliasCharacters = "a-z, A-Z, 0-9, _, -"

                override fun isAliasValid(alias: String) = alias.matches(Regex("[a-zA-Z0-9_-]+"))
            }

        override fun getInfoContents(context: Context): List<ProviderInfo> =
            listOf(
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
                    context.getString(R.string.statistics_text),
                ),
            )
    }

    object Emoji : Spoome() {
        override val name = "spoo.me (emoji)"
        override val features = setOf(ProviderFeature.EmojisOnly, ProviderFeature.Statistics)
        override val generatedAliasType = "emoji"
        override val aliasConfig =
            object : AliasConfig {
                override val minAliasLength = 1
                override val maxAliasLength = MAX_ALIAS_LENGTH_EMOJI
                override val allowedAliasCharacters = "Emojis"

                override fun aliasLength(alias: String) = alias.codePointCount(0, alias.length)

                override fun isAliasValid(alias: String) = alias.isNotEmpty() && AcceptedEmoji.containsAll(alias)
            }

        override fun getTipsCardTitleAndInfo(context: Context) =
            Pair(
                context.getString(R.string.info),
                context.getString(R.string.emoji_text),
            )

        override fun getInfoContents(context: Context): List<ProviderInfo> =
            listOf(
                ProviderInfo(
                    dev.oneuiproject.oneui.R.drawable.ic_oui_emoji,
                    context.getString(R.string.emoji),
                    context.getString(R.string.emoji_text),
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
                    context.getString(R.string.statistics_text),
                ),
            )
    }
}
