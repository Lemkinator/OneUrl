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

import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.model.AFFILIATE_RULES
import de.lemke.oneurl.domain.model.LongURLStep
import de.lemke.oneurl.domain.model.ProcessedURL
import de.lemke.oneurl.domain.model.REDIRECT_RULES
import de.lemke.oneurl.domain.model.RemoveParameters
import de.lemke.oneurl.domain.model.RemovedPart
import de.lemke.oneurl.domain.model.TRACKING_RULES
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.UnwrapRedirects
import de.lemke.oneurl.domain.model.httpTargetOrNull
import javax.inject.Inject

private const val MAX_ROUNDS = 5

/** No link starts after one of these characters: there it is a part of a longer link. */
private val LINK_START = Regex("""(?<![A-Za-z0-9=&?/%#+._-])https?://""", RegexOption.IGNORE_CASE)
private const val TRAILING_PUNCTUATION = ".,;:!?\"'>]}»”“…"

/** Cleans the long URL of a text by the features the user has switched on; null for blank text. */
class ProcessLongURLUseCase @Inject constructor(
    private val userSettings: UserSettings,
) {
    private val unwrapRedirects = UnwrapRedirects(REDIRECT_RULES)
    private val removeTracking = RemoveParameters(TRACKING_RULES)
    private val removeAffiliateCodes = RemoveParameters(AFFILIATE_RULES)

    operator fun invoke(text: String): ProcessedURL? {
        val original = TargetURL.from(text) ?: return null
        val link = if (userSettings.findLinkInText) findLinkInText(text) else null
        var url = link ?: original
        val steps = steps()
        // An unwrapped target can carry tracking parts or be a redirect link itself.
        val rounds = generateSequence { steps.mapNotNull { step -> step.apply(url)?.also { url = it.url } }.ifEmpty { null } }
        val removedBySteps =
            rounds
                .take(MAX_ROUNDS)
                .flatten()
                .map { it.removed }
                .toList()
        val removedText = listOfNotNull(link?.let { RemovedPart.SurroundingText })
        return ProcessedURL(original, url, removedText + removedBySteps)
    }

    private fun steps(): List<LongURLStep> =
        listOfNotNull(
            unwrapRedirects.takeIf { userSettings.unwrapRedirects },
            removeTracking.takeIf { userSettings.removeTracking },
            removeAffiliateCodes.takeIf { userSettings.removeAffiliateCodes },
        )

    /** The first link of a text that holds more than a link. */
    private fun findLinkInText(text: String): TargetURL? {
        if (text.trim().none { it.isWhitespace() }) return null
        return LINK_START
            .findAll(text)
            .mapNotNull { httpTargetOrNull(text.substring(it.range.first).takeWhile { char -> !char.isWhitespace() }.withoutPunctuation()) }
            .firstOrNull()
    }

    private fun String.withoutPunctuation(): String {
        var link = this
        while (link.endsWithPunctuation()) link = link.dropLast(1)
        return link
    }

    private fun String.endsWithPunctuation(): Boolean =
        when (val last = last()) {
            ')' -> count { it == ')' } > count { it == '(' }
            else -> last in TRAILING_PUNCTUATION
        }
}
