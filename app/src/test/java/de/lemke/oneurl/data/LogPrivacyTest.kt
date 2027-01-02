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
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.Request
import com.android.volley.Response
import com.android.volley.ServerError
import com.android.volley.toolbox.StringRequest
import de.lemke.commonutils.idleMainLooper
import de.lemke.oneurl.domain.GenerateQRCodeUseCase
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.KeyedProvider
import de.lemke.oneurl.domain.model.OpenProvider
import de.lemke.oneurl.domain.model.ShortURLProviderCompanion
import de.lemke.oneurl.domain.model.ShorteningProvider
import de.lemke.oneurl.domain.model.StatisticsProvider
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.domain.model.targetURL
import de.lemke.oneurl.domain.testUrl
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.string.shouldStartWith
import java.net.UnknownHostException
import java.time.Clock
import java.util.Locale
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

private const val HOST = "private.example"
private const val LINK = "https://$HOST/secretpage"
private const val ALIAS = "secretalias"
private const val TITLE = "secrettitle"
private const val ANSWER = "secretanswer"
private const val API_KEY = "secretapikey1234"
private val SECRETS = listOf(HOST, "secretpage", ALIAS, TITLE, ANSWER, API_KEY)

/**
 * No log line can hold a link, alias, title, API key or service answer. Volley's own lines are left out: R8 removes them from release
 * builds.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class LogPrivacyTest {
    private val queue = FakeVolleyQueue()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val apiKey = checkNotNull(ApiKey.ofOrNull(API_KEY))
    private val providers = ShortURLProviderCompanion.providersFor(Locale.GERMANY)

    @Before
    fun dropTheStartUpLog() = ShadowLog.clear()

    @Test
    fun `no provider logs a link, alias or answer`() =
        providers.forEach { provider ->
            answers(provider).forEach { answer ->
                ShadowLog.clear()
                queue.onAdd = answer

                listOf("", ALIAS).forEach { alias ->
                    queue.add(createRequest(provider, alias))
                }
                if (provider is StatisticsProvider) {
                    val url = testUrl(shortURL = "${provider.baseURL}/$ALIAS", provider = provider)
                    queue.add(provider.getStatisticsRequest(url, Clock.systemUTC()) {})
                }

                appLog().filter { provider.name in it }.shouldNotBeEmpty()
                assertNoSecretLogged()
            }
        }

    @Test
    fun `the key check logs no key or answer`() =
        runTest {
            answers(Tly.Default).forEach { answer ->
                queue.onAdd = answer

                DefaultKeyCheckClient(queue).check(KeyService.Tly, apiKey)
            }

            appLog().shouldNotBeEmpty()
            assertNoSecretLogged()
        }

    @Test
    fun `the URLhaus check and the page title request log no link, title or answer`() =
        runTest {
            answers(Dagd).forEach { answer ->
                ShadowLog.clear()
                queue.onAdd = answer

                DefaultUrlhausClient(context, queue).check(targetURL(LINK))
                DefaultPageTitleFetcher(queue).title(targetURL(LINK))

                appLog().shouldNotBeEmpty()
                assertNoSecretLogged()
            }
        }

    @Test
    fun `a failed request logs the error class and the status`() {
        queue.onAdd = { it.failThroughQueue(ServerError(response(400))) }

        queue.add(Dagd.getCreateRequest(queue, targetURL(LINK), "", {}, {}))

        appLog() shouldBe
            listOf("CreateRequest_create_da.gd: start request\n", "CreateRequest_create_da.gd: error: ServerError, status: 400\n")
    }

    @Test
    fun `a throwing request callback logs the stack frames without any message`() {
        val delivery = GuardedDelivery(Handler(Looper.getMainLooper()))

        delivery.postResponse(StringRequest(LINK, {}, {}), Response.success("", null)) {
            throw IllegalStateException(ANSWER, IllegalArgumentException(LINK))
        }
        idleMainLooper()

        val lines = appLog().single().lines()
        lines.first() shouldBe "VolleyQueue: callback threw java.lang.IllegalStateException"
        lines[1].trim() shouldStartWith "at de.lemke.oneurl.data.LogPrivacyTest"
        lines shouldContain "Caused by: java.lang.IllegalArgumentException"
        assertNoSecretLogged()
    }

    @Test
    fun `a failed QR code render logs no link`() {
        val renderer = FakeQRCodeRenderer(bitmap(), bitmap())
        renderer.failure = IllegalArgumentException(LINK)

        GenerateQRCodeUseCase(renderer)(LINK)

        appLog().single() shouldStartWith "GenerateQRCodeUseCase: error: java.lang.IllegalArgumentException\n\tat "
        assertNoSecretLogged()
    }

    private fun createRequest(
        provider: ShorteningProvider,
        alias: String,
    ): Request<*> =
        when (provider) {
            is OpenProvider -> provider.getCreateRequest(queue, targetURL(LINK), alias, {}, {})
            is KeyedProvider -> provider.getCreateRequest(apiKey, targetURL(LINK), alias, {}, {})
        }

    /** Lines of every level, each with the text of its throwable. */
    private fun appLog(): List<String> =
        ShadowLog
            .getLogs()
            .filter { it.tag != "Volley" }
            .map { "${it.tag}: ${it.msg}\n${it.throwable?.stackTraceToString().orEmpty()}" }

    private fun assertNoSecretLogged() = appLog().forEach { line -> SECRETS.forEach { line shouldNotContain it } }

    /** One way to answer a request each: the success formats of the services, a bad body, HTTP errors and no connection. */
    private fun answers(provider: ShorteningProvider): List<(Request<*>) -> Unit> {
        val shortURL = "${provider.baseURL}/$ALIAS"
        val successBodies =
            listOf(
                shortURL,
                """{"short_url":"$shortURL","shorturl":{"url":"$shortURL"},"short":"$ALIAS","data":"$shortURL","title":"$TITLE"}""",
                """1:{"status":200,"data":{"urlCode":"$ALIAS","longUrl":"$LINK"}}""",
                "<title>$TITLE</title>",
            )
        val badBodies = listOf("$ANSWER $LINK", """{"errorcode":"2","errormessage":"$ANSWER","message":"$ANSWER","url_of":"$LINK"}""")
        val bodies =
            (successBodies + badBodies).map { body ->
                { request: Request<*> -> request.answerThroughQueue(response(200, body)) }
            }
        val httpErrors =
            listOf(400, 404, 500).map { status ->
                { request: Request<*> -> request.failThroughQueue(ServerError(response(status))) }
            }
        val offline = { request: Request<*> ->
            request.failThroughQueue(NoConnectionError(UnknownHostException("Unable to resolve host $HOST")))
        }
        return bodies + httpErrors + offline
    }

    private fun response(
        status: Int,
        body: String = """{"errors":[{"code":"140","detail":"$ANSWER"}],"message":"$ANSWER $LINK"}""",
    ) = NetworkResponse(status, body.toByteArray(), false, 0L, emptyList())

    private fun bitmap() = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
}
