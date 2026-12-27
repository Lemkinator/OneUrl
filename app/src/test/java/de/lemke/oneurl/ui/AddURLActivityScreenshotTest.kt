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
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import com.github.takahirom.roborazzi.captureRoboImage
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.model.Dagd
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddURLActivityScreenshotTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var userSettings: UserSettings

    @Before
    fun setup() {
        hiltRule.inject()
        userSettings.selectedShortURLProvider = Dagd
    }

    @Test
    fun addUrl_cleaned() {
        captureCleaned("src/test/screenshots/add_url_cleaned.png")
    }

    @Test
    @Config(qualifiers = "+night")
    fun addUrl_cleaned_dark() {
        captureCleaned("src/test/screenshots/add_url_cleaned_dark.png")
    }

    @Test
    @Config(qualifiers = "w320dp-h1800dp")
    fun addUrl_cleaned_large_font() {
        RuntimeEnvironment.setFontScale(2f)

        captureCleaned("src/test/screenshots/add_url_cleaned_large_font.png")
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp-xhdpi")
    fun addUrl_cleaned_tablet() {
        captureCleaned("src/test/screenshots/add_url_cleaned_tablet.png")
    }

    private fun captureCleaned(fileName: String) {
        userSettings.lastURL = "Look at this https://example.com/article?id=5&utm_source=newsletter"
        ActivityScenario.launch(AddURLActivity::class.java).use {
            onView(isRoot()).captureRoboImage(fileName)
        }
    }

    @Test
    fun addUrl_default() {
        ActivityScenario.launch(AddURLActivity::class.java).use {
            onView(isRoot()).captureRoboImage("src/test/screenshots/add_url_default.png")
        }
    }

    @Test
    @Config(qualifiers = "+night")
    fun addUrl_default_dark() {
        ActivityScenario.launch(AddURLActivity::class.java).use {
            onView(isRoot()).captureRoboImage("src/test/screenshots/add_url_default_dark.png")
        }
    }
}
