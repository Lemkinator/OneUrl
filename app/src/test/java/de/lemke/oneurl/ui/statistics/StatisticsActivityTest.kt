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
import android.graphics.Color
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.tabs.TabLayout
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.startColorOnPrimaryCheck
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.FakeStatisticsStore
import de.lemke.oneurl.data.URLRepository
import de.lemke.oneurl.di.ClockModule
import de.lemke.oneurl.domain.model.ClickCountPeriod
import de.lemke.oneurl.domain.model.DailyClicks
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.NamedCount
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.StatisticsError
import de.lemke.oneurl.domain.model.StatisticsResult
import de.lemke.oneurl.domain.model.Zwsim
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import de.lemke.oneurl.ui.statistics.chart.BarChartView
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import java.time.Clock
import java.time.Duration
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import dev.oneuiproject.oneui.design.R as designR

@HiltAndroidTest
@UninstallModules(ClockModule::class)
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "w360dp-h1400dp")
class StatisticsActivityTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @BindValue
    @JvmField
    val clock: Clock = SAMPLE_CLOCK

    @Inject
    lateinit var urlRepository: URLRepository

    @Inject
    lateinit var client: FakeShortURLClient

    @Inject
    lateinit var store: FakeStatisticsStore

    @Inject
    lateinit var networkMonitor: FakeNetworkMonitor

    private val url = sampleUrl(Spoome.Default, "https://spoo.me/recipe5")

    @Before
    fun setup() {
        hiltRule.inject()
        runBlocking { urlRepository.addURL(url) }
        answerWith(sampleStatistics())
    }

    private fun answerWith(statistics: LinkStatistics) {
        client.statisticsResults[url.shortURL] = StatisticsResult.Success(statistics)
    }

    private fun failWith(error: StatisticsError) {
        client.statisticsResults[url.shortURL] = StatisticsResult.Failure(error)
    }

    private fun withPage(
        shortURL: String = url.shortURL,
        block: (StatisticsActivity) -> Unit,
    ) {
        val intent = Intent(ApplicationProvider.getApplicationContext(), StatisticsActivity::class.java).putExtra(KEY_SHORT_URL, shortURL)
        ActivityScenario.launch<StatisticsActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity(block)
        }
    }

    private fun StatisticsActivity.view(id: Int): View = findViewById(id)

    private fun StatisticsActivity.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun StatisticsActivity.clicks(id: Int): String = view(R.id.clicks_card).findViewById<TextView>(id).text.toString()

    private fun StatisticsActivity.rows(cardId: Int): List<String> =
        view(cardId)
            .findViewById<ViewGroup>(R.id.rows)
            .children
            .map { it.contentDescription.toString() }
            .toList()

    /** The lines of the legend of the devices card. */
    private val StatisticsActivity.legend: List<List<String>>
        get() =
            view(R.id.devices_card)
                .findViewById<ViewGroup>(R.id.legend)
                .children
                .map { line -> (line as ViewGroup).children.map { it.contentDescription.toString() }.toList() }
                .toList()

    private val StatisticsActivity.chart: BarChartView get() = findViewById(R.id.chart)
    private val StatisticsActivity.refreshLayout: SwipeRefreshLayout get() = findViewById(R.id.statistics_refresh_layout)

    private fun StatisticsActivity.pullDown() {
        val start = SystemClock.uptimeMillis()

        fun touch(
            action: Int,
            y: Float,
        ) = refreshLayout.dispatchTouchEvent(MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, refreshLayout.width / 2f, y, 0))
        touch(MotionEvent.ACTION_DOWN, 10f)
        for (step in 1..10) touch(MotionEvent.ACTION_MOVE, 10f + step * 60f)
        touch(MotionEvent.ACTION_UP, 610f)
        idleMainLooper()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
    }

    private fun StatisticsActivity.selectTab(index: Int) {
        findViewById<TabLayout>(R.id.statistics_tabs).run { selectTab(getTabAt(index)) }
        idleMainLooper()
    }

    @Test
    fun `shows the link and the clicks of the last 30 days`() =
        withPage { page ->
            page.text(R.id.statistics_link_title) shouldBe "Recipe for Saturday"
            page.text(R.id.statistics_link) shouldBe "spoo.me/recipe5"
            page.clicks(R.id.label) shouldBe "Clicks in 30 days"
            page.clicks(R.id.number) shouldBe "112"
            page.clicks(R.id.details).replace('\u202F', ' ') shouldBe "last one today, 6:20 PM"
            page.chart.chart.bars
                .mapNotNull { it.label } shouldBe listOf("Dec 3", "Dec 18", "today")
            page.chart.chart.bars
                .last()
                .description shouldBe "Fri, Jan 1, 11 clicks"
            page.view(R.id.statistics_notice).isVisible.shouldBeFalse()
            page.view(R.id.statistics_message).isVisible.shouldBeFalse()
        }

    private fun selectedTabTextColor(): Int {
        ApplicationProvider.getApplicationContext<HiltTestApplication>().startColorOnPrimaryCheck()
        var color = Color.TRANSPARENT
        withPage { page ->
            val tabs = page.findViewById<TabLayout>(R.id.statistics_tabs)
            val selected = tabs.getTabAt(tabs.selectedTabPosition)?.customView
            color = checkNotNull(selected).findViewById<TextView>(android.R.id.text1).currentTextColor
        }
        return color
    }

    @Test
    fun `the selected tab has light text on the accent color`() {
        selectedTabTextColor() shouldBe 0xFFFAFAFA.toInt()
    }

    @Test
    @Config(qualifiers = "+night")
    fun `the selected tab has black text on the pale accent color in dark mode`() {
        selectedTabTextColor() shouldBe Color.BLACK
    }

    @Test
    fun `a link without a title shows its address only`() {
        runBlocking { urlRepository.addURL(url.copy(shortURL = "https://spoo.me/untitled", title = "")) }

        withPage("https://spoo.me/untitled") { it.view(R.id.statistics_link_title).isVisible.shouldBeFalse() }
    }

    @Test
    fun `another range changes the clicks without a request`() =
        withPage { page ->
            page.selectTab(0)
            page.clicks(R.id.label) shouldBe "Clicks in 7 days"
            page.chart.chart.bars
                .map { it.label } shouldBe listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")

            page.selectTab(2)
            page.clicks(R.id.number) shouldBe "202"
            page.clicks(R.id.details).replace('\u202F', ' ') shouldBe "131 different visitors · last one today, 6:20 PM"
            page.chart.chart.bars.size shouldBe 13

            page.selectTab(2)
            client.statisticsRequests.size shouldBe 1
        }

    @Test
    fun `numbers from a time zone that was a day ahead keep their newest day`() {
        val tomorrow = SAMPLE_DAY.plusDays(1)
        store.statistics[url.shortURL] = sampleStatistics().copy(dailyClicks = DailyClicks(tomorrow, mapOf(tomorrow to 4)))

        withPage { page ->
            client.statisticsRequests.size shouldBe 0
            page.clicks(R.id.number) shouldBe "4"
            page.chart.chart.bars
                .last()
                .description shouldBe "Sat, Jan 2, 4 clicks"
        }
    }

    @Test
    fun `a tapped bar shows its day until the next tap`() =
        withPage { page ->
            page.chart.onBarClick(27)
            idleMainLooper()
            page.clicks(R.id.label) shouldBe "Wed, Dec 30"
            page.clicks(R.id.number) shouldBe "5"
            page.chart.chart.bars
                .single { it.isStrong }
                .description shouldBe "Wed, Dec 30, 5 clicks"

            page.chart.onBarClick(27)
            idleMainLooper()
            page.clicks(R.id.label) shouldBe "Clicks in 30 days"
        }

    @Test
    fun `lists the first five countries and the sum of the others`() =
        withPage { page ->
            page.rows(R.id.countries_card) shouldBe
                listOf(
                    "Germany, 94 clicks",
                    "Austria, 41 clicks",
                    "Netherlands, 24 clicks",
                    "France, 19 clicks",
                    "United Kingdom, 8 clicks",
                    "Others, 9 clicks",
                )
            page.rows(R.id.referrers_card) shouldBe listOf("Direct, 110 clicks", "instagram.com, 57 clicks", "google.com, 28 clicks")
            page.legend shouldBe
                listOf(listOf("Phone, 135 clicks", "Computer, 45 clicks"), listOf("Tablet, 12 clicks", "Unknown, 3 clicks"))
        }

    @Test
    fun `lists the sum of the other referrers`() {
        answerWith(sampleCounts().copy(referrers = List(7) { NamedCount("$it.com", 1) }))

        withPage { page -> page.rows(R.id.referrers_card).takeLast(2) shouldBe listOf("4.com, 1 click", "Others, 2 clicks") }
    }

    @Test
    fun `the visitors of all days do not show for one period`() =
        withPage { page ->
            page.selectTab(2)
            page.clicks(R.id.details) shouldStartWith "131 different visitors"

            page.chart.onBarClick(0)

            page.clicks(R.id.details) shouldStartWith "last one"
        }

    @Test
    fun `a card without data does not show`() {
        answerWith(sampleCounts().copy(lastVisit = null, countries = listOf(NamedCount("DE", 0))))

        withPage { page ->
            page.view(R.id.clicks_card).isVisible.shouldBeTrue()
            page
                .view(R.id.clicks_card)
                .findViewById<View>(R.id.details)
                .isVisible
                .shouldBeFalse()
            listOf(R.id.countries_card, R.id.referrers_card, R.id.devices_card).forEach { page.view(it).isVisible.shouldBeFalse() }
        }
    }

    @Test
    fun `a count without days shows alone`() {
        answerWith(LinkStatistics(SAMPLE_NOW, total = 99, visitors = 31))

        withPage { page ->
            page.view(R.id.statistics_tabs).isVisible.shouldBeFalse()
            page.chart.isVisible.shouldBeFalse()
            page.clicks(R.id.label) shouldBe "Last 90 days"
            page.clicks(R.id.number) shouldBe "99"
            page.clicks(R.id.details) shouldBe "31 different visitors"
        }
    }

    @Test
    fun `the last line opens the web page of the service`() =
        withPage { page ->
            page.view(R.id.statistics_web_page).isVisible.shouldBeTrue()

            page.view(designR.id.tv_tip_link).performClick()

            shadowOf(page).nextStartedActivity.data.toString() shouldBe "https://spoo.me/stats/recipe5"
        }

    @Test
    fun `a service without a web page for the numbers has no such line`() {
        val zwsim = sampleUrl(Zwsim, "https://zws.im/abc")
        runBlocking { urlRepository.addURL(zwsim) }

        withPage(zwsim.shortURL) { page -> page.view(R.id.statistics_web_page).isVisible.shouldBeFalse() }
    }

    @Test
    fun `a link the service does not know has no such line`() {
        failWith(StatisticsError.UnknownLink)

        withPage { page -> page.view(R.id.statistics_web_page).isVisible.shouldBeFalse() }
    }

    @Test
    fun `a link without any visit asks to share it`() {
        answerWith(sampleWithoutClicks())

        withPage { page ->
            page.text(R.id.statistics_message_title) shouldBe "No clicks yet"
            page.view(R.id.statistics_try_again).isVisible.shouldBeFalse()
            page.view(R.id.statistics_cards).isVisible.shouldBeFalse()
            page.view(R.id.statistics_tabs).isVisible.shouldBeFalse()
        }
    }

    @Test
    fun `a link whose last visit is long ago shows its cards`() {
        answerWith(sampleWithoutClicks().copy(lastVisit = SAMPLE_NOW - Duration.ofDays(200)))

        withPage { page ->
            page.clicks(R.id.number) shouldBe "0"
            page.clicks(R.id.details) shouldBe "last one on Jun 15"
        }
    }

    @Test
    fun `an old link with older clicks in its lists only shows them`() {
        val countries = listOf(NamedCount("DE", 30))
        answerWith(sampleWithoutClicks().copy(countries = countries, breakdownPeriod = ClickCountPeriod.AllTime))

        withPage { page ->
            page.clicks(R.id.number) shouldBe "0"
            page.rows(R.id.countries_card) shouldBe listOf("Germany, 30 clicks")
            page.view(R.id.statistics_message).isVisible.shouldBeFalse()
        }
    }

    @Test
    fun `an error without numbers offers another try`() {
        failWith(StatisticsError.NoAnswer)

        withPage { page ->
            page.text(R.id.statistics_message_title) shouldBe "Couldn’t load the clicks"
            page.text(R.id.statistics_message_text) shouldBe "spoo.me has no answer right now."
            answerWith(sampleStatistics())

            page.view(R.id.statistics_try_again).performClick()
            idleMainLooper()

            page.view(R.id.statistics_message).isVisible.shouldBeFalse()
            page.clicks(R.id.number) shouldBe "112"
        }
    }

    @Test
    fun `stored numbers stay without internet and tell their time`() {
        val lastDay = SAMPLE_DAY.minusDays(3)
        store.statistics[url.shortURL] =
            sampleStatistics().copy(fetchedAt = SAMPLE_NOW - Duration.ofDays(3), dailyClicks = DailyClicks(lastDay, mapOf(lastDay to 4)))
        networkMonitor.online = false

        withPage { page ->
            page.clicks(R.id.number) shouldBe "4"
            page.chart.chart.bars
                .last()
                .label shouldBe "Dec 29"
            page.view(R.id.statistics_notice).isVisible.shouldBeTrue()
            page.text(R.id.statistics_notice).replace('\u202F', ' ') shouldBe "No internet connection. Numbers from Dec 29, 6:20 PM."
            page.view(R.id.statistics_message).isVisible.shouldBeFalse()
        }
    }

    @Test
    fun `the first load shows the progress circle only`() {
        val gate = CompletableDeferred<Unit>()
        client.gate = gate

        withPage { page ->
            page.view(R.id.statistics_progress).isVisible.shouldBeTrue()
            page.view(R.id.statistics_message).isVisible.shouldBeFalse()
            page.refreshLayout.isRefreshing.shouldBeFalse()

            gate.complete(Unit)
            idleMainLooper()
            page.view(R.id.statistics_progress).isVisible.shouldBeFalse()
        }
    }

    @Test
    fun `the refresh item asks for new numbers and shows that it does`() =
        withPage { page ->
            val gate = CompletableDeferred<Unit>()
            client.gate = gate

            shadowOf(page).clickMenuItem(R.id.statistics_refresh).shouldBeTrue()
            idleMainLooper()
            page.refreshLayout.isRefreshing.shouldBeTrue()
            page.view(R.id.statistics_progress).isVisible.shouldBeFalse()

            gate.complete(Unit)
            idleMainLooper()
            page.refreshLayout.isRefreshing.shouldBeFalse()
            client.statisticsRequests.size shouldBe 2
        }

    @Test
    fun `a pull asks for new numbers and ends when they are here`() =
        withPage { page ->
            val gate = CompletableDeferred<Unit>()
            client.gate = gate

            page.pullDown()
            page.refreshLayout.isRefreshing.shouldBeTrue()
            client.statisticsRequests.size shouldBe 2

            gate.complete(Unit)
            idleMainLooper()
            page.refreshLayout.isRefreshing.shouldBeFalse()
        }

    @Test
    fun `a pull without internet ends at once`() =
        withPage { page ->
            networkMonitor.online = false

            repeat(2) {
                page.pullDown()
                page.refreshLayout.isRefreshing.shouldBeFalse()
            }
            client.statisticsRequests.size shouldBe 1
        }

    @Test
    fun `an unknown menu item is left to the system`() =
        withPage { page ->
            shadowOf(page).clickMenuItem(android.R.id.copy).shouldBeFalse()
        }

    @Test
    @Config(qualifiers = "w900dp-h700dp")
    fun `a tablet shows two columns, and one for a screen reader`() {
        withPage { page ->
            val columns = page.findViewById<LinearLayout>(R.id.statistics_cards)
            columns.orientation shouldBe LinearLayout.HORIZONTAL
            columns.getChildAt(0).width shouldBe columns.getChildAt(1).width
        }

        val manager = ApplicationProvider.getApplicationContext<HiltTestApplication>().getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setTouchExplorationEnabled(true)
        withPage { page ->
            val columns = page.findViewById<LinearLayout>(R.id.statistics_cards)
            columns.orientation shouldBe LinearLayout.VERTICAL
            columns.children.forEach { it.width shouldBe columns.width }
        }
    }

    @Test
    fun `three devices share one line`() {
        answerWith(sampleCounts().copy(devices = listOf("mobile", "desktop", "tablet").map { NamedCount(it, 1) }))

        withPage { page -> page.legend shouldBe listOf(listOf("Phone, 1 click", "Computer, 1 click", "Tablet, 1 click")) }
    }

    @Test
    fun `large fonts put each device on its own line and each bar below its name`() {
        RuntimeEnvironment.setFontScale(2f)

        withPage { page ->
            page.legend.map { it.size } shouldBe listOf(1, 1, 1, 1)
            val tab = page.findViewById<TabLayout>(R.id.statistics_tabs).findViewById<TextView>(android.R.id.text1)
            tab.textSize shouldBe 19.5f * page.resources.displayMetrics.density
            val row = page.view(R.id.countries_card).findViewById<ViewGroup>(R.id.rows).getChildAt(0) as ViewGroup
            row.findViewById<View>(R.id.bar).isVisible.shouldBeFalse()
            row.findViewById<View>(R.id.bar_below).width shouldBe row.width
        }
    }

    @Test
    fun `closes for a link that is gone`() =
        withPage("https://spoo.me/gone") { page ->
            page.isFinishing.shouldBeTrue()
            ShadowToast.getTextOfLatestToast() shouldBe "Link not found"
        }
}
