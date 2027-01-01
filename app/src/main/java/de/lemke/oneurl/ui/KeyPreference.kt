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

import android.content.Context
import android.util.AttributeSet
import androidx.preference.Preference
import de.lemke.commonutils.ui.utils.singleLaunchActivity
import de.lemke.oneurl.R
import de.lemke.oneurl.domain.model.KeyService

/** The settings entry that opens the key page; it stores nothing itself. */
class KeyPreference(
    context: Context,
    attrs: AttributeSet,
) : Preference(context, attrs) {
    init {
        isPersistent = false
        setTitle(R.string.api_key)
        summary = KeyService.Tly.title
    }

    override fun onClick() {
        context.singleLaunchActivity(KeyActivity.intent(context, KeyService.Tly))
    }
}
