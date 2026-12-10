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
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Volley's Request/VolleyLog touch android.util.Log/SystemClock in static initializers, which
// crash under the default unit-test "not mocked" stub jar, hence Robolectric here.
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class ShareaholicTest {
    private val queue = FakeVolleyQueue()
    private val longURL = "https://example.com"

    @Test
    fun `request url keeps the ampersands of the long URL encoded as %26`() {
        val req = Shareaholic.getCreateRequest(queue, targetURL("https://example.com/a?b=1&c=2"), "", { }, { fail("unexpected error") })

        req.url shouldBe "https://www.shareaholic.com/v2/share/shorten_link?url=https://example.com/a?b=1%26c=2"
    }

    @Test
    fun `request url keeps space, plus and fragment and encodes only the ampersand`() {
        val req =
            Shareaholic.getCreateRequest(
                queue,
                targetURL("https://example.com/a b?q=1&r=2+3#top"),
                "",
                { },
                { fail("unexpected error") },
            )

        req.url shouldBe "https://www.shareaholic.com/v2/share/shorten_link?url=https://example.com/a b?q=1%26r=2+3#top"
    }

    @Test
    fun `request url keeps an already encoded ampersand`() {
        val req = Shareaholic.getCreateRequest(queue, targetURL("https://example.com/a?b=1%26c=2"), "", { }, { fail("unexpected error") })

        req.url shouldBe "https://www.shareaholic.com/v2/share/shorten_link?url=https://example.com/a?b=1%26c=2"
    }

    @Test
    fun `create request succeeds when the response has a data field`() {
        var result: String? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { result = it }, { fail("unexpected error: $it") })

        req.deliverResponse(JSONObject(mapOf("status_code" to "200", "data" to " https://go.shr.lc/abc ")))

        result shouldBe "https://go.shr.lc/abc"
    }

    @Test
    fun `create request fails with Unknown when the response has no data field`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse(JSONObject(mapOf("status_code" to "200")))

        error shouldBe GenerateURLError.Unknown()
    }

    @Test
    fun `create request offline error maps to ServiceOffline`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(NoConnectionError())

        error shouldBe GenerateURLError.ServiceOffline
    }

    @Test
    fun `create request reply that is not JSON maps to ServiceTemporarilyUnavailable`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.answerThroughQueue(NetworkResponse(200, "<html>maintenance</html>".toByteArray(), false, 0L, emptyList()))

        error shouldBe GenerateURLError.ServiceTemporarilyUnavailable("https://www.shareaholic.com")
    }

    @Test
    fun `create request with no status code maps to Unknown`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError("no network"))

        error shouldBe GenerateURLError.Unknown()
    }

    @Test
    fun `create request with a null error body maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(500, ByteArray(0), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(500)
    }

    @Test
    fun `create request with a plain-text 503 error body maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(503, "Service Unavailable".toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(503)
    }

    @Test
    fun `create request with an HTML 404 error body maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val body = "<html><body><h1>404 Not Found</h1></body></html>"

        req.deliverError(VolleyError(NetworkResponse(404, body.toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(404)
    }

    @Test
    fun `create request with an empty error body maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(400, ByteArray(0), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(400)
    }

    @Test
    fun `create request with an error body that is not a JSON object maps to Unknown with the status code`() {
        listOf("""[{"code":"141"}]""", "null", """{"errors":[{"code":"141"}]""").forEach { body ->
            var error: GenerateURLError? = null
            val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

            req.deliverError(VolleyError(NetworkResponse(400, body.toByteArray(), false, 0L, emptyList())))

            error shouldBe GenerateURLError.Unknown(400)
        }
    }

    @Test
    fun `create request with a plain-text 429 error body maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(429, "Too Many Requests".toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(429)
    }

    @Test
    fun `create request with a json error body but no errors field maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(400, """{"foo":"bar"}""".toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(400)
    }

    @Test
    fun `create request maps every known api error code to its GenerateURLError`() {
        val cases =
            mapOf(
                "100" to GenerateURLError.Unknown(1100),
                "101" to GenerateURLError.Unknown(1101),
                "140" to GenerateURLError.Unknown(1140),
                "141" to GenerateURLError.InvalidURL,
                "145" to GenerateURLError.InvalidURL,
                "429" to GenerateURLError.RateLimitExceeded,
            )
        cases.forEach { (code, expected) ->
            var error: GenerateURLError? = null
            val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
            val body = """{"errors":[{"code":"$code"}]}"""

            req.deliverError(VolleyError(NetworkResponse(400, body.toByteArray(), false, 0L, emptyList())))

            error shouldBe expected
        }
    }

    @Test
    fun `create request with an unrecognized api error code and a detail maps to Custom`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val body = """{"errors":[{"code":"999","detail":"something broke"}]}"""

        req.deliverError(VolleyError(NetworkResponse(400, body.toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Custom(400, "something broke")
    }

    @Test
    fun `create request with an unrecognized api error code and no detail maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val body = """{"errors":[{"code":"999"}]}"""

        req.deliverError(VolleyError(NetworkResponse(400, body.toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(400)
    }

    @Test
    fun `create request with a JSON null detail maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val body = """{"errors":[{"code":"999","detail":null}]}"""

        req.deliverError(VolleyError(NetworkResponse(400, body.toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(400)
    }

    @Test
    fun `create request with a JSON null code and a detail maps to Custom`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val body = """{"errors":[{"code":null,"detail":"something broke"}]}"""

        req.deliverError(VolleyError(NetworkResponse(400, body.toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Custom(400, "something broke")
    }

    @Test
    fun `create request with an empty errors array maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val body = """{"errors":[]}"""

        req.deliverError(VolleyError(NetworkResponse(400, body.toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(400)
    }

    @Test
    fun `create request with an errors field that is not a json array maps to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val body = """{"errors":"not an array"}"""

        req.deliverError(VolleyError(NetworkResponse(400, body.toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(400)
    }

    @Test
    fun `create request with a JSON null data maps to Unknown`() {
        var error: GenerateURLError? = null
        val req = Shareaholic.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success: $it") }, { error = it })

        req.deliverResponse(JSONObject("""{"data":null}"""))

        error shouldBe GenerateURLError.Unknown()
    }
}
