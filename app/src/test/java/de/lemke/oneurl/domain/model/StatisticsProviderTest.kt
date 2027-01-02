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

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.volley.AuthFailureError
import com.android.volley.Header
import com.android.volley.Network
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.Request
import com.android.volley.RequestQueue
import com.android.volley.Response
import com.android.volley.ResponseDelivery
import com.android.volley.VolleyError
import com.android.volley.toolbox.NoCache
import de.lemke.oneurl.data.answerThroughQueue
import de.lemke.oneurl.domain.testUrl
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import java.net.URLDecoder
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private val NOW = Instant.parse("2027-01-01T17:20:30.123456Z")
private val CLOCK = Clock.fixed(NOW, ZoneId.of("Europe/Berlin"))
private val TODAY = LocalDate.parse("2027-01-01")
private val NO_ANSWER = StatisticsResult.Failure(StatisticsError.NoAnswer)

/** The responses are built from the public source code of spoo.me and zws.im and the notes in the provider files, not recorded. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class StatisticsProviderTest {
    private var result: StatisticsResult? = null

    private fun request(
        provider: StatisticsProvider,
        shortURL: String,
    ) = provider.getStatisticsRequest(testUrl(shortURL, provider), CLOCK) { result = it }

    private fun answer(
        provider: StatisticsProvider,
        body: String,
        shortURL: String = "${provider.baseURL}/abc",
    ): StatisticsResult? {
        request(provider, shortURL).answerThroughQueue(NetworkResponse(body.toByteArray()))
        return result
    }

    private fun fail(
        status: Int,
        vararg headers: Pair<String, String>,
    ): StatisticsResult? {
        val response = NetworkResponse(status, ByteArray(0), false, 0L, headers.map { (name, value) -> Header(name, value) })
        request(Zwsim, "https://zws.im/abc").deliverError(VolleyError(response))
        return result
    }

    private fun spooMe(
        generation: String = "v2",
        days: String = """{"time":"2026-12-31","clicks":0},{"time":"2027-01-01","clicks":42}""",
        lastClick: String = "\"2027-01-01T18:20:00.5+01:00\"",
    ) = """
        {"generation":"$generation","link":{"alias":"abc"},"stats":{
            "summary":{"total_clicks":99,"unique_clicks":31,"last_click":$lastClick},
            "metrics":{
                "clicks_by_time":[$days],
                "clicks_by_country":[{"country":"DE","clicks":30},{"country":"XX","clicks":12}],
                "clicks_by_referrer":[{"referrer":"Direct","clicks":40},{"referrer":"google_com","clicks":2}],
                "clicks_by_device":[{"device":"mobile","clicks":42}]
            }}}
        """

    @Test
    fun `spoo_me gets one request for 90 days of the device's time zone`() {
        val url = request(Spoome.Default, "https://spoo.me/abc").url

        url.substringBefore("?") shouldBe "https://spoo.me/api/v1/public/stats/abc"
        url.substringAfter("?").split("&").map { URLDecoder.decode(it, "UTF-8") } shouldBe
            listOf("start_date=2026-10-03T22:00:00Z", "end_date=2027-01-01T17:20:30.123Z", "timezone=Europe/Berlin")
    }

    @Test
    fun `spoo_me gets an emoji alias percent-encoded`() {
        request(Spoome.Emoji, "https://spoo.me/😀").url.substringBefore("?") shouldBe
            "https://spoo.me/api/v1/public/stats/%F0%9F%98%80"
    }

    @Test
    fun `spoo_me tells everything about a new link`() {
        answer(Spoome.Default, spooMe()) shouldBe
            StatisticsResult.Success(
                LinkStatistics(
                    fetchedAt = NOW,
                    total = 42,
                    dailyClicks = DailyClicks(TODAY, mapOf(TODAY to 42)),
                    lastVisit = Instant.parse("2027-01-01T17:20:00.5Z"),
                    visitors = 31,
                    countries = listOf(NamedCount("DE", 30), NamedCount("XX", 12)),
                    referrers = listOf(NamedCount("Direct", 40), NamedCount("google_com", 2)),
                    devices = listOf(NamedCount("mobile", 42)),
                    breakdownPeriod = ClickCountPeriod.Last90Days,
                ),
            )
    }

    @Test
    fun `an old spoo_me link counts the days of the range and names its lists as all time`() {
        val body = spooMe("v1", days = """{"time":"2026-10-03","clicks":7},{"time":"2026-10-04","clicks":2}""", lastClick = "null")
        val statistics = (answer(Spoome.Default, body) as StatisticsResult.Success).statistics

        statistics.total shouldBe 2L
        statistics.dailyClicks shouldBe DailyClicks(TODAY, mapOf(LocalDate.parse("2026-10-04") to 2))
        statistics.visitors shouldBe null
        statistics.lastVisit shouldBe null
        statistics.referrers.map { it.name } shouldBe listOf("Direct", "google.com")
        statistics.breakdownPeriod shouldBe ClickCountPeriod.AllTime
    }

    @Test
    fun `an old spoo_me link without clicks or lists counts nothing`() {
        val body = """{"generation":"v1","stats":{"summary":{"unique_clicks":0},"metrics":{"clicks_by_time":[]}}}"""
        val statistics = (answer(Spoome.Default, body) as StatisticsResult.Success).statistics

        statistics.total shouldBe 0L
        statistics.devices shouldBe emptyList()
    }

    @Test
    fun `a new spoo_me link without any day means that the service could not count`() {
        answer(Spoome.Default, spooMe(days = "")) shouldBe NO_ANSWER
    }

    @Test
    fun `an odd optional value of spoo_me costs only itself`() {
        val body =
            spooMe(lastClick = "\"yesterday\"")
                .replace(""""unique_clicks":31""", """"unique_clicks":"many"""")
                .replace(
                    """{"country":"DE","clicks":30}""",
                    """{"country":"DE","clicks":30},7,{"clicks":1},{"country":"FR","clicks":"x"}""",
                )
        val statistics = (answer(Spoome.Default, body) as StatisticsResult.Success).statistics

        statistics.total shouldBe 42L
        statistics.lastVisit shouldBe null
        statistics.visitors shouldBe null
        statistics.countries shouldBe listOf(NamedCount("DE", 30), NamedCount("XX", 12))
    }

    @Test
    fun `broken days of spoo_me leave the plain count`() {
        listOf("""{"time":"someday","clicks":1}""", """{"time":"2027-01-01"}""", "5").forEach { days ->
            val statistics = (answer(Spoome.Default, spooMe(days = days)) as StatisticsResult.Success).statistics

            statistics.total shouldBe 99L
            statistics.dailyClicks shouldBe null
        }
        answer(Spoome.Default, """{"stats":{"summary":{"total_clicks":3}}}""") shouldBe
            StatisticsResult.Success(LinkStatistics(fetchedAt = NOW, total = 3))
        answer(Spoome.Default, """{"stats":{"metrics":{}}}""") shouldBe NO_ANSWER
    }

    @Test
    fun `broken days of an old spoo_me link leave no count, because its count covers the whole life`() {
        answer(Spoome.Default, spooMe("v1", days = "5")) shouldBe NO_ANSWER
    }

    @Test
    fun `days of an old spoo_me link after today are left out`() {
        val body = spooMe("v1", days = """{"time":"2027-01-01","clicks":2},{"time":"2027-01-02","clicks":5}""")
        val statistics = (answer(Spoome.Default, body) as StatisticsResult.Success).statistics

        statistics.total shouldBe 2L
        statistics.dailyClicks shouldBe DailyClicks(TODAY, mapOf(TODAY to 2))
    }

    @Test
    fun `spoo_me gets no more than 90 days when one of them has 25 hours`() {
        val now = Instant.parse("2026-11-01T22:30:00Z")
        val request = Spoome.Default.getStatisticsRequest(testUrl("https://spoo.me/abc", Spoome.Default), Clock.fixed(now, CLOCK.zone)) {}

        URLDecoder.decode(request.url, "UTF-8") shouldContain "start_date=2026-08-03T22:30:00Z&"
    }

    @Test
    fun `each answer is read before it reaches the main thread`() {
        val bodies =
            mapOf(
                Spoome.Default to spooMe(),
                Zwsim to """{"visits":[]}""",
                Tinube to """{"clicks":8}""",
                Murl to """<span class="mu-mc" title="Views">7</span>""",
            )
        bodies.forEach { (provider, body) ->
            val delivered = CompletableFuture<Any?>()
            val delivery =
                object : ResponseDelivery {
                    override fun postResponse(
                        request: Request<*>,
                        response: Response<*>,
                    ) {
                        delivered.complete(response.result)
                    }

                    override fun postResponse(
                        request: Request<*>,
                        response: Response<*>,
                        runnable: Runnable?,
                    ) = postResponse(request, response)

                    override fun postError(
                        request: Request<*>,
                        error: VolleyError,
                    ) {
                        delivered.complete(error)
                    }
                }
            val queue = RequestQueue(NoCache(), Network { NetworkResponse(body.toByteArray()) }, 1, delivery)
            queue.start()
            try {
                queue.add(request(provider, "${provider.baseURL}/abc"))

                delivered.get(10, TimeUnit.SECONDS).shouldBeInstanceOf<StatisticsResult.Success>()
            } finally {
                queue.stop()
            }
        }
    }

    @Test
    fun `an unreadable answer is no answer`() {
        answer(Spoome.Default, "{}") shouldBe NO_ANSWER
        answer(Spoome.Default, "<html>") shouldBe NO_ANSWER
        answer(Zwsim, """{"visits":["someday"]}""") shouldBe NO_ANSWER
        answer(Tinube, "{}") shouldBe NO_ANSWER
        answer(Murl, "no marker here") shouldBe NO_ANSWER
    }

    @Test
    fun `zws_im gets its invisible characters percent-encoded once`() {
        val encoded = "%F3%A0%81%AD%F3%A0%81%B3"

        request(Zwsim, "https://zws.im/$encoded").url shouldBe "https://api.zws.im/$encoded/stats"
        request(Zwsim, "https://zws.im/${URLDecoder.decode(encoded, "UTF-8")}").url shouldBe "https://api.zws.im/$encoded/stats"
    }

    @Test
    fun `zws_im tells the time of each visit`() {
        val visits = """["2026-10-03T21:59:59.000Z","2026-12-31T22:59:00.000Z","2026-12-31T23:00:00.000Z","2027-01-01T17:20:00.000Z"]"""

        answer(Zwsim, """{"url":"https://example.com","visits":$visits}""") shouldBe
            StatisticsResult.Success(
                LinkStatistics(
                    fetchedAt = NOW,
                    total = 4,
                    dailyClicks = DailyClicks(TODAY, mapOf(LocalDate.parse("2026-12-31") to 1, TODAY to 2)),
                    lastVisit = Instant.parse("2027-01-01T17:20:00Z"),
                ),
            )
    }

    @Test
    fun `zws_im tells that a link had no visit`() {
        answer(Zwsim, """{"visits":[]}""") shouldBe
            StatisticsResult.Success(LinkStatistics(fetchedAt = NOW, total = 0, dailyClicks = DailyClicks(TODAY, emptyMap())))
    }

    @Test
    fun `murl_com and tinu_be only count`() {
        request(Murl, "https://murl.com/abc").url shouldBe "https://murl.com/abc"
        answer(Murl, """<span class="mu-mc count-480357" title="Views">7</span>""") shouldBe
            StatisticsResult.Success(LinkStatistics(fetchedAt = NOW, total = 7))
        request(Tinube, "https://tinu.be/abc").url shouldBe "https://api.tinu.be/abc/stats"
        answer(Tinube, """{"clicks":8}""") shouldBe StatisticsResult.Success(LinkStatistics(fetchedAt = NOW, total = 8))
    }

    @Test
    fun `too many requests keep the time the service asks to wait`() {
        fail(429, "Retry-After" to "90") shouldBe StatisticsResult.Failure(StatisticsError.TooManyRequests, Duration.ofSeconds(90))
        fail(429, "Retry-After" to "Fri, 01 Jan 2027 18:00:00 GMT") shouldBe StatisticsResult.Failure(StatisticsError.TooManyRequests)
        fail(429) shouldBe StatisticsResult.Failure(StatisticsError.TooManyRequests)

        request(Zwsim, "https://zws.im/abc").deliverError(VolleyError(NetworkResponse(429, ByteArray(0), false, 0L, null)))
        result shouldBe StatisticsResult.Failure(StatisticsError.TooManyRequests)
    }

    @Test
    fun `a 401 tells of a password only if the answer does`() {
        fun fail401(body: String): StatisticsResult? {
            val response = NetworkResponse(401, body.toByteArray(), false, 0L, emptyList())
            request(Spoome.Default, "https://spoo.me/abc").deliverError(AuthFailureError(response))
            return result
        }

        fail401("""{"error":"password required","code":"password_required"}""") shouldBe
            StatisticsResult.Failure(StatisticsError.Protected)
        fail401("") shouldBe NO_ANSWER
    }

    @Test
    fun `the web page of spoo_me shows the numbers too`() {
        Spoome.Default.getAnalyticsURL("abc") shouldBe "https://spoo.me/stats/abc"
    }

    @Test
    fun `zws_im names its statistics in the provider info`() {
        Zwsim.getInfoContents(ApplicationProvider.getApplicationContext()).map { it.title } shouldBe listOf("zws", "Statistics")
    }

    @Test
    fun `an unknown link and other errors are told apart`() {
        fail(404) shouldBe StatisticsResult.Failure(StatisticsError.UnknownLink)
        fail(500) shouldBe NO_ANSWER

        request(Zwsim, "https://zws.im/abc").deliverError(NoConnectionError())
        result shouldBe NO_ANSWER
    }

    @Test
    fun `only providers with daily clicks have a statistics page`() {
        ShortURLProviderCompanion.all.filter { it.hasStatisticsPage } shouldBe listOf(Zwsim, Spoome.Default, Spoome.Emoji)
    }
}
