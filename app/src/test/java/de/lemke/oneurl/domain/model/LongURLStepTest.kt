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

import io.kotest.core.spec.style.ShouldSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe

class LongURLStepTest : ShouldSpec(
    {
        val removeTracking = RemoveParameters(TRACKING_RULES)
        val removeAffiliateCodes = RemoveParameters(AFFILIATE_RULES)
        val unwrapRedirects = UnwrapRedirects(REDIRECT_RULES)

        context("removes tracking parts and keeps every other character") {
            withData(
                Removal("https://example.com/a?utm_source=x&id=5", "https://example.com/a?id=5", listOf("utm_source")),
                Removal("https://example.com/a?b=1%26c=2&fbclid=Q#top", "https://example.com/a?b=1%26c=2#top", listOf("fbclid")),
                Removal("https://example.com/a?fbclid=Q", "https://example.com/a", listOf("fbclid")),
                Removal("https://example.com/a?fbclid=Q#top", "https://example.com/a#top", listOf("fbclid")),
                Removal("https://example.com/a?fbclid=Q&", "https://example.com/a", listOf("fbclid")),
                Removal("https://example.com/a?fbclid", "https://example.com/a", listOf("fbclid")),
                Removal("https://example.com/f?utm_source=x&%zz=1", "https://example.com/f?%zz=1", listOf("utm_source")),
                Removal("example.com/a ?fbclid=Q", "https://example.com/a", listOf("fbclid")),
                Removal("https://example.com/a ?fbclid=Q", "https://example.com/a", listOf("fbclid")),
                Removal(
                    "https://User:p@EXAMPLE.com:8443/A%2fb;v=1/?a=&b&a=+x&utm_source=1#f",
                    "https://User:p@EXAMPLE.com:8443/A%2fb;v=1/?a=&b&a=+x#f",
                    listOf("utm_source"),
                ),
                Removal("https://youtu.be/dQw4w9WgXcQ?si=abc&t=42", "https://youtu.be/dQw4w9WgXcQ?t=42", listOf("si")),
                Removal("https://m.youtube.com/watch?v=1&si=abc", "https://m.youtube.com/watch?v=1", listOf("si")),
                Removal("https://open.spotify.com/track/1?si=abc", "https://open.spotify.com/track/1", listOf("si")),
                Removal("https://example.com/a?fbclid=1&id=5&id=6&fbclid=2", "https://example.com/a?id=5&id=6", listOf("fbclid")),
                Removal("https://example.com/a?&&id=5&utm_source=x&", "https://example.com/a?&&id=5&", listOf("utm_source")),
                Removal(
                    "https://example.com/a?utm_medium=1&gclid=2&gbraid=3&wbraid=4&_gl=5&srsltid=6&fbclid=7&msclkid=8&ttclid=9" +
                        "&twclid=10&li_fat_id=11&yclid=12&ScCid=13&epik=14&rdt_cid=15&mc_cid=16&mc_eid=17&_hsenc=18&_hsmi=19" +
                        "&hsCtaTracking=20",
                    "https://example.com/a",
                    listOf(
                        "utm_medium",
                        "gclid",
                        "gbraid",
                        "wbraid",
                        "_gl",
                        "srsltid",
                        "fbclid",
                        "msclkid",
                        "ttclid",
                        "twclid",
                        "li_fat_id",
                        "yclid",
                        "ScCid",
                        "epik",
                        "rdt_cid",
                        "mc_cid",
                        "mc_eid",
                        "_hsenc",
                        "_hsmi",
                        "hsCtaTracking",
                    ),
                ),
            ) { removal ->
                removeTracking.shouldRemove(removal)
            }
        }

        context("marks what it removes in place") {
            withData(
                "?utm_source=x&id=5" to "?⟦utm_source=x&⟧id=5",
                "?id=5&utm_source=x&b=2" to "?id=5&⟦utm_source=x&⟧b=2",
                "?id=5&fbclid=Q" to "?id=5⟦&fbclid=Q⟧",
                "?fbclid=1&id=5&id=6&fbclid=2" to "?⟦fbclid=1&⟧id=5&id=6⟦&fbclid=2⟧",
                "?id=5&utm_source=x&fbclid=Q" to "?id=5⟦&utm_source=x⟧⟦&fbclid=Q⟧",
                "?fbclid=Q" to "⟦?fbclid=Q⟧",
                "?utm_source=x&fbclid=Q" to "⟦?utm_source=x⟧⟦&fbclid=Q⟧",
                "?fbclid=Q&" to "⟦?fbclid=Q&⟧",
                "?&fbclid=Q" to "⟦?&fbclid=Q⟧",
                "?&&id=5&utm_source=x&" to "?&&id=5&⟦utm_source=x&⟧",
                "?fbclid=Q#top" to "⟦?fbclid=Q⟧#top",
                "?b=1%26c=2&fbclid=Q#top" to "?b=1%26c=2⟦&fbclid=Q⟧#top",
                "\u0020?fbclid=Q" to "⟦\u0020?fbclid=Q⟧",
                "?id=5\u0020&fbclid=Q" to "?id=5⟦\u0020&fbclid=Q⟧",
                "?q=café😀&fbclid=😀" to "?q=café😀⟦&fbclid=😀⟧",
            ) { (tail, marked) ->
                removeTracking.editing("https://example.com/a$tail").marked() shouldBe "https://example.com/a$marked"
            }
        }

        context("leaves a link without tracking parts") {
            withData(
                "https://example.com/a",
                "https://x.com/a/status/1?s=20&t=Zz",
                "https://example.com/a?t=5&s=2&si=1",
                "https://example.com/a?UTM_source=x",
                "https://example.com/a?sccid=x",
                "https://example.com/a#?fbclid=Q",
                "https://example.com/a?utm_source=x;id=5",
                "https://example.com/a?utm_source;id=5",
            ) { text ->
                removeTracking.edit(target(text)) shouldBe null
            }
        }

        context("leaves a link whole whose signature name is encoded or behind a semicolon") {
            withData(
                "https://example.com/f?utm_source=x&%73ig=ab",
                "https://example.com/f?utm_source=x&id=5;sig=ab",
            ) { text ->
                removeTracking.edit(target(text)) shouldBe null
            }
        }

        context("leaves a signed link whole") {
            withData("signature", "Sig", "X-Amz-Signature", "x-goog-signature") { name ->
                removeTracking.edit(target("https://example.com/f?utm_source=x&$name=ab")) shouldBe null
            }
        }

        context("removes affiliate codes on the shop they belong to") {
            withData(
                Removal("https://www.amazon.de/dp/B0?tag=blog-21&th=1", "https://www.amazon.de/dp/B0?th=1", listOf("tag")),
                Removal(
                    "https://amazon.co.uk/dp/B0?ascsubtag=1&linkCode=2&linkId=3",
                    "https://amazon.co.uk/dp/B0",
                    listOf("ascsubtag", "linkCode", "linkId"),
                ),
                Removal(
                    "https://www.ebay.de/itm/3?var=6&mkevt=1&mkcid=1&mkrid=707-53477-19255-0&campid=1234567890&toolid=10050" +
                        "&customid=abc",
                    "https://www.ebay.de/itm/3?var=6",
                    listOf("mkevt", "mkcid", "mkrid", "campid", "toolid", "customid"),
                ),
            ) { removal ->
                removeAffiliateCodes.shouldRemove(removal)
            }

            should("leave the same name on another site") {
                removeAffiliateCodes.edit(target("https://example.com/?tag=news")) shouldBe null
            }
        }

        context("unwraps a redirect link") {
            withData(
                Unwrap("https://www.google.com/url?q=https://example.com/a%3Fb%3D1%26c%3D2&sa=D", "https://example.com/a?b=1&c=2"),
                Unwrap("https://www.google.co.uk/url?q=https%3A%2F%2Fexample.com%2Fa", "https://example.com/a", "www.google.co.uk"),
                Unwrap(
                    "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa%2Bb%252Fc%23top",
                    "https://example.com/a+b%2Fc#top",
                ),
                Unwrap("https://www.google.com/url?q=other&url=https%3A%2F%2Fexample.com", "https://example.com"),
                Unwrap("https://www.youtube.com/redirect?q=https%3A%2F%2Fexample.com", "https://example.com", "www.youtube.com"),
                Unwrap(
                    "https://steamcommunity.com/linkfilter/?u=https%3A%2F%2Fexample.com%2Fa",
                    "https://example.com/a",
                    "steamcommunity.com",
                ),
                Unwrap("https://www.linkedin.com/safety/go?url=https%3A%2F%2Fexample.com", "https://example.com", "www.linkedin.com"),
                Unwrap("https://l.facebook.com/l.php?u=https%3A%2F%2Fexample.com", "https://example.com", "l.facebook.com"),
                Unwrap("https://lm.facebook.com/l.php?u=https%3A%2F%2Fexample.com", "https://example.com", "lm.facebook.com"),
                Unwrap("https://l.messenger.com/l.php?u=https%3A%2F%2Fexample.com", "https://example.com", "l.messenger.com"),
            ) { (text, result, host) ->
                val link = unwrapRedirects.editing(text)
                link.result.value shouldBe result
                link.removalReasons shouldBe listOf(RemovalReason.Redirect(host))
            }
        }

        context("keeps a wrapper whose target is not certain") {
            withData(
                "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa+b",
                "https://www.google.com/url?q=https://example.com/a#top",
                "https://www.google.com/url?q=https%3A%2F%2Fa.example&q=https%3A%2F%2Fb.example",
                "https://www.google.com/url?q=https://example.com/a?b=1&c=2",
                "https://www.google.com/url?q=wetter",
                "https://www.google.com/url?q=intent%3A%2F%2Fx",
                "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2F%zz",
                "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2F%FF",
                "https://www.google.com/url?q=https%3A%2F%2F%5B",
                "https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa%20b",
                "https://evil.com\\.google.com/url?q=https://example.com",
                "https://www.google.com/url?sa=D",
                "https://www.google.com/url",
                "https://www.google.com/search?q=https%3A%2F%2Fexample.com",
                "https://google.com.evil.example/url?q=https%3A%2F%2Fexample.com",
                "https://example.com/login?next=https://x.com/a",
            ) { text ->
                unwrapRedirects.edit(target(text)) shouldBe null
            }
        }
    },
)

private data class Removal(
    val text: String,
    val result: String,
    val names: List<String>,
)

private data class Unwrap(
    val text: String,
    val result: String,
    val host: String = "www.google.com",
)

private fun target(text: String) = requireNotNull(TargetURL.from(text))

private fun LongURLStep.editing(text: String): ProcessedURL {
    val target = target(text)
    return ProcessedURL(listOf(LinkPart.Kept(target.value))).edited(requireNotNull(edit(target)))
}

private fun RemoveParameters.shouldRemove(removal: Removal) {
    val link = editing(removal.text)
    link.result.value shouldBe removal.result
    link.removalReasons shouldBe removal.names.map(RemovalReason::Parameter)
}

/** The whole link with each removed part between `⟦` and `⟧`. */
internal fun ProcessedURL.marked(): String = parts.joinToString("") { if (it is LinkPart.Removed) "⟦${it.text}⟧" else it.text }
