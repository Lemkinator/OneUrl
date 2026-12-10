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
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.VolleyError
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeVolleyQueue
import de.lemke.oneurl.data.deliverResponse
import io.kotest.matchers.shouldBe
import java.time.ZonedDateTime
import org.json.JSONArray
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Volley's Request/VolleyLog touch android.util.Log/SystemClock in static initializers, which
// crash under the default unit-test "not mocked" stub jar, hence Robolectric here.
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class TinubeTest {
    private val queue = FakeVolleyQueue()
    private val realContext = ApplicationProvider.getApplicationContext<Context>()
    private val longURL = "https://example.com"

    @Test
    fun `create request sends the expected next-action header`() {
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "abc", { }, { fail("unexpected error") })

        req.headers shouldBe mapOf("next-action" to "74b2f223fe2b6e65737e07eeabae72c67abf76b2")
    }

    @Test
    fun `create request body contains the longURL and alias as urlCode`() {
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "abc", { }, { fail("unexpected error") })

        String(req.body!!, Charsets.UTF_8) shouldBe """[{"longUrl":"https:\/\/example.com","urlCode":"abc"}]"""
    }

    @Test
    fun `succeeds with the short url when status is ok and a urlCode is present`() {
        var result: String? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { result = it }, { fail("unexpected error: $it") })
        val response = """1:{"status":200,"data":{"urlCode":"Nx1ByyelU","longUrl":"$longURL"}}"""

        req.deliverResponse(response)

        result shouldBe "https://tinu.be/Nx1ByyelU"
    }

    @Test
    fun `status 208 maps to AliasAlreadyExists`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "abc", { fail("unexpected success") }, { error = it })
        val response = """1:{"status":208,"data":"The suffix is already in use"}"""

        req.deliverResponse(response)

        error shouldBe GenerateURLError.AliasAlreadyExists
    }

    @Test
    fun `an unrecognized status maps to Unknown with that status`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val response = """1:{"status":400,"data":"bad request"}"""

        req.deliverResponse(response)

        error shouldBe GenerateURLError.Unknown(400)
    }

    @Test
    fun `an unparseable response maps to Unknown with status 200`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse("this response has no recognizable status marker")

        error shouldBe GenerateURLError.Unknown(200)
    }

    @Test
    fun `a response whose status marker has no value maps to Unknown with status 200`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse("1:abc,def")

        error shouldBe GenerateURLError.Unknown(200)
    }

    @Test
    fun `a response whose status is not a number maps to Unknown with status 200`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse("""1:{"status":"ok"}""")

        error shouldBe GenerateURLError.Unknown(200)
    }

    @Test
    fun `offline error maps to ServiceOffline`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(NoConnectionError())

        error shouldBe GenerateURLError.ServiceOffline
    }

    @Test
    fun `error with no status code maps to Unknown`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError("no network"))

        error shouldBe GenerateURLError.Unknown()
    }

    @Test
    fun `error with a status code maps to Unknown with that status`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(500, ByteArray(0), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(500)
    }

    @Test
    fun `status ok without a urlCode maps to Unknown 200`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })
        val response = """1:{"status":200,"data":{"longUrl":"$longURL"}}"""

        req.deliverResponse(response)

        error shouldBe GenerateURLError.Unknown(200)
    }

    @Test
    fun `error with a status code and a null response body maps to Unknown with that status`() {
        var error: GenerateURLError? = null
        val req = Tinube.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(404, ByteArray(0), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(404)
    }

    @Test
    fun `isAliasValid accepts alphanumerics, underscores and hyphens, rejects other characters`() {
        Tinube.aliasConfig.isAliasValid("abc_123-xyz") shouldBe true
        Tinube.aliasConfig.isAliasValid("abc.123") shouldBe false
    }

    @Test
    fun `getURLClickCount resolves the click count from the clicks field`() {
        var clicks: Int? = -1
        val url = URL("https://tinu.be/abc", longURL, Tinube, false, "", "", ZonedDateTime.now())

        Tinube.getURLClickCount(queue, url) { clicks = it }
        queue.added.single().deliverResponse("""{"clicks":7}""")

        clicks shouldBe 7
    }

    @Test
    fun `getURLClickCount resolves to null on an unparseable response`() {
        var clicks: Int? = -1
        val url = URL("https://tinu.be/abc", longURL, Tinube, false, "", "", ZonedDateTime.now())

        Tinube.getURLClickCount(queue, url) { clicks = it }
        queue.added.single().deliverResponse("not json")

        clicks shouldBe null
    }

    @Test
    fun `getURLClickCount resolves to null on error`() {
        var clicks: Int? = -1
        val url = URL("https://tinu.be/abc", longURL, Tinube, false, "", "", ZonedDateTime.now())

        Tinube.getURLClickCount(queue, url) { clicks = it }
        queue.added.single().deliverError(VolleyError("no network"))

        clicks shouldBe null
    }

    @Test
    fun `request body is a JSON array that carries the long URL unchanged`() {
        val req =
            Tinube.getCreateRequest(
                queue,
                targetURL("https://example.com/a b?q=1&r=2+3#top"),
                "abc",
                { },
                { fail("unexpected error") },
            )

        val entry = JSONArray(String(req.body!!, Charsets.UTF_8)).getJSONObject(0)

        entry.getString("longUrl") shouldBe "https://example.com/a b?q=1&r=2+3#top"
        entry.getString("urlCode") shouldBe "abc"
    }

    @Test
    fun `getInfoContents returns the alias and analytics info`() {
        val infoContents = Tinube.getInfoContents(realContext)

        infoContents.size shouldBe 2
        infoContents[0].title shouldBe realContext.getString(R.string.alias)
        infoContents[0].linkOrDescription shouldBe
            realContext.getString(
                R.string.alias_text,
                Tinube.aliasConfig.minAliasLength,
                Tinube.aliasConfig.maxAliasLength,
                Tinube.aliasConfig.allowedAliasCharacters,
            )
        infoContents[1].title shouldBe realContext.getString(R.string.analytics)
        infoContents[1].linkOrDescription shouldBe realContext.getString(R.string.analytics_text)
    }
}
