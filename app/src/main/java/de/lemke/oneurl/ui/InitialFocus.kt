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

import android.app.Activity
import android.os.Bundle
import android.view.View
import androidx.core.view.doOnPreDraw

/** Focuses [field] once the page is laid out. A recreated page keeps the focus that it restores. */
internal fun Activity.focusAfterFirstLayout(
    field: View,
    savedInstanceState: Bundle?,
) {
    // One UI publishes scroll bounds before the scroll view is measured, and the first layout scrolls a focused view by them.
    field.doOnPreDraw {
        if (savedInstanceState == null || window.decorView.findFocus() == null) field.requestFocus()
    }
}
