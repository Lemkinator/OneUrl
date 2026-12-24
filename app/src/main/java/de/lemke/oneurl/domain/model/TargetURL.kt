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

private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*://")
private const val SCHEME_SEPARATOR = "://"
private val DEFAULT_PORTS = mapOf("http" to "80", "https" to "443")

/** The real address a user wants to shorten: scheme present, real `&`, no wire encoding. */
@JvmInline
value class TargetURL private constructor(val value: String) {
    val canonical: CanonicalURL get() = CanonicalURL.of(this)

    override fun toString(): String = value

    companion object {
        /** For a [url] that already starts with a lower-case scheme, as the parts of a [TargetURL] do. */
        internal fun ofSchemed(url: String): TargetURL = TargetURL(url.trim())

        /** Trims [text], lower-cases its scheme or adds `https://`; null for blank text. */
        fun from(text: String): TargetURL? {
            val trimmed = text.trim()
            val scheme = SCHEME.find(trimmed)?.value
            return when {
                trimmed.isEmpty() -> null
                scheme == null -> TargetURL("https://$trimmed")
                else -> TargetURL(scheme.lowercase() + trimmed.substring(scheme.length))
            }
        }
    }
}

/** A spelling of a [TargetURL] used only to compare long URLs; it is never stored, sent or shown. */
@ConsistentCopyVisibility
data class CanonicalURL private constructor(private val origin: String, val tail: String) {
    companion object {
        internal fun of(target: TargetURL): CanonicalURL {
            val text = target.value.replace("%26", "&")
            val schemeEnd = text.indexOf(SCHEME_SEPARATOR)
            val scheme = text.substring(0, schemeEnd)
            val rest = text.substring(schemeEnd + SCHEME_SEPARATOR.length)
            val authorityEnd = rest.indexOfAny(charArrayOf('/', '?', '#')).takeIf { it >= 0 } ?: rest.length
            val authority = rest.substring(0, authorityEnd)
            val userinfoEnd = authority.lastIndexOf('@') + 1
            val hostPort = authority.substring(userinfoEnd)
            val (host, port) = splitHostPort(hostPort)
            val keptPort = if (port.isEmpty() || DEFAULT_PORTS[scheme] == port) "" else ":$port"
            val origin = "$scheme$SCHEME_SEPARATOR${authority.substring(0, userinfoEnd)}${host.lowercaseAscii()}$keptPort"
            return CanonicalURL(origin, rest.substring(authorityEnd))
        }

        /** The port is empty when [hostPort] has none; a bracket host takes a port only right after `]:`. */
        private fun splitHostPort(hostPort: String): Pair<String, String> {
            val colon =
                if (hostPort.startsWith('[')) {
                    hostPort.lastIndexOf("]:").takeIf { it >= 0 }?.plus(1) ?: -1
                } else {
                    hostPort.lastIndexOf(':')
                }
            val port = hostPort.substring(colon + 1)
            val hasPort = colon >= 0 && port.isNotEmpty() && port.all { it in '0'..'9' }
            return if (hasPort) hostPort.substring(0, colon) to port else hostPort to ""
        }

        private fun String.lowercaseAscii() = map { if (it in 'A'..'Z') it + ('a' - 'A') else it }.joinToString("")
    }
}
