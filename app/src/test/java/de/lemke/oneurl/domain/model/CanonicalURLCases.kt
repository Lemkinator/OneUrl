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

internal val sameSpellings: List<Pair<String, String>> =
    listOf(
        "example.com/a?b=1&c=2" to "https://example.com/a?b=1&c=2",
        "HTTPS://Example.COM/a" to "https://example.com/a",
        "https://example.com:443/a" to "https://example.com/a",
        "http://example.com:80/a" to "http://example.com/a",
        "example.com/a?b=1%26c=2" to "https://example.com/a?b=1&c=2",
        "  https://example.com/a \n" to "https://example.com/a",
        "example.com:443/a" to "https://example.com/a",
        "https://User@Example.com/a" to "https://User@example.com/a",
        "https://[2001:DB8::1]:443/a" to "https://[2001:db8::1]/a",
        "https://Bücher.example/a" to "https://bücher.example/a",
        "localhost:8080/a" to "https://localhost:8080/a",
        "FTP://Example.com/a" to "ftp://example.com/a",
        "https://example.com/a?q=a%26b" to "https://example.com/a?q=a&b",
        "not a url" to "NOT A URL",
    )

internal val differentSpellings: List<Pair<String, String>> =
    listOf(
        "https://example.com/a/" to "https://example.com/a",
        "https://example.com/" to "https://example.com",
        "https://www.example.com/a" to "https://example.com/a",
        "http://example.com/a" to "https://example.com/a",
        "example.com/a" to "http://example.com/a",
        "https://example.com/a#top" to "https://example.com/a",
        "https://example.com/A" to "https://example.com/a",
        "https://example.com:80/a" to "https://example.com/a",
        "http://example.com:443/a" to "http://example.com/a",
        "https://example.com:/a" to "https://example.com/a",
        "https://User@example.com/a" to "https://user@example.com/a",
        "https://[2001:db8::1]:8443/a" to "https://[2001:db8::1]/a",
        "https://BÜCHER.example/a" to "https://bücher.example/a",
        "https://[::1:443/a" to "https://[::1/a",
        "https://bücher.example/a" to "https://xn--bcher-kva.example/a",
        "https://example.com/a%2fb" to "https://example.com/a%2Fb",
        "https://example.com/%7Ea" to "https://example.com/~a",
        "https://example.com/a?b=1&c=2" to "https://example.com/a?c=2&b=1",
    )
