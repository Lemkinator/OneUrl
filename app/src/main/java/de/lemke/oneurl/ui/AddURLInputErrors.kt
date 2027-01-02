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

package de.lemke.oneurl.ui

import android.content.res.Resources
import de.lemke.oneurl.R
import de.lemke.oneurl.domain.model.AliasConfig

private val CHARACTER_RANGE_HYPHEN = Regex("(?<=[A-Za-z0-9])-(?=[A-Za-z0-9])")

/** Why the text of the link field gives no short link. */
sealed interface LinkInputError {
    fun text(resources: Resources): String

    data object Empty : LinkInputError {
        override fun text(resources: Resources): String = resources.getString(R.string.error_empty_url)
    }

    data object NoLink : LinkInputError {
        override fun text(resources: Resources): String = resources.getString(R.string.error_no_link)
    }

    data class TooLong(
        val providerName: String,
        val maxLength: Int,
    ) : LinkInputError {
        override fun text(resources: Resources): String =
            resources.getQuantityString(R.plurals.error_url_too_long, maxLength, providerName, maxLength)
    }
}

/** Why the text of the alias field gives no short link. */
sealed interface AliasInputError {
    fun text(resources: Resources): String

    data class TooShort(
        val minLength: Int,
        val allowedCharacters: String,
    ) : AliasInputError {
        override fun text(resources: Resources): String =
            resources.getQuantityString(R.plurals.error_alias_too_short, minLength, minLength, resources.listCharacters(allowedCharacters))
    }

    data class TooLong(
        val maxLength: Int,
    ) : AliasInputError {
        override fun text(resources: Resources): String = resources.getQuantityString(R.plurals.error_alias_too_long, maxLength, maxLength)
    }

    data class OtherCharacters(
        val allowedCharacters: String,
    ) : AliasInputError {
        override fun text(resources: Resources): String =
            resources.getString(R.string.error_alias_allowed_characters, resources.listCharacters(allowedCharacters))
    }

    data object Taken : AliasInputError {
        override fun text(resources: Resources): String = resources.getString(R.string.error_alias_already_exists)
    }

    data class NotAccepted(
        val providerName: String,
    ) : AliasInputError {
        override fun text(resources: Resources): String = resources.getString(R.string.error_invalid_alias, providerName)
    }
}

/** Null for a text that goes out; an empty [alias] asks the provider for a random one. */
internal fun AliasConfig.errorOf(alias: String): AliasInputError? =
    when {
        alias.isEmpty() -> null
        aliasLength(alias) < minAliasLength -> AliasInputError.TooShort(minAliasLength, allowedAliasCharacters)
        aliasLength(alias) > maxAliasLength -> AliasInputError.TooLong(maxAliasLength)
        !isAliasValid(alias) -> AliasInputError.OtherCharacters(allowedAliasCharacters)
        else -> null
    }

/** `a-z, 0-9, _` reads as `a–z, 0–9 and _`. */
private fun Resources.listCharacters(allowedCharacters: String): String {
    val groups = allowedCharacters.replace(CHARACTER_RANGE_HYPHEN, "–").split(", ")
    return if (groups.size == 1) groups.single() else getString(R.string.list_and, groups.dropLast(1).joinToString(), groups.last())
}
