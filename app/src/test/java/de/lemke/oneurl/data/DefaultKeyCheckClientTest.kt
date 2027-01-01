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
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.Request
import com.android.volley.VolleyError
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DefaultKeyCheckClientTest {
    private val apiKey = checkNotNull(ApiKey.ofOrNull("abc123"))
    private val queue = FakeVolleyQueue()
    private val client = DefaultKeyCheckClient(queue)

    private suspend fun checkAnsweredWith(error: VolleyError): KeyCheck {
        queue.onAdd = { it.deliverError(error) }
        return client.check(KeyService.Tly, apiKey)
    }

    @Test
    fun `check reads the links of the account with the key and creates nothing`() =
        runTest {
            queue.onAdd = { it.deliverResponse(JSONObject()) }

            client.check(KeyService.Tly, apiKey) shouldBe KeyCheck.Accepted

            val request = queue.added.single()
            request.method shouldBe Request.Method.GET
            request.url shouldBe "https://api.t.ly/api/v1/link/list"
            request.body shouldBe null
            request.headers shouldBe mapOf("accept" to "application/json", "authorization" to "Bearer abc123")
        }

    @Test
    fun `check tells an unknown key, a missing access and no answer apart`() =
        runTest {
            val expected =
                mapOf(
                    401 to KeyCheck.Unknown,
                    402 to KeyCheck.NoAccess,
                    403 to KeyCheck.NoAccess,
                    429 to KeyCheck.NoAnswer,
                    500 to KeyCheck.NoAnswer,
                )

            expected.forEach { (status, result) ->
                withClue("status $status") {
                    checkAnsweredWith(VolleyError(NetworkResponse(status, ByteArray(0), false, 0L, emptyList()))) shouldBe result
                }
            }
        }

    @Test
    fun `check has no answer without a response`() =
        runTest {
            checkAnsweredWith(NoConnectionError()) shouldBe KeyCheck.NoAnswer
        }

    @Test
    fun `a cancelled check cancels its request`() =
        runTest {
            val check = launch { client.check(KeyService.Tly, apiKey) }
            runCurrent()

            check.cancel()
            runCurrent()

            queue.added.single().isCanceled shouldBe true
        }
}
