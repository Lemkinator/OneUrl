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
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.startColorOnPrimaryCheck
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.Tly
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "w412dp-h915dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProviderActivityScreenshotTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var userSettings: UserSettings

    @Inject
    lateinit var apiKeys: FakeApiKeyStore

    @Before
    fun setup() {
        hiltRule.inject()
        ApplicationProvider.getApplicationContext<HiltTestApplication>().startColorOnPrimaryCheck()
    }

    @Test
    fun provider_select() = capture(ProviderScreenMode.Select, "provider_select")

    @Test
    @Config(qualifiers = "+night")
    fun provider_select_dark() = capture(ProviderScreenMode.Select, "provider_select_dark")

    @Test
    fun provider_info() = capture(ProviderScreenMode.Info, "provider_info")

    @Test
    @Config(qualifiers = "+night")
    fun provider_info_dark() = capture(ProviderScreenMode.Info, "provider_info_dark")

    @Test
    @Config(qualifiers = "+de")
    fun provider_select_german() = capture(ProviderScreenMode.Select, "provider_select_german")

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun provider_select_tablet() {
        userSettings.selectedShortURLProvider = Tly.Default
        capture(ProviderScreenMode.Select, "provider_select_tablet")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-night-xhdpi")
    fun provider_select_tablet_dark() {
        userSettings.selectedShortURLProvider = Tly.Default
        capture(ProviderScreenMode.Select, "provider_select_tablet_dark")
    }

    @Test
    fun provider_select_key_ready() {
        apiKeys.apiKey = ApiKey.ofOrNull("0123456789ab3f9a")
        capture(ProviderScreenMode.Select, "provider_select_key_ready")
    }

    @Test
    @Config(qualifiers = "w320dp-h1800dp")
    fun provider_select_large_font() {
        RuntimeEnvironment.setFontScale(2f)
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val rows =
                    activity
                        .findViewById<RecyclerView>(R.id.provider_list)
                        .children
                        .filterIsInstance<ViewGroup>()
                        .toList()
                rows.isNotEmpty().shouldBeTrue()
                rows.forEach { row ->
                    val tags = row.findViewById<ViewGroup>(R.id.providerTags)
                    tags.children.forEach { tag ->
                        tag.right shouldBeLessThanOrEqual tags.width
                        (tag as TextView).lineCount shouldBe 1
                    }
                    row.findViewById<View>(R.id.providerInfo).right shouldBeLessThanOrEqual row.width
                }
            }
            onView(isRoot()).captureRoboImage("src/test/screenshots/provider_select_large_font.png")
        }
    }

    private fun capture(
        mode: ProviderScreenMode,
        name: String,
    ) {
        launchProviderActivity(mode).use {
            idleMainLooper()
            onView(isRoot()).captureRoboImage("src/test/screenshots/$name.png")
        }
    }
}
