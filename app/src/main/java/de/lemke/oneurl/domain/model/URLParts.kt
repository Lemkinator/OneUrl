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

private const val SCHEME_SEPARATOR = "://"
private val HTTP_SCHEME = Regex("^https?://", RegexOption.IGNORE_CASE)
private val PORT = Regex(":[0-9]*$")

/** A [TargetURL] split at the first `#`, then the first `?`. Every part keeps its spelling, so a position counts as in the link. */
internal data class URLParts(
    private val base: String,
    val query: String?,
    private val fragment: String?,
) {
    private val afterScheme: String get() = base.substringAfter(SCHEME_SEPARATOR)

    /** A backslash ends the authority too, as browsers read an `http` link. */
    private val authority: String get() = afterScheme.takeWhile { it != '/' && it != '\\' }

    val host: String
        get() =
            authority
                .substringAfterLast('@')
                .replace(PORT, "")
                .lowercase()

    /** A host holds no white space; one in brackets, as an IPv6 address is written, must close them. */
    val hasHost: Boolean get() = host.isNotEmpty() && host.none(Char::isWhitespace) && (!host.startsWith('[') || host.endsWith(']'))

    val path: String get() = afterScheme.drop(authority.length)

    val hasFragment: Boolean get() = fragment != null

    val parameters: List<QueryParameter>
        get() {
            var start = base.length + 1
            return query?.split('&').orEmpty().map { text -> QueryParameter(text, start).also { start = it.end + 1 } }
        }

    companion object {
        fun of(url: TargetURL): URLParts = of(url.value)

        /** [link] starts with a scheme, in any case. */
        fun of(link: String): URLParts {
            val beforeFragment = link.substringBefore('#')
            return URLParts(
                base = beforeFragment.substringBefore('?'),
                query = if ('?' in beforeFragment) beforeFragment.substringAfter('?') else null,
                fragment = if ('#' in link) link.substringAfter('#') else null,
            )
        }
    }
}

/** One `&`-separated piece of a query, as typed; [start] is its position in the link. */
internal class QueryParameter(
    val text: String,
    val start: Int,
) {
    val end: Int get() = start + text.length
    val name: String get() = text.substringBefore('=')
    val value: String get() = text.substringAfter('=', "")
}

/** [text] as a link if it is `http` or `https` with a host and holds no white space, control or replacement character. */
internal fun httpTargetOrNull(text: String): TargetURL? {
    val isClean = text.none { it.isWhitespace() || it.isISOControl() || it == '\uFFFD' }
    val target = TargetURL.from(text).takeIf { isClean && HTTP_SCHEME.containsMatchIn(text) }
    return target?.takeIf { URLParts.of(it).hasHost }
}
