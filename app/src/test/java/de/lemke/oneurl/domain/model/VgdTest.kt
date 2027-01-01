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
class VgdTest {
    private val queue = FakeVolleyQueue()
    private val longURL = "https://example.com"

    @Test
    fun `succeeds when the response contains shorturl`() {
        var result: String? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "abc", { result = it }, { fail("unexpected error: $it") })

        req.deliverResponse(JSONObject("""{"shorturl":"https://v.gd/abc"}"""))

        result shouldBe "https://v.gd/abc"
    }

    @Test
    fun `request url includes shorturl and logstats params when alias is given`() {
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "abc", { }, { fail("unexpected error") })

        req.url.contains("&shorturl=abc&logstats=1") shouldBe true
    }

    @Test
    fun `errorcode 4 maps to ServiceTemporarilyUnavailable with the v_gd base url`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse(JSONObject("""{"errorcode":"4","errormessage":"maintenance"}"""))

        error shouldBe GenerateURLError.ServiceTemporarilyUnavailable(VgdIsgd.Vgd.baseURL)
    }

    @Test
    fun `errorcode 1 with a JSON null errormessage maps to InvalidURL`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse(JSONObject("""{"errorcode":"1","errormessage":null}"""))

        error shouldBe GenerateURLError.InvalidURL
    }

    @Test
    fun `unrecognized errorcode with a JSON null errormessage maps to Custom with the code and no text`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse(JSONObject("""{"errorcode":"9","errormessage":null}"""))

        error shouldBe GenerateURLError.Custom(9, "")
    }

    @Test
    fun `unrecognized non-numeric errorcode without an errormessage maps to Custom with the HTTP status and no text`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse(JSONObject("""{"errorcode":"x"}"""))

        error shouldBe GenerateURLError.Custom(HttpStatusCode.OK, "")
    }

    @Test
    fun `unrecognized errorcode with an errormessage maps to Custom with the code as status and the message`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse(JSONObject("""{"errorcode":"9","errormessage":"odd"}"""))

        error shouldBe GenerateURLError.Custom(9, "odd")
    }

    @Test
    fun `error ServiceOffline on NoConnectionError`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(NoConnectionError())

        error shouldBe GenerateURLError.ServiceOffline
    }

    @Test
    fun `error ServiceTemporarilyUnavailable when the reply is not JSON`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.answerThroughQueue(NetworkResponse(200, "Error, database insert failed".toByteArray(), false, 0L, emptyList()))

        error shouldBe GenerateURLError.ServiceTemporarilyUnavailable("https://v.gd")
    }

    @Test
    fun `request url encodes the whole long URL as one query parameter`() {
        val req =
            VgdIsgd.Vgd.getCreateRequest(
                queue,
                targetURL("https://example.com/a b?q=1&r=2+3#top"),
                "",
                { },
                { fail("unexpected error") },
            )

        req.url shouldBe "https://v.gd/create.php?format=json&url=https%3A%2F%2Fexample.com%2Fa%20b%3Fq%3D1%26r%3D2%2B3%23top&logstats=1"
    }

    @Test
    fun `request url encodes the long URL before the alias parameters`() {
        val req =
            VgdIsgd.Vgd.getCreateRequest(
                queue,
                targetURL("https://example.com/a b?q=1&r=2+3#top"),
                "abc",
                { },
                { fail("unexpected error") },
            )

        req.url shouldBe
            "https://v.gd/create.php?format=json&url=https%3A%2F%2Fexample.com%2Fa%20b%3Fq%3D1%26r%3D2%2B3%23top&shorturl=abc&logstats=1"
    }

    @Test
    fun `getAnalyticsURL builds a stats url on the v_gd domain`() {
        VgdIsgd.Vgd.getAnalyticsURL("abc") shouldBe "https://v.gd/stats.php?url=abc"
    }

    @Test
    fun `create request with a JSON null shorturl maps to Unknown`() {
        var error: GenerateURLError? = null
        val req = VgdIsgd.Vgd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success: $it") }, { error = it })

        req.deliverResponse(JSONObject("""{"shorturl":null}"""))

        error shouldBe GenerateURLError.Unknown(200)
    }
}
