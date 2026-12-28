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

import java.net.URLDecoder

private val SIGNATURE_NAMES = setOf("signature", "sig", "x-amz-signature", "x-goog-signature")

/** One change to a link; null when the link has nothing for this step. */
internal interface LongURLStep {
    fun edit(url: TargetURL): LinkEdit?
}

/** Characters of `url.value` that go away; [range] counts in the link the step got. */
internal class Cut(
    val range: IntRange,
    val reason: RemovalReason,
)

/** The [cuts] do not overlap. [target] replaces the text that stays, for a redirect target that shows decoded. */
internal class LinkEdit(
    val cuts: List<Cut>,
    val target: TargetURL? = null,
)

internal sealed interface HostPattern {
    fun matches(host: String): Boolean

    data object Every : HostPattern {
        override fun matches(host: String) = true
    }

    /** [domain] and its subdomains. */
    class Domain(
        private val domain: String,
    ) : HostPattern {
        override fun matches(host: String) = host == domain || host.endsWith(".$domain")
    }

    /** [name] under a country ending such as `.de` or `.co.uk`, or under `.com`, and the subdomains of those. */
    class CountryDomains(
        name: String,
    ) : HostPattern {
        private val pattern = Regex("""(.*\.)?${Regex.escape(name)}\.([a-z]{2,3}|(co|com)\.[a-z]{2})""")

        override fun matches(host: String) = pattern.matches(host)
    }
}

internal class RedirectRule(
    private val hosts: List<HostPattern>,
    private val path: String,
    /** The parameters that can hold the target; the first one the link has counts. */
    val targetNames: List<String>,
) {
    fun matches(parts: URLParts) = parts.path.removeSuffix("/") == path && hosts.any { it.matches(parts.host) }
}

internal class ParameterRule(
    private val hosts: List<HostPattern>,
    private val names: Set<String>,
    private val prefixes: Set<String> = emptySet(),
) {
    fun appliesTo(host: String) = hosts.any { it.matches(host) }

    fun covers(name: String) = name in names || prefixes.any(name::startsWith)
}

/** Replaces a redirect link with its target, and leaves the link whole when the target is not certain. */
internal class UnwrapRedirects(
    private val rules: List<RedirectRule>,
) : LongURLStep {
    override fun edit(url: TargetURL): LinkEdit? {
        val parts = URLParts.of(url)
        val rule = rules.firstOrNull { !parts.hasFragment && it.matches(parts) }
        val encoded = rule?.targetParameter(parts.parameters) ?: return null
        return decodedTarget(encoded.value)?.let { target ->
            val reason = RemovalReason.Redirect(parts.host)
            val wrapper = listOf(0 until encoded.end - encoded.value.length, encoded.end until url.value.length)
            LinkEdit(wrapper.filterNot { it.isEmpty() }.map { Cut(it, reason) }, target)
        }
    }

    private fun RedirectRule.targetParameter(parameters: List<QueryParameter>): QueryParameter? =
        targetNames
            .map { name -> parameters.filter { it.name == name } }
            .firstOrNull { it.isNotEmpty() }
            ?.singleOrNull()

    private fun decodedTarget(encoded: String): TargetURL? {
        // A plain '?' starts parameters that the wrapper's '&' split cuts off; a plain '+' is a space or a plus.
        if ('?' in encoded || '+' in encoded) return null
        return decodedOrNull(encoded)?.let(::httpTargetOrNull)
    }
}

/** Removes the parameters that [rules] name for the link's host. A signed link stays whole: its signature can cover them. */
internal class RemoveParameters(
    private val rules: List<ParameterRule>,
) : LongURLStep {
    override fun edit(url: TargetURL): LinkEdit? {
        val parts = URLParts.of(url)
        val parameters = parts.parameters
        val hostRules = if (parameters.holdSignature()) emptyList() else rules.filter { it.appliesTo(parts.host) }
        // Some servers split at ';' too, so such a piece can hold real data behind the tracking name.
        val (removed, kept) = parameters.partition { piece -> ';' !in piece.text && hostRules.any { it.covers(piece.name) } }
        if (removed.isEmpty()) return null
        return LinkEdit(if (kept.joinToString("&") { it.text }.isEmpty()) queryCuts(parameters, removed) else pieceCuts(removed, kept))
    }

    /** No query text stays: every piece goes, each with the `?` or `&` in front of it. */
    private fun queryCuts(
        parameters: List<QueryParameter>,
        removed: List<QueryParameter>,
    ): List<Cut> {
        val removedPieces = removed.toSet()
        return parameters.map { piece ->
            val name = if (piece in removedPieces) piece.name else removed.first().name
            Cut(piece.start - 1 until piece.end, RemovalReason.Parameter(name))
        }
    }

    /** A piece takes the `&` behind it, and behind the last kept piece the one in front of it. */
    private fun pieceCuts(
        removed: List<QueryParameter>,
        kept: List<QueryParameter>,
    ): List<Cut> =
        removed.map { piece ->
            val range = if (piece.start < kept.last().start) piece.start..piece.end else piece.start - 1 until piece.end
            Cut(range, RemovalReason.Parameter(piece.name))
        }

    /** Looks for a signature name as a server can read it: percent-encoded, or behind a `;`. */
    private fun List<QueryParameter>.holdSignature(): Boolean =
        flatMap { it.text.split(';') }
            .map { it.substringBefore('=') }
            .any { (decodedOrNull(it) ?: it).lowercase() in SIGNATURE_NAMES }
}

/** Null for a broken escape such as `%zz`. */
private fun decodedOrNull(encoded: String): String? =
    try {
        URLDecoder.decode(encoded, "UTF-8")
    } catch (_: IllegalArgumentException) {
        null
    }
