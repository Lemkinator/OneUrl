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

import android.content.ClipboardManager
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.bypassOobe
import de.lemke.commonutils.data.SettingsRepository
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.tapHomeSearchPill
import de.lemke.oneurl.R
import de.lemke.oneurl.data.URLRepository
import de.lemke.oneurl.domain.model.URL
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.longs.shouldBeInRange
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import java.time.Duration
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val MAX_GAP_DP = 24
private const val STEP_MS = 100L

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class MainActivityMessageTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var urlRepository: URLRepository

    @Inject
    lateinit var listMessages: ListMessages

    @Before
    fun setup() {
        hiltRule.inject()
        settings.bypassOobe()
        urlRepository.seedUrl("https://da.gd/kept")
    }

    @Test
    fun `undo brings a deleted selection back with its stars`() {
        urlRepository.seedUrl("https://da.gd/starred", favorite = true)
        urlRepository.seedUrl("https://da.gd/plain")
        val stored = storedURLs()
        withList { scenario ->
            scenario.deleteFirst(2)

            scenario.onActivity { activity ->
                activity.messageText() shouldBe "2 links deleted"
                activity.messageAction().text.toString() shouldBe "Undo"
                storedURLs().map { it.shortURL } shouldBe listOf("https://da.gd/kept")
                activity.messageAction().performClick()
            }
            idleFor(1)

            storedURLs() shouldBe stored
            scenario.onActivity { it.messageText().shouldBeNull() }
        }
    }

    @Test
    fun `one deleted link is counted as one`() =
        withList { scenario ->
            scenario.deleteFirst(1)

            scenario.onActivity { it.messageText() shouldBe "1 link deleted" }
        }

    @Test
    @Config(qualifiers = "+de")
    fun `the message is German on a German device`() =
        withList { scenario ->
            scenario.deleteFirst(1)

            scenario.onActivity { activity ->
                activity.messageText() shouldBe "1 Link gelöscht"
                activity.messageAction().text.toString() shouldBe "Rückgängig"
            }
        }

    @Test
    fun `the message leaves after five seconds and does not come back`() =
        withList { scenario ->
            val deleted = runBlocking { urlRepository.deleteURLs(storedURLs()) }
            val start = SystemClock.uptimeMillis()
            listMessages.post(ListMessage.LinksDeleted(deleted))
            idleMainLooper()

            while (scenario.showsMessage()) shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(STEP_MS))

            SystemClock.uptimeMillis() - start shouldBeInRange 5000L..6000L
            scenario.recreate()
            idleMainLooper()
            scenario.showsMessage() shouldBe false
        }

    @Test
    fun `a recreated list still offers the undo`() {
        val stored = storedURLs()
        withList { scenario ->
            scenario.deleteFirst(1)

            scenario.recreate()
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.messageText() shouldBe "1 link deleted"
                activity.messageAction().performClick()
            }
            idleFor(1)

            storedURLs() shouldBe stored
        }
    }

    @Test
    fun `a short pause does not start the message again`() =
        withList { scenario ->
            scenario.deleteFirst(1)
            lateinit var action: View
            scenario.onActivity { action = it.messageAction() }

            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            idleMainLooper()

            scenario.onActivity { it.messageAction() shouldBeSameInstanceAs action }
        }

    @Test
    fun `a closed list does not show its message at the next start`() {
        withList { it.deleteFirst(1) }
        idleMainLooper()

        withList { scenario -> scenario.onActivity { it.messageText().shouldBeNull() } }
    }

    @Test
    fun `a second deletion replaces the message of the first`() {
        urlRepository.seedUrl("https://da.gd/second")
        withList { scenario ->
            scenario.deleteFirst(1)
            scenario.deleteFirst(1)
            idleFor(1)

            scenario.onActivity { activity ->
                activity.messageText() shouldBe "1 link deleted"
                activity.messageAction().performClick()
            }
            idleFor(1)

            storedURLs().size shouldBe 1
        }
    }

    @Test
    fun `the message of a new link copies it`() =
        withList { scenario ->
            listMessages.post(ListMessage.LinkCreated("https://da.gd/new", "title"))
            idleMainLooper()

            scenario.onActivity { activity ->
                activity.messageText() shouldBe "Short link created"
                activity.messageAction().text.toString() shouldBe "Copy"
                activity.messageAction().performClick()
                activity
                    .getSystemService(ClipboardManager::class.java)
                    .primaryClip!!
                    .getItemAt(0)
                    .text
                    .toString() shouldBe "https://da.gd/new"
            }
            idleFor(1)
            listMessages.message.value shouldBe ListMessage.None
        }

    @Test
    fun `a link created before the list opens shows its message in the list`() {
        listMessages.post(ListMessage.LinkCreated("https://da.gd/new", "title"))

        withList { scenario -> scenario.onActivity { it.messageText() shouldBe "Short link created" } }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `the message floats above the pill and the add button`() = assertAboveAddButton()

    @Test
    @Config(qualifiers = "w359dp-h640dp")
    fun `the message floats above the raised add button of a narrow page`() = assertAboveAddButton()

    private fun assertAboveAddButton() =
        withList { scenario ->
            scenario.onActivity { it.showNavigationBar() }
            scenario.deleteFirst(1)
            idleFor(1)

            scenario.onActivity { activity ->
                activity.messageBottom() shouldBeLessThanOrEqual activity.searchPill().boundsInWindow().top
                activity.assertMessageStandsOn(activity.findViewById(R.id.addFab))
            }
        }

    @Test
    @Config(qualifiers = "w359dp-h640dp", shadows = [ShadowActiveInputMethod::class])
    fun `the message stays above the search field and the keyboard`() =
        withList { scenario ->
            scenario.onActivity { it.tapHomeSearchPill() }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.searchView().setQuery("da.gd", false)
                activity.showKeyboard()
            }
            idleMainLooper()
            scenario.deleteFirst(1)
            idleFor(1)

            scenario.onActivity { it.assertMessageStandsOn(it.searchView()) }
        }

    private fun MainActivity.assertMessageStandsOn(view: View) {
        val top = view.boundsInWindow().top
        messageBottom() shouldBeLessThanOrEqual top
        messageBottom() shouldBeGreaterThanOrEqual top - (MAX_GAP_DP * resources.displayMetrics.density).toInt()
    }

    private fun MainActivity.messageBottom(): Int = (messageAction().parent as View).boundsInWindow().bottom

    private fun withList(block: (ActivityScenario<MainActivity>) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            block(scenario)
        }

    private fun ActivityScenario<MainActivity>.showsMessage(): Boolean {
        var text: String? = null
        onActivity { text = it.messageText() }
        return text != null
    }

    private fun ActivityScenario<MainActivity>.deleteFirst(count: Int) {
        onActivity { it.longClickFirstItem() }
        idleMainLooper()
        onActivity { activity ->
            val list = activity.findViewById<RecyclerView>(R.id.urlList)
            repeat(count - 1) { list.findViewHolderForAdapterPosition(it + 1)!!.itemView.performClick() }
        }
        idleMainLooper()
        onActivity { activity ->
            (activity.window.decorView as ViewGroup).descendants.first { it.id == R.id.menu_item_delete }.performClick()
        }
        idleMainLooper()
    }

    private fun storedURLs(): List<URL> = runBlocking { urlRepository.observeURLs().first() }

    private fun idleFor(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
}
