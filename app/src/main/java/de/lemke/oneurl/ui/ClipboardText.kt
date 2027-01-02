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

import android.content.ClipboardManager
import android.content.Context
import android.util.Log

/** The text of the first clip, or null when the clipboard is empty or cannot be read. */
@Suppress("TooGenericExceptionCaught")
internal fun Context.clipboardText(): String? =
    try {
        getSystemService(ClipboardManager::class.java).primaryClip?.run { getItemAt(0).coerceToText(this@clipboardText).toString() }
    } catch (e: Exception) {
        Log.e("ClipboardText", "could not read the clipboard: ${e.javaClass.simpleName}")
        null
    }
