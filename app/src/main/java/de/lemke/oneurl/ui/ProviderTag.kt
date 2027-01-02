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

import androidx.annotation.ColorRes
import androidx.annotation.StringRes
import de.lemke.oneurl.R
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.KeyedProvider
import de.lemke.oneurl.domain.model.ProviderFeature
import de.lemke.oneurl.domain.model.ShorteningProvider

/** One word about a service, in the order of the row; [spoken] says the same to a screen reader. */
enum class ProviderTag(
    @param:StringRes val label: Int,
    @param:StringRes val spoken: Int = label,
    @param:ColorRes val background: Int = R.color.tag_background,
    @param:ColorRes val textColor: Int = R.color.tag_text,
) {
    KeyMissing(R.string.tag_key_missing, R.string.tag_key_missing_spoken, R.color.tag_key_background, R.color.tag_key_text),
    KeyReady(R.string.tag_key_ready, R.string.tag_key_ready_spoken, R.color.tag_ready_background, R.color.tag_ready_text),
    PreviewPage(R.string.tag_preview_page, R.string.tag_preview_page_spoken, R.color.tag_page_background, R.color.tag_page_text),
    EmojisOnly(R.string.tag_emojis_only),
    OwnAlias(R.string.tag_own_alias, R.string.tag_own_alias_spoken),
    Statistics(R.string.tag_statistics),
}

internal fun ShorteningProvider.tags(servicesWithKey: Set<KeyService>): List<ProviderTag> =
    buildList {
        if (this@tags is KeyedProvider) add(if (keyService in servicesWithKey) ProviderTag.KeyReady else ProviderTag.KeyMissing)
        if (ProviderFeature.PreviewPage in features) add(ProviderTag.PreviewPage)
        if (ProviderFeature.EmojisOnly in features) add(ProviderTag.EmojisOnly)
        if (aliasConfig != null) add(ProviderTag.OwnAlias)
        if (ProviderFeature.Statistics in features) add(ProviderTag.Statistics)
    }
