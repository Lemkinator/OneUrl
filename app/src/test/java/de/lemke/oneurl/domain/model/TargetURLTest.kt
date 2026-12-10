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
import io.kotest.matchers.shouldNotBe
import java.time.ZoneOffset
import java.time.ZonedDateTime

class TargetURLTest : ShouldSpec(
    {
        context("from") {
            withData(
                " example.com/a " to "https://example.com/a",
                "HTTPS://Example.com" to "https://Example.com",
                "Http://x.com" to "http://x.com",
                "ftp://x" to "ftp://x",
                "localhost:8080" to "https://localhost:8080",
                "example.com/a?b=1%26c=2" to "https://example.com/a?b=1%26c=2",
                "example.com/r?to=https://x" to "https://example.com/r?to=https://x",
            ) { (text, value) ->
                TargetURL.from(text)?.value shouldBe value
            }

            should("return null for blank text") {
                TargetURL.from("  \n") shouldBe null
                TargetURL.from("") shouldBe null
            }

            should("print its value") {
                TargetURL.from("example.com").toString() shouldBe "https://example.com"
            }
        }

        context("canonical, same spelling") {
            withData(sameSpellings) { (left, right) ->
                canonicalOf(left) shouldBe canonicalOf(right)
            }
        }

        context("canonical, different spelling") {
            withData(differentSpellings) { (left, right) ->
                canonicalOf(left) shouldNotBe canonicalOf(right)
            }
        }

        context("canonical, port edge cases") {
            should("keep a port with a non-digit character") {
                canonicalOf("https://example.com:44a/a") shouldNotBe canonicalOf("https://example.com/a")
            }

            should("keep a port with a character below the digits") {
                canonicalOf("https://example.com:+80/a") shouldNotBe canonicalOf("https://example.com/a")
            }

            should("keep a port behind a scheme without a default port") {
                canonicalOf("ftp://example.com:80/a") shouldNotBe canonicalOf("ftp://example.com/a")
            }

            should("treat a numeric host without a colon as a host") {
                canonicalOf("https://8080/a") shouldNotBe canonicalOf("https://80/a")
            }
        }

        context("canonical tail") {
            withData(
                "HTTPS://Example.com:443/a?b=1%26c=2#t" to "/a?b=1&c=2#t",
                "example.com" to "",
                "https://u@[::1]:8080?x" to "?x",
                "example.com#frag" to "#frag",
            ) { (text, tail) ->
                canonicalOf(text).tail shouldBe tail
            }
        }

        should("URL.target adds the scheme to the stored long URL") {
            url("example.com").target?.value shouldBe "https://example.com"
        }

        should("URL.target is null for a blank long URL") {
            url(" ").target shouldBe null
        }
    },
)

private fun canonicalOf(text: String): CanonicalURL = requireNotNull(TargetURL.from(text)).canonical

private fun url(longURL: String) =
    URL(
        shortURL = "https://is.gd/x",
        longURL = longURL,
        shortURLProvider = VgdIsgd.Isgd,
        favorite = false,
        title = "",
        description = "",
        added = ZonedDateTime.of(2024, 1, 2, 3, 4, 5, 0, ZoneOffset.UTC),
    )
