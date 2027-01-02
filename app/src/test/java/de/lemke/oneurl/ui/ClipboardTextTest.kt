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

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class ClipboardTextTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `clipboardText reads the text of the first clip`() {
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("key", "abc123"))

        context.clipboardText() shouldBe "abc123"
    }

    @Test
    fun `clipboardText is null for an empty clipboard`() {
        context.clipboardText() shouldBe null
    }

    @Test
    fun `clipboardText is null when the system refuses the clipboard`() {
        val refusing =
            object : ContextWrapper(context) {
                override fun getSystemService(name: String): Any? =
                    if (name == CLIPBOARD_SERVICE) throw SecurityException("refused") else super.getSystemService(name)
            }

        refusing.clipboardText() shouldBe null
    }
}
