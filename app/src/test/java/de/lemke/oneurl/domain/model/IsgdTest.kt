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
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.VolleyError
import de.lemke.oneurl.data.FakeVolleyQueue
import de.lemke.oneurl.data.answerThroughQueue
import de.lemke.oneurl.data.deliverResponse
import io.kotest.matchers.shouldBe
import org.json.JSONObject
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

// Volley's Request/VolleyLog touch android.util.Log/SystemClock in static initializers, which
// crash under the default unit-test "not mocked" stub jar.
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class IsgdTest {
    private val queue = FakeVolleyQueue()
    private val longURL = "https://example.com"

    @Test
    fun `succeeds when the response contains shorturl`() {
        var result: String? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "abc", { result = it }, { fail("unexpected error: $it") })

        req.deliverResponse(JSONObject("""{"shorturl":"https://is.gd/abc"}"""))

        result shouldBe "https://is.gd/abc"
    }

    @Test
    fun `request url omits the shorturl param when alias is blank`() {
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { }, { fail("unexpected error") })

        req.url.contains("&shorturl=") shouldBe false
    }

    @Test
    fun `request url includes shorturl and logstats params when alias is given`() {
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "abc", { }, { fail("unexpected error") })

        req.url.contains("&shorturl=abc&logstats=1") shouldBe true
    }

    @Test
    fun `fails with Unknown when the response has neither errorcode nor shorturl`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse(JSONObject("""{"foo":"bar"}"""))

        error shouldBe GenerateURLError.Unknown(HttpStatusCode.OK)
    }

    @Test
    fun `maps every known errorcode to its GenerateURLError`() {
        val cases =
            listOf(
                """{"errorcode":"1","errormessage":"URL is on our internal blacklist"}""" to GenerateURLError.BlacklistedURL(),
                """{"errorcode":"1","errormessage":"Please enter a valid URL to shorten."}""" to GenerateURLError.InvalidURL,
                """{"errorcode":"2","errormessage":"already exists"}""" to GenerateURLError.AliasAlreadyExists,
                """{"errorcode":"3","errormessage":"rate limit"}""" to GenerateURLError.RateLimitExceeded,
                """{"errorcode":"4","errormessage":"maintenance"}""" to
                    GenerateURLError.ServiceTemporarilyUnavailable(
                        VgdIsgd.Isgd.baseURL,
                    ),
                """{"errorcode":"9","errormessage":"weird error"}""" to GenerateURLError.Custom(9, "weird error"),
            )
        cases.forEach { (json, expected) ->
            var error: GenerateURLError? = null
            val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

            req.deliverResponse(JSONObject(json))

            error shouldBe expected
        }
    }

    @Test
    fun `error ServiceOffline on NoConnectionError`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(NoConnectionError())

        error shouldBe GenerateURLError.ServiceOffline
    }

    @Test
    fun `error Unknown when there is no status code`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError("no network"))

        error shouldBe GenerateURLError.Unknown()
    }

    @Test
    fun `error Unknown with status code when the error body is blank`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(500, ByteArray(0), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(500)
    }

    @Test
    fun `error Unknown with status code when the error body is null`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(404, ByteArray(0), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(404)
    }

    @Test
    fun `error ServiceTemporarilyUnavailable when the reply is not JSON`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.answerThroughQueue(NetworkResponse(200, "Error, database insert failed".toByteArray(), false, 0L, emptyList()))

        error shouldBe GenerateURLError.ServiceTemporarilyUnavailable("https://is.gd")
    }

    @Test
    fun `error ServiceTemporarilyUnavailable when the reply is a JSON array`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.answerThroughQueue(NetworkResponse(200, "[]".toByteArray(), false, 0L, emptyList()))

        error shouldBe GenerateURLError.ServiceTemporarilyUnavailable("https://is.gd")
    }

    @Test
    fun `error Custom with the raw body otherwise`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Isgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(500, "server exploded".toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Custom(500, "server exploded")
    }

    @Test
    fun `isAliasValid accepts letters digits and underscore and rejects other characters`() {
        VgdIsgd.Isgd.aliasConfig.isAliasValid("abc_123") shouldBe true
        VgdIsgd.Isgd.aliasConfig.isAliasValid("abc-123") shouldBe false
        VgdIsgd.Isgd.aliasConfig.isAliasValid("abc 123") shouldBe false
    }

    @Test
    fun `request url encodes the whole long URL as one query parameter`() {
        val req =
            VgdIsgd.Isgd.getCreateRequest(
                queue,
                targetURL("https://example.com/a b?q=1&r=2+3#top"),
                "",
                { },
                { fail("unexpected error") },
            )

        req.url shouldBe "https://is.gd/create.php?format=json&url=https%3A%2F%2Fexample.com%2Fa%20b%3Fq%3D1%26r%3D2%2B3%23top&logstats=1"
    }

    @Test
    fun `request url encodes the long URL before the alias parameters`() {
        val req =
            VgdIsgd.Isgd.getCreateRequest(
                queue,
                targetURL("https://example.com/a b?q=1&r=2+3#top"),
                "abc",
                { },
                { fail("unexpected error") },
            )

        req.url shouldBe
            "https://is.gd/create.php?format=json&url=https%3A%2F%2Fexample.com%2Fa%20b%3Fq%3D1%26r%3D2%2B3%23top&shorturl=abc&logstats=1"
    }

    @Test
    fun `getAnalyticsURL builds a stats url on the is_gd domain`() {
        VgdIsgd.Isgd.getAnalyticsURL("abc") shouldBe "https://is.gd/stats.php?url=abc"
    }
}
