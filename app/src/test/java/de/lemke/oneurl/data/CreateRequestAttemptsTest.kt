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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.volley.ExecutorDelivery
import com.android.volley.Request
import com.android.volley.RequestQueue
import com.android.volley.toolbox.BaseHttpStack
import com.android.volley.toolbox.BasicNetwork
import com.android.volley.toolbox.HttpResponse
import com.android.volley.toolbox.NoCache
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.ShortURLProviderCompanion
import de.lemke.oneurl.domain.model.StatisticsError
import de.lemke.oneurl.domain.model.StatisticsProvider
import de.lemke.oneurl.domain.model.StatisticsResult
import de.lemke.oneurl.domain.model.targetURL
import de.lemke.oneurl.domain.testUrl
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import java.net.SocketTimeoutException
import java.time.Clock
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import javax.inject.Provider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Asks every service through Volley's own network code over a fake HTTP stack that counts what goes out. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class CreateRequestAttemptsTest {
    private val providers = ShortURLProviderCompanion.providersFor(Locale.GERMAN)
    private val sent = CopyOnWriteArrayList<Int>()
    private var answer: () -> HttpResponse = { error("no answer set") }
    private val requestQueue =
        RequestQueue(
            NoCache(),
            BasicNetwork(
                object : BaseHttpStack() {
                    override fun executeRequest(
                        request: Request<*>,
                        additionalHeaders: Map<String, String>,
                    ): HttpResponse {
                        sent += request.timeoutMs
                        return answer()
                    }
                },
            ),
            1,
            ExecutorDelivery(Runnable::run),
        ).apply { start() }
    private val volleyQueue = DefaultVolleyQueue(Provider { requestQueue })
    private val client = DefaultShortURLClient(volleyQueue, FakeApiKeyStore(ApiKey.ofOrNull("abc123")), Clock.systemUTC())

    @After
    fun stopRequestQueue() = requestQueue.stop()

    @Test
    fun `a create request that times out after 15 seconds goes out once and reads as a timeout of the provider`() =
        runTest {
            answer = { throw SocketTimeoutException() }

            providers.forEach { provider ->
                sent.clear()

                val result = client.create(provider, targetURL("https://example.com"), "abcde")

                withClue(provider.name) {
                    sent shouldBe listOf(15_000)
                    result shouldBe GenerateURLResult.Failure(GenerateURLError.Timeout(provider.name))
                }
            }
        }

    @Test
    fun `a create request the service refuses with 401 or 403 goes out once`() =
        runTest {
            listOf(401, 403).forEach { status ->
                answer = { HttpResponse(status, emptyList(), "refused".toByteArray()) }

                providers.forEach { provider ->
                    sent.clear()

                    client.create(provider, targetURL("https://example.com"), "abcde")

                    withClue("${provider.name}, $status") { sent shouldBe listOf(15_000) }
                }
            }
        }

    @Test
    fun `a key check that is refused or times out goes out once`() =
        runTest {
            val apiKey = checkNotNull(ApiKey.ofOrNull("abc123"))
            val client = DefaultKeyCheckClient(volleyQueue)

            listOf(401 to KeyCheck.Unknown, 403 to KeyCheck.NoAccess).forEach { (status, expected) ->
                sent.clear()
                answer = { HttpResponse(status, emptyList(), "refused".toByteArray()) }

                client.check(KeyService.Tly, apiKey) shouldBe expected

                withClue(status) { sent shouldBe listOf(15_000) }
            }

            sent.clear()
            answer = { throw SocketTimeoutException() }

            client.check(KeyService.Tly, apiKey) shouldBe KeyCheck.NoAnswer

            sent shouldBe listOf(15_000)
        }

    @Test
    fun `a statistics request goes out once after a timeout, a 401 and a 403`() =
        runTest {
            val answers: List<() -> HttpResponse> =
                listOf(
                    { throw SocketTimeoutException() },
                    { HttpResponse(401, emptyList(), "refused".toByteArray()) },
                    { HttpResponse(403, emptyList(), "refused".toByteArray()) },
                )

            answers.forEach { next ->
                answer = next

                providers.filterIsInstance<StatisticsProvider>().forEach { provider ->
                    sent.clear()

                    val result = client.statistics(provider, testUrl("${provider.baseURL}/abc", provider))

                    withClue(provider.name) {
                        sent shouldBe listOf(15_000)
                        result shouldBe StatisticsResult.Failure(StatisticsError.NoAnswer)
                    }
                }
            }
        }
}
