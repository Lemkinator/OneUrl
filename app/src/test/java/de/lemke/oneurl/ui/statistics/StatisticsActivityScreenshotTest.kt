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

package de.lemke.oneurl.ui.statistics

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.isRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.google.android.material.tabs.TabLayout
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.startColorOnPrimaryCheck
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeStatisticsStore
import de.lemke.oneurl.data.URLRepository
import de.lemke.oneurl.di.ClockModule
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.StatisticsRange
import de.lemke.oneurl.domain.model.URL
import de.lemke.oneurl.domain.model.Zwsim
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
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
@Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "w360dp-h1220dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StatisticsActivityScreenshotTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @BindValue
    @JvmField
    val clock: Clock = SAMPLE_CLOCK

    @Inject
    lateinit var urlRepository: URLRepository

    @Inject
    lateinit var store: FakeStatisticsStore

    @Before
    fun setup() {
        hiltRule.inject()
        ApplicationProvider.getApplicationContext<HiltTestApplication>().startColorOnPrimaryCheck()
    }

    private fun capture(
        name: String,
        statistics: LinkStatistics? = sampleStatistics(),
        range: StatisticsRange = StatisticsRange.Month,
        url: URL = sampleUrl(Spoome.Default, "https://spoo.me/recipe5"),
    ) {
        runBlocking { urlRepository.addURL(url) }
        statistics?.let { store.statistics[url.shortURL] = it }
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), StatisticsActivity::class.java).putExtra(KEY_SHORT_URL, url.shortURL)
        ActivityScenario.launch<StatisticsActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity { page ->
                page.findViewById<TabLayout>(R.id.statistics_tabs).run { selectTab(getTabAt(range.ordinal)) }
            }
            idleMainLooper()
            onView(isRoot()).captureRoboImage("src/test/screenshots/$name.png")
        }
    }

    @Test
    fun statistics_month() = capture("statistics_month")

    @Test
    @Config(qualifiers = "+night")
    fun statistics_month_dark() = capture("statistics_month_dark")

    @Test
    fun statistics_quarter() = capture("statistics_quarter", range = StatisticsRange.Quarter)

    @Test
    @Config(qualifiers = "de-w320dp-h1900dp-xhdpi")
    fun statistics_large_font_de() {
        RuntimeEnvironment.setFontScale(2f)
        capture("statistics_large_font_de")
    }

    @Test
    @Config(qualifiers = "de-w900dp-h760dp-mdpi")
    fun statistics_tablet_de() = capture("statistics_tablet_de")

    @Test
    fun statistics_zwsim_week() =
        capture("statistics_zwsim_week", sampleCounts(), StatisticsRange.Week, sampleUrl(Zwsim, "https://zws.im/%F3%A0%81%AD", title = ""))

    @Test
    fun statistics_empty() = capture("statistics_empty", LinkStatistics(SAMPLE_NOW, total = 0, dailyClicks = emptyMap()))

    @Test
    fun statistics_error() = capture("statistics_error", statistics = null)
}
