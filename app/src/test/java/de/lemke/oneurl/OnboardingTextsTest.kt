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

package de.lemke.oneurl

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import io.kotest.matchers.collections.shouldContainExactly
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import de.lemke.commonutils.R as commonutilsR

@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class OnboardingTextsTest {
    @get:Rule
    val closeTestResources = HiltTestRule.closeResourcesRule()

    @Test
    fun firstStartPage_namesShortLinksAndQrCodes() {
        texts() shouldContainExactly
            listOf("Short links", "With the service you choose.", "QR codes", "For every link, in your colors.")
    }

    @Test
    @Config(qualifiers = "+de")
    fun firstStartPage_namesShortLinksAndQrCodes_inGerman() {
        texts() shouldContainExactly
            listOf("Kurze Links", "Mit dem Dienst, den Sie wählen.", "QR-Codes", "Für jeden Link, in Ihren Farben.")
    }

    private fun texts(): List<String> =
        listOf(
            commonutilsR.string.commonutils_oobe2_title,
            commonutilsR.string.commonutils_oobe2_summary,
            commonutilsR.string.commonutils_oobe3_title,
            commonutilsR.string.commonutils_oobe3_summary,
        ).map(ApplicationProvider.getApplicationContext<Context>()::getString)
}
