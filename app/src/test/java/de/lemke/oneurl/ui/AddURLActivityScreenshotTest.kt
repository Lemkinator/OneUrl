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

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.startColorOnPrimaryCheck
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.domain.model.VgdIsgd
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val REDIRECT_LINK =
    "https://www.google.com/url?sa=t&url=https%3A%2F%2Fexample.com%2Farticle%3Fid%3D5%26utm_source%3Dnewsletter&usg=x"

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddURLActivityScreenshotTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var userSettings: UserSettings

    @Inject
    lateinit var shortURLClient: FakeShortURLClient

    @Before
    fun setup() {
        hiltRule.inject()
        ApplicationProvider.getApplicationContext<HiltTestApplication>().startColorOnPrimaryCheck()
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

    @Test
    fun addUrl_cleaned_redirect() {
        captureCleaned("src/test/screenshots/add_url_cleaned_redirect.png", REDIRECT_LINK)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun addUrl_cleaned_landscape() {
        captureCleaned("src/test/screenshots/add_url_cleaned_landscape.png", REDIRECT_LINK)
    }

    @Test
    fun addUrl_errors() {
        captureErrors("src/test/screenshots/add_url_errors.png")
    }

    @Test
    @Config(qualifiers = "+de-night")
    fun addUrl_errors_dark() {
        captureErrors("src/test/screenshots/add_url_errors_dark.png")
    }

    @Test
    fun addUrl_failed() {
        captureFailed("src/test/screenshots/add_url_failed.png")
    }

    @Test
    @Config(qualifiers = "+de-night")
    fun addUrl_failed_dark() {
        captureFailed("src/test/screenshots/add_url_failed_dark.png")
    }

    private fun captureFailed(fileName: String) {
        userSettings.selectedShortURLProvider = VgdIsgd.Isgd
        userSettings.lastURL = "https://example.com"
        shortURLClient.results[VgdIsgd.Isgd] = GenerateURLResult.Failure(GenerateURLError.Timeout("is.gd"))
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<View>(R.id.addUrlFooterButton).performClick() }
            idleMainLooper()
            onView(isRoot()).inRoot(isDialog()).captureRoboImage(fileName)
        }
    }

    private fun captureErrors(fileName: String) {
        userSettings.selectedShortURLProvider = VgdIsgd.Isgd
        userSettings.lastURL = "hallo welt"
        userSettings.lastAlias = "ab-"
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<View>(R.id.addUrlFooterButton).performClick() }
            onView(isRoot()).captureRoboImage(fileName)
        }
    }

    private fun captureCleaned(
        fileName: String,
        text: String = "Look at this https://example.com/article?id=5&utm_source=newsletter",
    ) {
        userSettings.lastURL = text
        ActivityScenario.launch(AddURLActivity::class.java).use {
            onView(isRoot()).captureRoboImage(fileName)
        }
    }

    @Test
    fun addUrl_missing_key() {
        userSettings.selectedShortURLProvider = Tly.Default
        ActivityScenario.launch(AddURLActivity::class.java).use {
            onView(isRoot()).captureRoboImage("src/test/screenshots/add_url_missing_key.png")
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
