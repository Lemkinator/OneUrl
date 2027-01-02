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
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.google.android.material.textfield.TextInputEditText
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.startColorOnPrimaryCheck
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.FakeKeyCheckClient
import de.lemke.oneurl.data.KeyCheck
import de.lemke.oneurl.di.ClockModule
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@HiltAndroidTest
@UninstallModules(ClockModule::class)
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeyActivityScreenshotTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @BindValue
    val clock: Clock =
        Clock.fixed(LocalDateTime.parse("2026-12-30T19:40").atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault())

    @Inject
    lateinit var apiKeys: FakeApiKeyStore

    @Inject
    lateinit var keyCheckClient: FakeKeyCheckClient

    @Before
    fun setup() {
        hiltRule.inject()
        ApplicationProvider.getApplicationContext<HiltTestApplication>().startColorOnPrimaryCheck()
    }

    @Test
    fun key_empty() = capture("key_empty")

    @Test
    @Config(qualifiers = "+night")
    fun key_empty_dark() = capture("key_empty_dark")

    @Test
    @Config(qualifiers = "+de")
    fun key_empty_german() = capture("key_empty_german")

    @Test
    fun key_refused() {
        keyCheckClient.result = KeyCheck.Unknown
        capture("key_refused") { activity ->
            activity.findViewById<TextInputEditText>(R.id.keyInput).setText("abc123")
            activity.findViewById<View>(R.id.checkKey).performClick()
        }
    }

    @Test
    fun key_checking() {
        keyCheckClient.gate = CompletableDeferred()
        capture("key_checking") { it.checkKey() }
    }

    @Test
    fun key_works() = capture("key_works") { it.checkKey() }

    @Test
    @Config(qualifiers = "+night")
    fun key_works_dark() = capture("key_works_dark") { it.checkKey() }

    @Test
    fun key_replace() {
        apiKeys.apiKey = ApiKey.ofOrNull("0123456789ab3f9a")
        capture("key_replace") { it.findViewById<View>(R.id.replaceKey).performClick() }
    }

    @Test
    fun key_saved() {
        apiKeys.apiKey = ApiKey.ofOrNull("0123456789ab3f9a")
        capture("key_saved")
    }

    @Test
    @Config(qualifiers = "+night")
    fun key_saved_dark() {
        apiKeys.apiKey = ApiKey.ofOrNull("0123456789ab3f9a")
        capture("key_saved_dark")
    }

    @Test
    @Config(qualifiers = "w320dp-h1800dp")
    fun key_empty_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        capture("key_empty_large_font")
    }

    private fun KeyActivity.checkKey() {
        findViewById<TextInputEditText>(R.id.keyInput).setText("0123456789ab3f9a")
        findViewById<View>(R.id.checkKey).performClick()
    }

    private fun capture(
        name: String,
        prepare: (KeyActivity) -> Unit = {},
    ) {
        val intent = KeyActivity.intent(ApplicationProvider.getApplicationContext(), KeyService.Tly)
        ActivityScenario.launch<KeyActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity(prepare)
            idleMainLooper()
            scenario.onActivity { it.findViewById<NestedScrollView>(R.id.key_scroll).scrollTo(0, 0) }
            onView(isRoot()).captureRoboImage("src/test/screenshots/$name.png")
        }
    }
}
