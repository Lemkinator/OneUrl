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

package de.lemke.oneurl.data

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.Request
import com.android.volley.Response
import com.android.volley.VolleyError
import com.android.volley.toolbox.StringRequest
import de.lemke.commonutils.idleMainLooper
import de.lemke.oneurl.domain.GenerateQRCodeUseCase
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.Kurzelinks
import de.lemke.oneurl.domain.model.Murl
import de.lemke.oneurl.domain.model.Shareaholic
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.Tinube
import de.lemke.oneurl.domain.model.Tinyurl
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.domain.model.VgdIsgd
import de.lemke.oneurl.domain.model.Zwsim
import de.lemke.oneurl.domain.model.targetURL
import de.lemke.oneurl.domain.testUrl
import io.kotest.matchers.shouldBe
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.net.UnknownHostException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

private const val LINK = "https://private.example/secret-page"
private const val ALIAS = "secretalias"
private const val ANSWER = "private answer"

/** Pins every line the app logs around a link, so that no link, alias, title or service answer reaches the system log. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class LogPrivacyTest {
    private val queue = FakeVolleyQueue()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun dropTheStartUpLog() = ShadowLog.clear()

    /** The app's own log lines. Volley logs under its own tag. */
    private fun appLog(): List<String> =
        ShadowLog
            .getLogs()
            .filter { it.type in levels && it.tag != "Volley" }
            .map { line -> listOfNotNull("${levels.getValue(line.type)}/${line.tag}: ${line.msg}", line.throwable).joinToString(" ") }

    private fun create(
        provider: ShorteningProvider,
        alias: String = "",
    ): Request<*> = provider.getCreateRequest(queue, targetURL(LINK), alias, {}, {})

    private fun clicks(provider: ShorteningProvider): Request<*> {
        provider.getURLClickCount(queue, testUrl(shortURL = "${provider.baseURL}/$ALIAS", provider = provider)) {}
        return queue.added.last()
    }

    private fun httpError(
        status: Int,
        body: String = ANSWER,
    ) = VolleyError(NetworkResponse(status, body.toByteArray(), false, 0L, emptyList()))

    private fun offline() = NoConnectionError(UnknownHostException("Unable to resolve host private.example"))

    @Test
    fun `da_gd alias check logs no link, alias or answer`() {
        create(Dagd, ALIAS).deliverResponse(LINK)
        create(Dagd, ALIAS).deliverResponse("https://private.example/other")
        appLog() shouldBe
            listOf(
                "D/CreateRequest_check_da.gd: start request",
                "D/CreateRequest_check_da.gd: shortURL already exists (but is not in local db)",
                "D/CreateRequest_check_da.gd: start request",
                "E/CreateRequest_check_da.gd: error, shortURL already exists, but has different longURL",
            )
    }

    @Test
    fun `da_gd alias check error logs the status and the exception class`() {
        create(Dagd, ALIAS).deliverError(httpError(404))
        create(Dagd, ALIAS).deliverError(httpError(500))
        create(Dagd, ALIAS).deliverError(offline())
        appLog() shouldBe
            listOf(
                "D/CreateRequest_check_da.gd: start request",
                "W/CreateRequest_check_da.gd: error: VolleyError, status: 404",
                "D/CreateRequest_check_da.gd: shortURL does not exist yet, creating it",
                "D/CreateRequest_create_da.gd: start request",
                "D/CreateRequest_check_da.gd: start request",
                "W/CreateRequest_check_da.gd: error: VolleyError, status: 500",
                "W/CreateRequest_check_da.gd: error, trying to create it anyway",
                "D/CreateRequest_create_da.gd: start request",
                "D/CreateRequest_check_da.gd: start request",
                "W/CreateRequest_check_da.gd: error: NoConnectionError, status: null",
            )
    }

    @Test
    fun `da_gd create logs no link or answer`() {
        create(Dagd).deliverResponse("https://da.gd/$ALIAS")
        create(Dagd).deliverResponse(ANSWER)
        create(Dagd).deliverError(httpError(400))
        appLog() shouldBe
            listOf(
                "D/CreateRequest_create_da.gd: start request",
                "D/CreateRequest_create_da.gd: start request",
                "E/CreateRequest_create_da.gd: error, response does not start with https://da.gd",
                "D/CreateRequest_create_da.gd: start request",
                "E/CreateRequest_create_da.gd: error: VolleyError, status: 400",
            )
    }

    @Test
    fun `kurzelinks logs no link, alias or answer`() {
        val provider = Kurzelinks.Kurzelinksde
        create(provider, ALIAS).deliverResponse("""{"shorturl":{"url":"https://kurzelinks.de/$ALIAS"}}""")
        create(provider, ALIAS).deliverResponse("""{"note":"$ANSWER"}""")
        create(provider, ALIAS).deliverResponse(ANSWER)
        create(provider, ALIAS).deliverError(httpError(500))
        appLog() shouldBe
            listOf(
                "D/CreateRequest_kurzelinks.de: start request",
                "D/CreateRequest_kurzelinks.de: start request",
                "E/CreateRequest_kurzelinks.de: error: shortURL not found",
                "D/CreateRequest_kurzelinks.de: start request",
                "E/CreateRequest_kurzelinks.de: error parsing create response: JSONException",
                "D/CreateRequest_kurzelinks.de: start request",
                "E/CreateRequest_kurzelinks.de: error: VolleyError, status: 500",
            )
    }

    @Test
    fun `murl logs no link, alias or answer`() {
        clicks(Murl).deliverResponse("entry-date $ANSWER entry-links")
        clicks(Murl).deliverError(httpError(500))
        create(Murl).deliverResponse("https://murl.com/$ALIAS")
        create(Murl).deliverResponse(ANSWER)
        create(Murl).deliverError(httpError(500))
        appLog() shouldBe
            listOf(
                "D/GetURLVisitCount_murl.com: start request",
                "D/GetURLVisitCount_murl.com: start request",
                "E/GetURLVisitCount_murl.com: error: VolleyError, status: 500",
                "D/CreateRequest_murl.com: start request",
                "D/CreateRequest_murl.com: start request",
                "E/CreateRequest_murl.com: error, response does not start with https://murl.com/",
                "D/CreateRequest_murl.com: start request",
                "E/CreateRequest_murl.com: error: VolleyError, status: 500",
            )
    }

    @Test
    fun `shareaholic logs no link or answer`() {
        create(Shareaholic).deliverResponse(JSONObject(mapOf("data" to "https://go.shr.lc/$ALIAS")))
        create(Shareaholic).deliverError(httpError(400, """{"errors":[{"code":"140","detail":"$ANSWER"}]}"""))
        appLog() shouldBe
            listOf(
                "D/CreateRequest_go.shr.lc: start request",
                "D/CreateRequest_go.shr.lc: start request",
                "E/CreateRequest_go.shr.lc: error: VolleyError, status: 400",
                "E/CreateRequest_go.shr.lc: first error code: 140",
            )
    }

    @Test
    fun `spoo_me logs no link, alias or answer`() {
        clicks(Spoome.Default).deliverResponse(JSONObject("""{"stats":{"summary":{"total_clicks":3}},"url":"$LINK"}"""))
        clicks(Spoome.Default).deliverResponse(JSONObject(mapOf("note" to ANSWER)))
        clicks(Spoome.Default).deliverError(httpError(500))
        create(Spoome.Default, ALIAS).deliverResponse(JSONObject(mapOf("short_url" to "https://spoo.me/$ALIAS")))
        create(Spoome.Default, ALIAS).deliverResponse(JSONObject(mapOf("note" to ANSWER)))
        create(Spoome.Default, ALIAS).deliverError(httpError(500))
        appLog() shouldBe
            listOf(
                "D/GetURLVisitCount_spoo.me: start request",
                "D/GetURLVisitCount_spoo.me: start request",
                "E/GetURLVisitCount_spoo.me: error parsing click count response: JSONException",
                "D/GetURLVisitCount_spoo.me: start request",
                "E/GetURLVisitCount_spoo.me: error: VolleyError, status: 500",
                "D/SpoomeCreateRequest_spoo.me: start request",
                "D/SpoomeCreateRequest_spoo.me: start request",
                "E/SpoomeCreateRequest_spoo.me: error: response does not contain short_url",
                "D/SpoomeCreateRequest_spoo.me: start request",
                "E/SpoomeCreateRequest_spoo.me: error: VolleyError, status: 500",
            )
    }

    @Test
    fun `tinu_be logs no link, alias or answer`() {
        clicks(Tinube).deliverResponse("""{"clicks":3,"longUrl":"$LINK"}""")
        clicks(Tinube).deliverResponse(ANSWER)
        clicks(Tinube).deliverError(httpError(500))
        create(Tinube, ALIAS).deliverResponse("""1:{"status":200,"data":{"urlCode":"$ALIAS","longUrl":"$LINK"}}""")
        create(Tinube, ALIAS).deliverError(httpError(500))
        appLog() shouldBe
            listOf(
                "D/GetURLVisitCount_tinu.be: start request",
                "D/GetURLVisitCount_tinu.be: start request",
                "E/GetURLVisitCount_tinu.be: error parsing click count response: JSONException",
                "D/GetURLVisitCount_tinu.be: start request",
                "E/GetURLVisitCount_tinu.be: error: VolleyError, status: 500",
                "D/CreateRequest_tinu.be: start request",
                "D/CreateRequest_tinu.be: status: 200",
                "D/CreateRequest_tinu.be: start request",
                "E/CreateRequest_tinu.be: error: VolleyError, status: 500",
            )
    }

    @Test
    fun `tinyurl logs no link, alias or answer`() {
        create(Tinyurl, ALIAS).deliverResponse("https://tinyurl.com/$ALIAS")
        create(Tinyurl, ALIAS).deliverResponse(ANSWER)
        create(Tinyurl, ALIAS).deliverError(httpError(500))
        appLog() shouldBe
            listOf(
                "D/CreateRequest_tinyurl.com: start request",
                "D/CreateRequest_tinyurl.com: start request",
                "E/CreateRequest_tinyurl.com: error, response does not start with http(s)://tinyurl.com/",
                "D/CreateRequest_tinyurl.com: start request",
                "E/CreateRequest_tinyurl.com: error: VolleyError, status: 500",
            )
    }

    @Test
    fun `t_ly logs no link or answer`() {
        create(Tly.Default).deliverResponse(JSONObject(mapOf("short_url" to "https://t.ly/$ALIAS")))
        create(Tly.Default).deliverResponse(JSONObject(mapOf("note" to ANSWER)))
        create(Tly.Default).deliverError(httpError(422, """{"message":"$ANSWER"}"""))
        appLog() shouldBe
            listOf(
                "D/CreateRequest_t.ly: start request",
                "D/CreateRequest_t.ly: start request",
                "E/CreateRequest_t.ly: error: no shortURL in response",
                "D/CreateRequest_t.ly: start request",
                "E/CreateRequest_t.ly: error: VolleyError, status: 422",
            )
    }

    @Test
    fun `is_gd logs no link, alias or answer`() {
        create(VgdIsgd.Isgd, ALIAS).deliverResponse(JSONObject(mapOf("shorturl" to "https://is.gd/$ALIAS")))
        create(VgdIsgd.Isgd, ALIAS).deliverResponse(JSONObject(mapOf("errorcode" to "2", "errormessage" to ANSWER)))
        create(VgdIsgd.Isgd, ALIAS).deliverResponse(JSONObject(mapOf("note" to ANSWER)))
        create(VgdIsgd.Isgd, ALIAS).deliverError(httpError(500))
        appLog() shouldBe
            listOf(
                "D/CreateRequest_is.gd: start request",
                "D/CreateRequest_is.gd: start request",
                "E/CreateRequest_is.gd: errorcode: 2",
                "D/CreateRequest_is.gd: start request",
                "E/CreateRequest_is.gd: error, response does not contain shorturl",
                "D/CreateRequest_is.gd: start request",
                "E/CreateRequest_is.gd: error: VolleyError, status: 500",
            )
    }

    @Test
    fun `zws_im logs no link or answer`() {
        create(Zwsim).deliverResponse(JSONObject(mapOf("short" to ALIAS)))
        create(Zwsim).deliverResponse(JSONObject(mapOf("note" to ANSWER)))
        create(Zwsim).deliverError(httpError(500))
        appLog() shouldBe
            listOf(
                "D/CreateRequest_zws.im: start request",
                "D/CreateRequest_zws.im: start request",
                "E/CreateRequest_zws.im: error, response does not contain short url",
                "D/CreateRequest_zws.im: start request",
                "E/CreateRequest_zws.im: error: VolleyError, status: 500",
            )
    }

    @Test
    fun `the URLhaus check logs no link or answer`() =
        runTest {
            val client = DefaultUrlhausClient(context, queue)
            val answers =
                listOf("""{"query_status":"no_results"}""", """{"query_status":"ok","url":"$LINK"}""", ANSWER)
            answers.forEach { answer ->
                queue.onAdd = { it.deliverResponse(answer) }
                client.check(targetURL(LINK))
            }
            queue.onAdd = { it.deliverError(offline()) }
            client.check(targetURL(LINK))

            val start = "D/DefaultUrlhausClient: start request: https://urlhaus-api.abuse.ch/v1/url"
            appLog() shouldBe
                listOf(
                    start,
                    "D/DefaultUrlhausClient: Urlhaus Check returned no results",
                    start,
                    "D/DefaultUrlhausClient: Urlhaus Check: no blacklist data",
                    start,
                    "E/DefaultUrlhausClient: Skipped Urlhaus Check because of Exception: JSONException",
                    start,
                    "W/DefaultUrlhausClient: Skipped Urlhaus Check because of error: NoConnectionError, status: null",
                )
        }

    @Test
    fun `the page title request logs no link or title and prints no stack trace`() =
        runTest {
            val fetcher = DefaultPageTitleFetcher(queue)
            val printed = ByteArrayOutputStream()
            val stderr = System.err
            System.setErr(PrintStream(printed))
            try {
                queue.onAdd = { it.deliverResponse("<title>$ANSWER</title>") }
                fetcher.title(targetURL(LINK))
                queue.onAdd = { it.deliverError(offline()) }
                fetcher.title(targetURL(LINK))
            } finally {
                System.setErr(stderr)
            }

            printed.toString() shouldBe ""
            appLog() shouldBe listOf("D/DefaultPageTitleFetcher: title request failed: NoConnectionError, status: null")
        }

    @Test
    fun `a throwing request callback logs the exception class only`() {
        val request = StringRequest(LINK, {}, {})
        val delivery = GuardedDelivery(Handler(Looper.getMainLooper()))

        delivery.postResponse(request, Response.success("", null)) { throw IllegalStateException(ANSWER) }
        idleMainLooper()

        appLog() shouldBe listOf("E/VolleyQueue: callback threw IllegalStateException")
    }

    @Test
    fun `a failed QR code render logs the exception class only`() {
        val renderer =
            FakeQRCodeRenderer(Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888), Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888))
        renderer.failure = IllegalArgumentException(LINK)

        GenerateQRCodeUseCase(renderer)(LINK)

        appLog() shouldBe listOf("E/GenerateQRCodeUseCase: error: IllegalArgumentException")
    }

    private companion object {
        val levels = mapOf(Log.DEBUG to "D", Log.WARN to "W", Log.ERROR to "E")
    }
}
