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
private const val DEFAULT_HTTPS_PORT = "443"
private const val DEFAULT_HTTP_PORT = "80"

/** The real address a user wants to shorten: scheme present, real `&`, no wire encoding. */
@JvmInline
value class TargetURL private constructor(val value: String) {
    val canonical: CanonicalURL get() = CanonicalURL.of(this)

    override fun toString(): String = value

    companion object {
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
            val portStart = portStart(hostPort)
            val host = hostPort.substring(0, portStart ?: hostPort.length).lowercaseAscii()
            val port = portStart?.let { hostPort.substring(it + 1) }?.takeUnless { it.isDefaultPortOf(scheme) }
            val origin = "$scheme$SCHEME_SEPARATOR${authority.substring(0, userinfoEnd)}$host" + (port?.let { ":$it" } ?: "")
            return CanonicalURL(origin, rest.substring(authorityEnd))
        }

        private fun portStart(hostPort: String): Int? {
            val colon = hostPort.lastIndexOf(':')
            if (colon < 0 || colon < hostPort.lastIndexOf(']')) return null
            val port = hostPort.substring(colon + 1)
            return colon.takeIf { port.isNotEmpty() && port.all { it in '0'..'9' } }
        }

        private fun String.isDefaultPortOf(scheme: String) =
            when (scheme) {
                "https" -> this == DEFAULT_HTTPS_PORT
                "http" -> this == DEFAULT_HTTP_PORT
                else -> false
            }

        private fun String.lowercaseAscii() = map { if (it in 'A'..'Z') it + ('a' - 'A') else it }.joinToString("")
    }
}
