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

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.view.View
import androidx.core.graphics.createBitmap
import androidx.core.view.drawToBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.AsyncDifferConfig
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.awaitMainLooperUntil
import de.lemke.commonutils.bypassOobe
import de.lemke.commonutils.data.SettingsRepository
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.read
import de.lemke.commonutils.tapHomeSearchPill
import de.lemke.commonutils.ui.widget.NoEntryView
import de.lemke.oneurl.R
import de.lemke.oneurl.data.URLRepository
import dev.oneuiproject.oneui.layout.NavDrawerLayout
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.util.concurrent.CountDownLatch
import javax.inject.Inject
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import de.lemke.commonutils.R as commonutilsR

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class MainActivityUrlListTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var urlRepository: URLRepository

    @Before
    fun setup() {
        hiltRule.inject()
        settings.bypassOobe()
    }

    @Test
    @Config(shadows = [ShadowActiveInputMethod::class])
    fun `the last link stays above the open keyboard`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/keyboard$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> activity.tapHomeSearchPill() }
            idleMainLooper()
            scenario.onActivity { activity -> activity.searchView().setQuery("da.gd", false) }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.searchView().requestFocus()
                activity.showKeyboard()
                activity.scrollToLastLink()
                val keyboardTop = activity.window.decorView.height - KEYBOARD_HEIGHT
                activity.lastLinkBottom() shouldBeLessThanOrEqual keyboardTop
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `the last link stays above the search pill`() =
        withLastLinkShown { activity ->
            activity.lastLinkBottom() shouldBeLessThanOrEqual activity.searchPill().boundsInWindow().top
        }

    @Test
    @Config(qualifiers = "w359dp-h640dp")
    fun `the last link stays above the add button on a narrow page`() =
        withLastLinkShown { activity ->
            activity.lastLinkBottom() shouldBeLessThanOrEqual activity.findViewById<View>(R.id.addFab).boundsInWindow().top
        }

    @Test
    @Config(qualifiers = "w359dp-h640dp")
    fun `the new last link stays above the add button after the last one is deleted`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/clear$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val viewModel = ViewModelProvider(activity)[MainViewModel::class.java]
                viewModel.delete(
                    listOf(
                        viewModel.state.value.urls
                            .last(),
                    ),
                )
            }
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == PRESCROLL_ITEM_COUNT - 1 }
            scenario.onActivity { activity ->
                activity.scrollToLastLink()
                activity.lastLinkBottom() shouldBeLessThanOrEqual activity.findViewById<View>(R.id.addFab).boundsInWindow().top
            }
        }
    }

    private fun withLastLinkShown(check: (MainActivity) -> Unit) {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/clear$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.scrollToLastLink()
                check(activity)
            }
        }
    }

    @Test
    fun `the empty state is centered between the app bar and the pill`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val emptyState = activity.noEntryView()
                val top =
                    activity
                        .drawerLayout()
                        .appBarLayout
                        .boundsInWindow()
                        .bottom
                val pillTop = activity.searchPill().boundsInWindow().top
                val spaceAbove = emptyState.lottieAnimationView.boundsInWindow().top - top
                val spaceBelow = pillTop - emptyState.textView.boundsInWindow().bottom
                spaceBelow shouldBeGreaterThan 0
                abs(spaceAbove - spaceBelow) shouldBeLessThanOrEqual (pillTop - top) / 10
            }
        }
    }

    @Test
    fun `the bound view follows the empty state`() {
        urlRepository.seedUrl("https://da.gd/bound1")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.drawerLayout().activeScrollable shouldBe activity.urlList()
                activity.tapHomeSearchPill()
                activity.searchView().setQuery("no such link", false)
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.drawerLayout().activeScrollable shouldBe activity.noEntryView().scrollingView
                activity.searchView().setQuery("da.gd", false)
            }
            idleMainLooper()
            scenario.onActivity { activity -> activity.drawerLayout().activeScrollable shouldBe activity.urlList() }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a short list paints one rounded card behind its rows only`() {
        urlRepository.seedUrl("https://da.gd/card1")
        urlRepository.seedUrl("https://da.gd/card2")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val list = activity.urlList()
                val lastRow = list.getChildAt(1)
                val picture = list.drawToBitmap()
                picture.getPixel(0, 0) shouldBe Color.TRANSPARENT
                picture.getPixel(0, lastRow.bottom - 1) shouldBe Color.TRANSPARENT
                picture.getPixel(1, lastRow.top) shouldBe CARD_COLOR
                picture.getPixel(list.width - 2, lastRow.top) shouldBe CARD_COLOR
                picture.getPixel(list.width / 2, lastRow.bottom + 1) shouldBe Color.TRANSPARENT
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `the rows fill the card and only its outer corners are round`() {
        repeat(3) { urlRepository.seedUrl("https://da.gd/corner$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val rows = List(3) { activity.urlList().getChildAt(it) }
                val height = rows.first().height
                rows.map { it.width }.distinct() shouldBe listOf(391)
                rows.all { it.clipToOutline }.shouldBeTrue()
                rows.map { it.outlineRect() } shouldBe
                    listOf(Rect(0, 0, 391, height + 26), Rect(0, -26, 391, height + 26), Rect(0, -26, 391, height))
                activity.tapHomeSearchPill()
                activity.searchView().setQuery("corner1", false)
            }
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == 1 }
            idleMainLooper()
            scenario.onActivity { activity ->
                val row = activity.urlList().getChildAt(0)
                row.outlineRect() shouldBe Rect(0, 0, 391, row.height)
            }
        }
    }

    private fun View.outlineRect(): Rect = Rect().also { rect -> Outline().also { outlineProvider.getOutline(this, it) }.getRect(rect) }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a scrolled list paints the card up to its edges`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/edge$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.urlList().scrollToPosition(PRESCROLL_ITEM_COUNT / 2) }
            idleMainLooper()
            scenario.onActivity { activity ->
                val list = activity.urlList()
                val card = LinkCardDecoration(activity)
                val picture = createBitmap(list.width, list.height)
                card.onDraw(Canvas(picture), list, RecyclerView.State())
                picture.getPixel(1, 0) shouldBe CARD_COLOR
                picture.getPixel(1, list.height - 1) shouldBe CARD_COLOR
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an empty list paints no card`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val picture = createBitmap(100, 100)
                LinkCardDecoration(activity).onDraw(Canvas(picture), activity.urlList(), RecyclerView.State())
                picture.getPixel(50, 50) shouldBe Color.TRANSPARENT
            }
        }
    }

    @Test
    fun `updateRecyclerView shows no-urls message when the list is empty`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.noEntryView().text shouldBe activity.getString(R.string.no_urls)
            }
        }
    }

    @Test
    fun `updateRecyclerView shows no-results message when searching with no matches`() {
        urlRepository.seedUrl("https://da.gd/searchnomatch1")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> activity.tapHomeSearchPill() }
            idleMainLooper()
            scenario.onActivity { activity -> activity.searchView().setQuery("no-such-query-matches-anything", false) }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.noEntryView().text shouldBe activity.getString(commonutilsR.string.commonutils_no_results_found)
            }
        }
    }

    @Test
    fun `updateRecyclerView shows no-favorites message when filtering with no favorites`() {
        urlRepository.seedUrl("https://da.gd/nofav1", favorite = false)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> activity.onOptionsItemSelected(menuItem(R.id.menu_item_only_show_favorites)) }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.noEntryView().text shouldBe activity.getString(R.string.no_favorite_urls)
            }
        }
    }

    @Test
    fun `updateRecyclerView clears the message and shows the list when non-empty`() {
        urlRepository.seedUrl("https://da.gd/listed1")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.noEntryView().text shouldBe ""
                activity.findViewById<RecyclerView>(R.id.urlList).adapter?.itemCount shouldBe 1
            }
        }
    }

    @Test
    fun `a new url scrolls the list back to the top`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val recycler = activity.findViewById<RecyclerView>(R.id.urlList)
                recycler.scrollToPosition(PRESCROLL_ITEM_COUNT - 1)
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                val layoutManager = activity.findViewById<RecyclerView>(R.id.urlList).layoutManager as LinearLayoutManager
                layoutManager.findFirstVisibleItemPosition() shouldNotBe 0
            }
            runBlocking { urlRepository.addURL(urlFixture("https://da.gd/newest")) }
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == PRESCROLL_ITEM_COUNT + 1 }
            scenario.onActivity { activity ->
                val recycler = activity.findViewById<RecyclerView>(R.id.urlList)
                recycler.adapter?.itemCount shouldBe PRESCROLL_ITEM_COUNT + 1
                val layoutManager = recycler.layoutManager as LinearLayoutManager
                layoutManager.findFirstVisibleItemPosition() shouldBe 0
            }
        }
    }

    @Test
    fun `a reveal that arrives before the list commits the url reveals it`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.read { it.urlList().firstVisiblePosition() } shouldBe 0
            scenario.moveToState(Lifecycle.State.CREATED)
            runBlocking { urlRepository.addURL(urlFixture("https://da.gd/newest")) }
            awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == PRESCROLL_ITEM_COUNT + 1 }
            scenario.moveToState(Lifecycle.State.RESUMED)
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == PRESCROLL_ITEM_COUNT + 1 }
            scenario.onActivity { activity ->
                activity.urlList().firstVisiblePosition() shouldBe 0
                activity.urlList().shortURLAt(0) shouldBe "https://da.gd/newest"
            }
        }
    }

    @Test
    fun `a reveal that arrives after the list committed the url reveals it`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it") }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            idleMainLooper()
            controller.get().urlList().scrollToPosition(PRESCROLL_ITEM_COUNT - 1)
            idleMainLooper()
            controller.get().urlList().firstVisiblePosition() shouldNotBe 0
            controller.pause().stop()
            runBlocking { urlRepository.addURL(urlFixture("https://da.gd/newest")) }
            awaitMainLooperUntil { controller.get().viewModelUrlCount() == PRESCROLL_ITEM_COUNT + 1 }
            controller.recreate()
            idleMainLooper()
            controller.get().urlList().firstVisiblePosition() shouldBe 0
            controller.get().urlList().shortURLAt(0) shouldBe "https://da.gd/newest"
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `two urls added in a row reveal the newer one`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.moveToState(Lifecycle.State.CREATED)
            runBlocking { urlRepository.addURL(urlFixture("https://da.gd/older")) }
            awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == PRESCROLL_ITEM_COUNT + 1 }
            runBlocking { urlRepository.addURL(urlFixture("https://da.gd/newer")) }
            awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == PRESCROLL_ITEM_COUNT + 2 }
            scenario.moveToState(Lifecycle.State.RESUMED)
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == PRESCROLL_ITEM_COUNT + 2 }
            scenario.onActivity { activity ->
                activity.urlList().firstVisiblePosition() shouldBe 0
                activity.urlList().shortURLAt(0) shouldBe "https://da.gd/newer"
                activity.urlList().shortURLAt(1) shouldBe "https://da.gd/older"
            }
        }
    }

    @Test
    fun `an older list that commits first keeps the reveal`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.urlList().scrollToPosition(PRESCROLL_ITEM_COUNT - 1) }
            idleMainLooper()
            val listDiffs = holdListDiffs()
            try {
                runBlocking { urlRepository.addURL(urlFixture("https://da.gd/older")) }
                awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == PRESCROLL_ITEM_COUNT + 1 }
                scenario.moveToState(Lifecycle.State.CREATED)
                runBlocking { urlRepository.addURL(urlFixture("https://da.gd/newer")) }
                awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == PRESCROLL_ITEM_COUNT + 2 }
                scenario.read { it.urlList().adapter?.itemCount } shouldBe PRESCROLL_ITEM_COUNT
            } finally {
                listDiffs.countDown()
            }
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == PRESCROLL_ITEM_COUNT + 1 }
            scenario.read { it.viewModelReveal() } shouldBe "https://da.gd/newer"
            scenario.moveToState(Lifecycle.State.RESUMED)
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == PRESCROLL_ITEM_COUNT + 2 }
            scenario.onActivity { activity ->
                activity.urlList().firstVisiblePosition() shouldBe 0
                activity.urlList().shortURLAt(0) shouldBe "https://da.gd/newer"
            }
        }
    }

    @Test
    fun `a new url deleted before the list shows it leaves the scroll position alone`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.urlList().scrollToPosition(PRESCROLL_ITEM_COUNT - 1) }
            idleMainLooper()
            val scrolledTo = scenario.read { it.urlList().firstVisiblePosition() }
            scrolledTo shouldNotBe 0
            scenario.moveToState(Lifecycle.State.CREATED)
            val deleted = urlFixture("https://da.gd/deleted")
            runBlocking { urlRepository.addURL(deleted) }
            awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == PRESCROLL_ITEM_COUNT + 1 }
            runBlocking { urlRepository.deleteURL(deleted) }
            awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == PRESCROLL_ITEM_COUNT }
            scenario.moveToState(Lifecycle.State.RESUMED)
            awaitMainLooperUntil { scenario.read { it.adapterHoldsViewModelUrlInstances() } }
            scenario.onActivity { activity ->
                activity.urlList().adapter?.itemCount shouldBe PRESCROLL_ITEM_COUNT
                activity.urlList().firstVisiblePosition() shouldBe scrolledTo
            }
        }
    }

    @Test
    fun `a favorites filter that hides the new url drops its reveal`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it", favorite = it < FAVORITE_ITEM_COUNT) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.moveToState(Lifecycle.State.CREATED)
            runBlocking { urlRepository.addURL(urlFixture("https://da.gd/hidden")) }
            awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == PRESCROLL_ITEM_COUNT + 1 }
            scenario.onActivity { it.onOptionsItemSelected(menuItem(R.id.menu_item_only_show_favorites)) }
            awaitMainLooperUntil { scenario.read { it.viewModelUrlCount() } == FAVORITE_ITEM_COUNT }
            scenario.moveToState(Lifecycle.State.RESUMED)
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == FAVORITE_ITEM_COUNT }
            scenario.onActivity { it.onOptionsItemSelected(menuItem(R.id.menu_item_show_all)) }
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == PRESCROLL_ITEM_COUNT + 1 }
            scenario.onActivity { activity ->
                activity.urlList().firstVisiblePosition() shouldNotBe 0
                activity.urlList().shortURLAt(0) shouldBe null
            }
        }
    }

    @Test
    fun `a handled reveal does not scroll again after a recreation`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            runBlocking { urlRepository.addURL(urlFixture("https://da.gd/newest")) }
            awaitMainLooperUntil { scenario.read { it.urlList().adapter?.itemCount } == PRESCROLL_ITEM_COUNT + 1 }
            scenario.read { it.viewModelReveal() } shouldBe null
            scenario.onActivity { it.urlList().scrollToPosition(PRESCROLL_ITEM_COUNT / 2) }
            idleMainLooper()
            val scrolledTo = scenario.read { it.urlList().firstVisiblePosition() }
            scrolledTo shouldNotBe 0

            scenario.recreate()
            idleMainLooper()

            scenario.read { it.urlList().firstVisiblePosition() } shouldBe scrolledTo
        }
    }

    @Test
    fun `recreate without a new url keeps the scroll position`() {
        repeat(PRESCROLL_ITEM_COUNT) { urlRepository.seedUrl("https://da.gd/bulk$it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.urlList().scrollToPosition(PRESCROLL_ITEM_COUNT / 2) }
            idleMainLooper()
            val scrolledTo = scenario.read { it.urlList().firstVisiblePosition() }
            scrolledTo shouldNotBe 0
            scenario.recreate()
            idleMainLooper()
            scenario.read { it.urlList().firstVisiblePosition() } shouldBe scrolledTo
        }
    }

    /** Holds every list diff on the executor that all `AsyncListDiffer`s share, until the returned latch opens. */
    private fun holdListDiffs(): CountDownLatch {
        val release = CountDownLatch(1)
        val unusedCallback =
            object : DiffUtil.ItemCallback<Any>() {
                override fun areItemsTheSame(
                    oldItem: Any,
                    newItem: Any,
                ) = false

                override fun areContentsTheSame(
                    oldItem: Any,
                    newItem: Any,
                ) = false
            }
        val executor = AsyncDifferConfig.Builder(unusedCallback).build().backgroundThreadExecutor
        repeat(LIST_DIFF_THREADS) { executor.execute { release.await() } }
        return release
    }

    private fun MainActivity.noEntryView(): NoEntryView = findViewById(R.id.noEntryView)

    private fun MainActivity.drawerLayout(): NavDrawerLayout = findViewById(R.id.drawerLayout)

    private fun MainActivity.lastPosition(): Int = checkNotNull(urlList().adapter).itemCount - 1

    private fun MainActivity.urlList(): RecyclerView = findViewById(R.id.urlList)

    private fun MainActivity.scrollToLastLink() {
        urlList().scrollToPosition(lastPosition())
        idleMainLooper()
        while (urlList().canScrollVertically(1)) urlList().scrollBy(0, urlList().height)
        idleMainLooper()
    }

    private fun MainActivity.lastLinkBottom(): Int =
        checkNotNull(urlList().findViewHolderForAdapterPosition(lastPosition())).itemView.boundsInWindow().bottom

    private fun RecyclerView.firstVisiblePosition(): Int = (layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()

    private fun RecyclerView.shortURLAt(position: Int): String? =
        (findViewHolderForAdapterPosition(position) as URLAdapter.ViewHolder?)?.listItemTitle?.text?.toString()

    private fun MainActivity.viewModelUrlCount(): Int =
        ViewModelProvider(this)[MainViewModel::class.java]
            .state.value.urls.size

    private fun MainActivity.viewModelReveal(): String? =
        ViewModelProvider(this)[MainViewModel::class.java]
            .state.value.reveal

    private fun MainActivity.adapterHoldsViewModelUrlInstances(): Boolean {
        val urls = ViewModelProvider(this)[MainViewModel::class.java].state.value.urls
        val adapter = urlList().adapter as URLAdapter
        return adapter.itemCount == urls.size && urls.indices.all { adapter.getItemByPosition(it) === urls[it] }
    }

    private companion object {
        const val LIST_DIFF_THREADS = 2
        const val PRESCROLL_ITEM_COUNT = 30
        const val FAVORITE_ITEM_COUNT = 3
        const val CARD_COLOR = 0xFFFCFCFF.toInt()
    }
}
