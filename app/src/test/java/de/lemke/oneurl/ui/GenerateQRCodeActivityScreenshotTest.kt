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

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.startColorOnPrimaryCheck
import de.lemke.oneurl.data.UserSettings
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GenerateQRCodeActivityScreenshotTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var userSettings: UserSettings

    @Before
    fun setup() {
        hiltRule.inject()
        ApplicationProvider.getApplicationContext<HiltTestApplication>().startColorOnPrimaryCheck()
        userSettings.qrURL = "https://example.com"
    }

    @Test
    fun generateQRCode_default() {
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use {
            onView(isRoot()).captureRoboImage("src/test/screenshots/generate_qr_code_default.png")
        }
    }

    @Test
    @Config(qualifiers = "+night")
    fun generateQRCode_default_dark() {
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use {
            onView(isRoot()).captureRoboImage("src/test/screenshots/generate_qr_code_default_dark.png")
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xxhdpi")
    fun generateQRCode_landscape() {
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use {
            onView(isRoot()).captureRoboImage("src/test/screenshots/generate_qr_code_landscape.png")
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-night-xxhdpi")
    fun generateQRCode_landscape_dark() {
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use {
            onView(isRoot()).captureRoboImage("src/test/screenshots/generate_qr_code_landscape_dark.png")
        }
    }
}
