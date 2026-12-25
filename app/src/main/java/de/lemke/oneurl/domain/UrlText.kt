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

import java.net.URLEncoder

/** Returns this string with an `https://` prefix, unless it already starts with `http://` or `https://` in any letter case. */
fun String.withHttps(): String =
    if (startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)) this else "https://$this"

/** Removes `https://`, `http://`, and a trailing `/` from this string. */
fun String.withoutHttps(): String = this.removePrefix("https://").removePrefix("http://").removeSuffix("/")

/** Replaces `&` with its percent-encoded form `%26` to prevent URL parameter splitting. */
fun String.urlEncodeAmpersand(): String = this.replace("&", "%26")

/** Percent-encodes this string using UTF-8. */
fun String.urlEncode(): String = URLEncoder.encode(this, "UTF-8")
