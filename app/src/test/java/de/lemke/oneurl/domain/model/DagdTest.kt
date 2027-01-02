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
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.Request
import com.android.volley.TimeoutError
import com.android.volley.VolleyError
import de.lemke.oneurl.data.FakeVolleyQueue
import de.lemke.oneurl.data.deliverResponse
import io.kotest.matchers.shouldBe
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

// Volley's Request/VolleyLog touch android.util.Log/SystemClock in static initializers, which
// crash under the default unit-test "not mocked" stub jar, hence Robolectric here.
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DagdTest {
    private val queue = FakeVolleyQueue()
    private val longURL = "https://example.com"

    @Test
    fun `blank alias succeeds when da-gd returns a short url`() {
        var result: String? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "", { result = it }, { fail("unexpected error: $it") })

        req.deliverResponse("https://da.gd/abc")

        result shouldBe "https://da.gd/abc"
    }

    @Test
    fun `blank alias fails with Unknown when the response is unrecognized`() {
        var error: GenerateURLError? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverResponse("not a da.gd url")

        error shouldBe GenerateURLError.Unknown(200)
    }

    @Test
    fun `a free alias is created without a lookup`() {
        var result: String? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "abc", { result = it }, { fail("unexpected error: $it") })

        req.deliverResponse("https://da.gd/abc")

        req.url shouldBe "https://da.gd/shorten?url=https%3A%2F%2Fexample.com&shorturl=abc"
        result shouldBe "https://da.gd/abc"
        queue.added shouldBe emptyList()
    }

    @Test
    fun `a taken alias is looked up`() {
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "abc", { fail("unexpected success") }, { fail("unexpected error") })

        req.deliverError(aliasTakenError())

        queue.added.single().url shouldBe "https://da.gd/coshorten/abc"
    }

    @Test
    fun `a taken alias that points to the same long url succeeds`() {
        listOf(
            "https://example.com" to "https://example.com",
            "https://example.com" to "https://example.com\n",
            "https://example.com?a=1&b=2" to "example.com?a=1%26b=2\n",
            "https://example.com?a=1&b=2" to "https://example.com?a=1&b=2\n",
        ).forEach { (longURL, storedURL) ->
            lookUpTakenAlias(longURL) { it.deliverResponse(storedURL) } shouldBe GenerateURLResult.Success("https://da.gd/abc")
        }
    }

    @Test
    fun `a taken alias that points elsewhere fails with AliasAlreadyExists`() {
        listOf("https://other.example.com", "").forEach { storedURL ->
            lookUpTakenAlias(longURL) { it.deliverResponse(storedURL) } shouldBe
                GenerateURLResult.Failure(GenerateURLError.AliasAlreadyExists)
        }
    }

    @Test
    fun `a taken alias whose lookup fails stays AliasAlreadyExists`() {
        listOf(
            NoConnectionError(),
            TimeoutError(),
            VolleyError(NetworkResponse(404, ByteArray(0), false, 0L, emptyList())),
        ).forEach { lookupError ->
            lookUpTakenAlias(longURL) { it.deliverError(lookupError) } shouldBe
                GenerateURLResult.Failure(GenerateURLError.AliasAlreadyExists)
        }
    }

    @Test
    fun `a refused create request with an alias is not looked up`() {
        var error: GenerateURLError? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "abc", { fail("unexpected success") }, { error = it })

        req.deliverError(
            VolleyError(NetworkResponse(400, "Custom short URL contained invalid characters.".toByteArray(), false, 0L, emptyList())),
        )

        error shouldBe GenerateURLError.InvalidAlias
        queue.added shouldBe emptyList()
    }

    private fun aliasTakenError() =
        VolleyError(NetworkResponse(400, "Short URL already taken. Pick a different one.".toByteArray(), false, 0L, emptyList()))

    /** Creates the alias `abc` for [longURL], answers that it is taken and lets [answerLookup] answer the lookup. */
    private fun lookUpTakenAlias(
        longURL: String,
        answerLookup: (Request<*>) -> Unit,
    ): GenerateURLResult? {
        var result: GenerateURLResult? = null
        queue.onAdd = answerLookup
        Dagd
            .getCreateRequest(
                queue,
                targetURL(longURL),
                "abc",
                { result = GenerateURLResult.Success(it) },
                { result = GenerateURLResult.Failure(it) },
            ).deliverError(aliasTakenError())
        return result
    }

    @Test
    fun `request url encodes the whole long URL as one query parameter`() {
        val req = Dagd.getCreateRequest(queue, targetURL("https://example.com/a b?q=1&r=2+3#top"), "", { }, { fail("unexpected error") })

        req.url shouldBe "https://da.gd/shorten?url=https%3A%2F%2Fexample.com%2Fa%20b%3Fq%3D1%26r%3D2%2B3%23top"
    }

    @Test
    fun `create request maps every known error message to its GenerateURLError`() {
        val cases =
            mapOf(
                "Long URL cannot be empty" to GenerateURLError.InvalidURL,
                "Long URL must have http:// or https:// scheme." to GenerateURLError.InvalidURL,
                "Long URL is not a valid URL." to GenerateURLError.InvalidURL,
                "Short URL already taken. Pick a different one." to GenerateURLError.AliasAlreadyExists,
                "Custom short URL contained invalid characters." to GenerateURLError.InvalidAlias,
            )
        cases.forEach { (message, expected) ->
            var error: GenerateURLError? = null
            val req = Dagd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

            req.deliverError(VolleyError(NetworkResponse(400, message.toByteArray(), false, 0L, emptyList())))

            error shouldBe expected
        }
    }

    @Test
    fun `create request falls back to Custom for an unrecognized error message`() {
        var error: GenerateURLError? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(500, "server exploded".toByteArray(), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Custom(500, "server exploded")
    }

    @Test
    fun `create request maps a blank error body to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(500, ByteArray(0), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(500)
    }

    @Test
    fun `create request maps a null error body to Unknown with the status code`() {
        var error: GenerateURLError? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError(NetworkResponse(500, ByteArray(0), false, 0L, emptyList())))

        error shouldBe GenerateURLError.Unknown(500)
    }

    @Test
    fun `create request offline error maps to ServiceOffline`() {
        var error: GenerateURLError? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(NoConnectionError())

        error shouldBe GenerateURLError.ServiceOffline
    }

    @Test
    fun `create request with no status code maps to Unknown`() {
        var error: GenerateURLError? = null
        val req = Dagd.getCreateRequest(queue, targetURL(longURL), "", { fail("unexpected success") }, { error = it })

        req.deliverError(VolleyError("no network"))

        error shouldBe GenerateURLError.Unknown()
    }

    @Test
    fun `isAliasValid accepts alphanumerics and underscores, rejects other characters`() {
        Dagd.aliasConfig.isAliasValid("abc_DEF_123") shouldBe true
        Dagd.aliasConfig.isAliasValid("abc-123") shouldBe false
        Dagd.aliasConfig.isAliasValid("") shouldBe false
    }

    @Test
    fun `info contents lead with the preview page hint for new links`() {
        val context = ApplicationProvider.getApplicationContext<Application>()

        val infoContents = Dagd.getInfoContents(context)

        infoContents.map { it.title } shouldBe listOf("Hint before redirecting", "Custom alias", "Statistics")
        infoContents[0].linkOrDescription shouldBe
            "New links show a preview page in the browser before redirecting, until a cooldown ends. " +
            "Older links redirect directly."
        infoContents[0].icon shouldBe dev.oneuiproject.oneui.R.drawable.ic_oui_confirm_before_next_action
    }

    @Test
    @Config(application = Application::class, sdk = [36], qualifiers = "de")
    fun `info contents show the German preview page hint`() {
        val context = ApplicationProvider.getApplicationContext<Application>()

        val infoContents = Dagd.getInfoContents(context)

        infoContents[0].title shouldBe "Hinweis vor Weiterleitung"
        infoContents[0].linkOrDescription shouldBe
            "Neue Links zeigen im Browser vor der Weiterleitung eine Vorschauseite, bis eine Wartezeit endet. " +
            "Ältere Links leiten direkt weiter."
    }
}
