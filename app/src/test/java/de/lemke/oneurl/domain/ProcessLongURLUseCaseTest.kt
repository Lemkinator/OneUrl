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

package de.lemke.oneurl.domain

import de.lemke.commonutils.data.FakeSharedPreferences
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.model.RemovedPart
import de.lemke.oneurl.domain.model.RemovedPart.Parameters
import de.lemke.oneurl.domain.model.RemovedPart.Redirect
import de.lemke.oneurl.domain.model.RemovedPart.SurroundingText
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.differentSpellings
import de.lemke.oneurl.domain.model.sameSpellings
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe
import java.net.URLEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher

private const val TEXT_AROUND = "Look at this https://example.com/a"
private const val WRAPPED = "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa"
private const val TRACKED = "https://example.com/a?id=5&fbclid=Q"
private const val AFFILIATE = "https://www.amazon.de/dp/B0?tag=blog-21"

@OptIn(ExperimentalCoroutinesApi::class)
class ProcessLongURLUseCaseTest : ShouldSpec(
    {
        lateinit var settingsScope: CoroutineScope
        lateinit var userSettings: UserSettings
        lateinit var processLongURL: ProcessLongURLUseCase

        beforeTest {
            settingsScope = CoroutineScope(Job() + UnconfinedTestDispatcher())
            userSettings = UserSettings(FakeSharedPreferences(), settingsScope)
            processLongURL = ProcessLongURLUseCase(userSettings)
        }

        afterTest {
            settingsScope.cancel()
        }

        fun result(text: String) = processLongURL(text)?.result?.value

        fun removed(text: String) = processLongURL(text)?.removed

        context("cleans with the default settings") {
            withData(
                Row(TEXT_AROUND, "https://example.com/a", listOf(SurroundingText)),
                Row("Look (https://example.com/a).", "https://example.com/a", listOf(SurroundingText)),
                Row(
                    "https://en.wikipedia.org/wiki/Cat_(disambiguation) nice",
                    "https://en.wikipedia.org/wiki/Cat_(disambiguation)",
                    listOf(SurroundingText),
                ),
                Row("see \"https://example.com/a\", then", "https://example.com/a", listOf(SurroundingText)),
                Row("https://example.com/a .", "https://example.com/a", listOf(SurroundingText)),
                Row(
                    "Titel\nhttps://youtu.be/dQw4w9WgXcQ?si=abc",
                    "https://youtu.be/dQw4w9WgXcQ",
                    listOf(SurroundingText, Parameters(listOf("si"))),
                ),
                Row("Hi\u00A0HTTPS://example.com/a", "https://example.com/a", listOf(SurroundingText)),
                Row("see http://. or https://example.com/a or https://example.org", "https://example.com/a", listOf(SurroundingText)),
                Row(
                    "https://www.google.com/url?sa=t&url=https%3A%2F%2Fexample.com%2Fa%3Fid%3D5%26fbclid%3DQ&usg=x",
                    "https://example.com/a?id=5",
                    listOf(Redirect("www.google.com"), Parameters(listOf("fbclid"))),
                ),
                Row(
                    "https://l.facebook.com/l.php?u=https%3A%2F%2Fwww.youtube.com%2Fredirect%3Fq%3Dhttps%253A%252F%252Fexample.com" +
                        "%252Fa&h=AT1",
                    "https://example.com/a",
                    listOf(Redirect("l.facebook.com"), Redirect("www.youtube.com")),
                ),
                Row(" example.com/a ", "https://example.com/a"),
                Row("see example.com/a", "https://see example.com/a"),
                Row("example.com/login?next=https://x.com/a nice", "https://example.com/login?next=https://x.com/a nice"),
                Row("see http://.", "https://see http://."),
                Row("<a href=\"https://example.com/a\">my link</a>", "https://example.com/a", listOf(SurroundingText)),
                Row("<https://example.com/a>x y", "https://example.com/a", listOf(SurroundingText)),
                Row("见 https://example.com/a。 好", "https://example.com/a", listOf(SurroundingText)),
                Row("见 https://example.com/a，、！？」 好", "https://example.com/a", listOf(SurroundingText)),
                Row("见 （https://example.com/a） 好", "https://example.com/a", listOf(SurroundingText)),
                Row("见 https://example.com/a（b） 好", "https://example.com/a（b）", listOf(SurroundingText)),
                Row("look https://example.com/a\u200B ok", "https://example.com/a", listOf(SurroundingText)),
                Row("look https://example.com/a\uFEFFok then", "https://example.com/a", listOf(SurroundingText)),
                Row(
                    "https://example.com/a\uFFFD or https://other.example/b",
                    "https://example.com/a\uFFFD or https://other.example/b",
                ),
                Row("see https://[2001:db8::1] now", "https://[2001:db8::1]", listOf(SurroundingText)),
                Row("see https://example.com/a?ids[] now", "https://example.com/a?ids[]", listOf(SurroundingText)),
                Row("see https://example.com/a?x={b} now", "https://example.com/a?x={b}", listOf(SurroundingText)),
                Row("https://example.com/「b」 now", "https://example.com/「b」", listOf(SurroundingText)),
                Row("see (https://example.com/a) now", "https://example.com/a", listOf(SurroundingText)),
                Row("see [https://example.com/a] now", "https://example.com/a", listOf(SurroundingText)),
                Row("see {https://example.com/a} now", "https://example.com/a", listOf(SurroundingText)),
                Row("see 「https://example.com/a」 now", "https://example.com/a", listOf(SurroundingText)),
                Row("(see https://example.com/a_(b)).", "https://example.com/a_(b)", listOf(SurroundingText)),
                Row("[https://example.com/a](https://example.com/b) nice", "https://example.com/b", listOf(SurroundingText)),
                Row("[https://example.com/a](https://example.com/b)", "https://example.com/b", listOf(SurroundingText)),
                Row("[my text](https://example.com/b)", "https://example.com/b", listOf(SurroundingText)),
                Row("[https://[2001:db8::1]](https://example.com/b)", "https://example.com/b", listOf(SurroundingText)),
                Row("[https://example.com/a](page.html) x", "https://[https://example.com/a](page.html) x"),
                Row(
                    "[https://a.example/x](page.html) and https://b.example/y",
                    "https://[https://a.example/x](page.html) and https://b.example/y",
                ),
                Row(
                    "see https://a.example/x](1) or https://b.example/y",
                    "https://see https://a.example/x](1) or https://b.example/y",
                ),
                Row("“https://example.com/a”", "https://example.com/a", listOf(SurroundingText)),
                Row("„https://example.com/a“", "https://example.com/a", listOf(SurroundingText)),
                Row("«https://example.com/a»", "https://example.com/a", listOf(SurroundingText)),
                Row("“https://example.com/a”suffix", "https://example.com/a", listOf(SurroundingText)),
                Row("„https://example.com/a“suffix", "https://example.com/a", listOf(SurroundingText)),
                Row("«https://example.com/a»suffix", "https://example.com/a", listOf(SurroundingText)),
                Row("see https://example.com/a?x[0](1) now", "https://example.com/a?x[0](1)", listOf(SurroundingText)),
                Row("<https://example.com/a>", "https://example.com/a", listOf(SurroundingText)),
                Row("(https://example.com/a)", "https://example.com/a", listOf(SurroundingText)),
                Row("\"https://example.com/a\"", "https://example.com/a", listOf(SurroundingText)),
                Row("https://example.com/a?x=<b", "https://example.com/a?x=<b"),
                Row("see https://example.com/a\\b now", "https://example.com/a\\b", listOf(SurroundingText)),
                Row("see https://[ now", "https://see https://[ now"),
                Row(AFFILIATE, AFFILIATE),
            ) { row ->
                result(row.text) shouldBe row.result
                removed(row.text) shouldBe row.removed
            }

            should("keep the text as it is sent today as the original") {
                processLongURL(TEXT_AROUND)?.original?.value shouldBe "https://Look at this https://example.com/a"
            }

            should("return null for blank text") {
                processLongURL(" \n") shouldBe null
            }
        }

        should("trim thousands of closing brackets after a link") {
            result("see https://example.com/a" + ")".repeat(100_000) + " now") shouldBe "https://example.com/a"
        }

        context("a switch turns off its own feature only") {
            should("send text with a link as it is without the link finder") {
                userSettings.findLinkInText = false
                removed(TEXT_AROUND) shouldBe emptyList()
                result(TEXT_AROUND) shouldBe "https://Look at this https://example.com/a"
                result(WRAPPED) shouldBe "https://example.com/a"
                result(TRACKED) shouldBe "https://example.com/a?id=5"
            }

            should("keep a redirect link without unwrapping") {
                userSettings.unwrapRedirects = false
                result(WRAPPED) shouldBe WRAPPED
                result(TEXT_AROUND) shouldBe "https://example.com/a"
                result(TRACKED) shouldBe "https://example.com/a?id=5"
            }

            should("keep tracking parts without tracking removal") {
                userSettings.removeTracking = false
                result(TRACKED) shouldBe TRACKED
                result(TEXT_AROUND) shouldBe "https://example.com/a"
                result(WRAPPED) shouldBe "https://example.com/a"
            }

            should("remove affiliate codes when the user turns it on") {
                userSettings.removeAffiliateCodes = true
                result(AFFILIATE) shouldBe "https://www.amazon.de/dp/B0"
                removed(AFFILIATE) shouldBe listOf(Parameters(listOf("tag")))
            }
        }

        should("stop after five rounds") {
            val wrappers =
                generateSequence("https://example.com") { "https://www.google.com/url?q=" + URLEncoder.encode(it, "UTF-8") }
                    .take(7)
                    .toList()
            result(wrappers[6]) shouldBe wrappers[1]
            removed(wrappers[6]) shouldBe List(5) { Redirect("www.google.com") }
        }

        context("leaves a link without a match as it is") {
            withData((sameSpellings + differentSpellings).map { it.first }.distinct()) { text ->
                result(text) shouldBe TargetURL.from(text)?.value
                removed(text) shouldBe emptyList()
            }
        }
    },
)

private data class Row(
    val text: String,
    val result: String,
    val removed: List<RemovedPart> = emptyList(),
)
