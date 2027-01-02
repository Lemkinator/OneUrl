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

import android.view.ViewGroup
import android.widget.EditText
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.SynchronousLottieRule
import de.lemke.commonutils.bypassOobe
import de.lemke.commonutils.data.SettingsRepository
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.pinLottieAnimations
import de.lemke.commonutils.startColorOnPrimaryCheck
import de.lemke.commonutils.tapHomeSearchPill
import de.lemke.oneurl.R
import de.lemke.oneurl.data.URLRepository
import de.lemke.oneurl.di.ClockModule
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.URL
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.appcompat.R as appcompatR

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@UninstallModules(ClockModule::class)
class MainActivityScreenshotTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @get:Rule(order = 1)
    val synchronousLottie = SynchronousLottieRule()

    @BindValue
    @JvmField
    val clock: Clock =
        Clock.fixed(
            Instant.parse(if ("night" in RuntimeEnvironment.getQualifiers().split("-")) "2026-12-30T22:00:00Z" else "2026-12-30T12:00:00Z"),
            ZoneOffset.UTC,
        )

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var urlRepository: URLRepository

    @Before
    fun setup() {
        hiltRule.inject()
        ApplicationProvider.getApplicationContext<HiltTestApplication>().startColorOnPrimaryCheck()
        settings.bypassOobe()
    }

    @Test
    fun main_default() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_default.png")
    }

    @Test
    @Config(qualifiers = "+night")
    fun main_default_dark() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_default_dark.png")
    }

    @Test
    fun main_empty() {
        launchAndCapture("src/test/screenshots/main_empty.png")
    }

    @Test
    @Config(qualifiers = "+night")
    fun main_empty_dark() {
        launchAndCapture("src/test/screenshots/main_empty_dark.png")
    }

    @Test
    fun main_search() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_search.png") { search("blog") }
    }

    @Test
    @Config(qualifiers = "+night")
    fun main_search_dark() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_search_dark.png") { search("blog") }
    }

    @Test
    fun main_search_empty() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_search_empty.png") { search("no such link") }
    }

    @Test
    @Config(qualifiers = "+night")
    fun main_search_empty_dark() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_search_empty_dark.png") { search("no such link") }
    }

    @Test
    fun main_selection() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_selection.png") { selectFirstLink() }
    }

    @Test
    @Config(qualifiers = "+night")
    fun main_selection_dark() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_selection_dark.png") { selectFirstLink() }
    }

    @Test
    fun main_deleted() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_deleted.png") { deleteFirstLink() }
    }

    @Test
    @Config(qualifiers = "+de-night")
    fun main_deleted_dark() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_deleted_dark.png") { deleteFirstLink() }
    }

    @Test
    @Config(qualifiers = "sw600dp-w960dp-h600dp-land")
    fun main_tablet() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_tablet.png")
    }

    @Test
    @Config(qualifiers = "sw600dp-w960dp-h600dp-land-night")
    fun main_tablet_dark() {
        seedUrls()
        launchAndCapture("src/test/screenshots/main_tablet_dark.png")
    }

    private fun launchAndCapture(
        fileName: String,
        prepare: ActivityScenario<MainActivity>.() -> Unit = {},
    ) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.prepare()
            scenario.onActivity { activity -> activity.findViewById<ViewGroup>(R.id.noEntryView).pinLottieAnimations() }
            onView(isRoot()).captureRoboImage(fileName)
        }
    }

    private fun ActivityScenario<MainActivity>.search(query: String) {
        onActivity { it.tapHomeSearchPill() }
        idleMainLooper()
        onActivity { activity ->
            activity.searchView().setQuery(query, false)
            activity.findViewById<EditText>(appcompatR.id.search_src_text).isCursorVisible = false
        }
        idleMainLooper()
    }

    private fun ActivityScenario<MainActivity>.selectFirstLink() {
        onActivity { it.longClickFirstItem() }
        idleMainLooper()
    }

    private fun ActivityScenario<MainActivity>.deleteFirstLink() {
        selectFirstLink()
        onActivity { activity ->
            (activity.window.decorView as ViewGroup).descendants.first { it.id == R.id.menu_item_delete }.performClick()
        }
        idleMainLooper()
    }

    private fun seedUrls() =
        runBlocking {
            urlRepository.addURL(testUrl("https://da.gd/blog1", "My Blog", "Personal blog homepage"))
            urlRepository.addURL(testUrl("https://da.gd/docs42", "Project Docs", "Documentation site", favorite = true))
            urlRepository.addURL(testUrl("https://da.gd/repo9x", "Repository", "Source code repository"))
        }

    private fun testUrl(
        shortURL: String,
        title: String,
        description: String,
        favorite: Boolean = false,
    ) = URL(
        shortURL = shortURL,
        longURL = "https://example.com/${title.lowercase().replace(' ', '-')}",
        shortURLProvider = Dagd,
        favorite = favorite,
        title = title,
        description = description,
        added = ZonedDateTime.parse("2024-01-15T10:30:00Z"),
    )
}
