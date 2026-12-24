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

class URLPartsTest : ShouldSpec(
    {
        context("httpTargetOrNull accepts an http link with a host") {
            withData(
                "HTTPS://example.com/a" to "https://example.com/a",
                "http://example.com" to "http://example.com",
                "https://[2001:db8::1]:8443/a" to "https://[2001:db8::1]:8443/a",
            ) { (text, value) ->
                httpTargetOrNull(text)?.value shouldBe value
            }
        }

        context("httpTargetOrNull rejects everything else") {
            withData(
                "intent://x",
                "javascript:alert(1)",
                "https://",
                "https://[",
                "https://[::1",
                "https://a b",
                "example.com",
                "https://example.com/\u0000",
                "https://example.com/\u00A0",
                "https://example.com/\uFFFD",
            ) { text ->
                httpTargetOrNull(text) shouldBe null
            }
        }

        should("reject an empty text") {
            httpTargetOrNull("") shouldBe null
        }

        context("host is the authority without user and port, in lower case") {
            withData(
                "https://User@WWW.Example.com:8443/a" to "www.example.com",
                "https://google.com@evil.example/" to "evil.example",
                "https://evil.com\\.google.com/url" to "evil.com",
                "https://example.com?next=/a" to "example.com",
                "https://example.com#/a" to "example.com",
                "https://[2001:DB8::1]:443/a" to "[2001:db8::1]",
                "https://[::1]" to "[::1]",
            ) { (text, host) ->
                partsOf(text).host shouldBe host
            }
        }

        context("path") {
            withData(
                "https://example.com" to "",
                "https://example.com/" to "/",
                "https://example.com/a/b?c=/d#/e" to "/a/b",
                "https://example.com\\a/b" to "\\a/b",
            ) { (text, path) ->
                partsOf(text).path shouldBe path
            }
        }

        context("parts join to the same text") {
            withData(
                "https://example.com",
                "https://example.com/a?",
                "https://example.com/a#",
                "https://example.com/a?b=1%26c=2&&d#e?f#g",
            ) { text ->
                partsOf(text).toTargetURL().value shouldBe text
            }
        }

        context("a country domain pattern") {
            withData(
                "google.de" to true,
                "www.google.com" to true,
                "www.google.co.uk" to true,
                "google.com.au" to true,
                "google.com.evil.example" to false,
                "google.evil.example" to false,
                "notgoogle.com" to false,
                "google" to false,
            ) { (host, matches) ->
                HostPattern.CountryDomains("google").matches(host) shouldBe matches
            }
        }

        context("a domain pattern") {
            withData(
                "youtube.com" to true,
                "m.youtube.com" to true,
                "notyoutube.com" to false,
                "youtube.com.evil.example" to false,
            ) { (host, matches) ->
                HostPattern.Domain("youtube.com").matches(host) shouldBe matches
            }
        }
    },
)

private fun partsOf(text: String) = URLParts.of(requireNotNull(TargetURL.from(text)))
