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

/** A long text as its [parts] in reading order: what goes out and what was removed. */
data class ProcessedURL(
    val parts: List<LinkPart>,
) {
    /** The link to shorten. */
    val result: TargetURL get() = TargetURL.ofSchemed(parts.filterIsInstance<LinkPart.Kept>().joinToString("") { it.text })
    val removalReasons: List<RemovalReason> get() = parts.filterIsInstance<LinkPart.Removed>().map { it.reason }.distinct()
    val isChanged: Boolean get() = parts.any { it is LinkPart.Removed }

    internal fun edited(edit: LinkEdit): ProcessedURL {
        val reasons = reasonsPerCharacter(result.value, edit.cuts)
        var offset = 0
        val cut =
            parts.flatMap { part ->
                when (part) {
                    is LinkPart.Removed -> listOf(part)
                    is LinkPart.Kept -> part.split(reasons.subList(offset, offset + part.text.length)).also { offset += part.text.length }
                }
            }
        val target = edit.target ?: return ProcessedURL(cut)
        return ProcessedURL(cut.map { if (it is LinkPart.Kept) LinkPart.Kept(target.value) else it })
    }

    /** Why each character of [link] goes away, null for one that stays. */
    private fun reasonsPerCharacter(
        link: String,
        cuts: List<Cut>,
    ): List<RemovalReason?> {
        val reasons = MutableList<RemovalReason?>(link.length) { null }
        cuts.forEach { cut -> cut.range.forEach { reasons[it] = cut.reason } }
        // A target URL holds no white space at its end, so such space goes with the cut behind it.
        val keptEnd = link.indices.last { reasons[it] == null && !link[it].isWhitespace() }
        for (index in link.lastIndex - 1 downTo keptEnd + 1) reasons[index] = reasons[index] ?: reasons[index + 1]
        return reasons
    }

    /** One part for each run of characters that share a reason. */
    private fun LinkPart.Kept.split(reasons: List<RemovalReason?>): List<LinkPart> {
        var start = 0
        return buildList {
            for (end in 1..text.length) {
                if (end < text.length && reasons[end] == reasons[start]) continue
                val run = text.substring(start, end)
                add(reasons[start]?.let { LinkPart.Removed(run, it) } ?: LinkPart.Kept(run))
                start = end
            }
        }
    }
}

sealed interface LinkPart {
    val text: String

    data class Kept(
        override val text: String,
    ) : LinkPart

    data class Removed(
        override val text: String,
        val reason: RemovalReason,
    ) : LinkPart
}

sealed interface RemovalReason {
    data object SurroundingText : RemovalReason

    data class Redirect(
        val host: String,
    ) : RemovalReason

    data class Parameter(
        val name: String,
    ) : RemovalReason
}
