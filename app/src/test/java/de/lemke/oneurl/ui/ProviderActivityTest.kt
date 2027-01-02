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

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.os.Parcel
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.awaitMainLooperUntil
import de.lemke.commonutils.idleMainLooper
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.Tly
import dev.oneuiproject.oneui.layout.ToolbarLayout
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "w360dp-h1600dp")
class ProviderActivityTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var userSettings: UserSettings

    @Inject
    lateinit var apiKeys: FakeApiKeyStore

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    @Config(qualifiers = "w360dp-h400dp")
    fun `the last provider stays above the navigation bar`() {
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.showNavigationBar()
                val list = activity.findViewById<RecyclerView>(R.id.provider_list)
                val last = checkNotNull(list.adapter).itemCount - 1
                repeat(2) {
                    list.scrollToPosition(last)
                    idleMainLooper()
                }
                checkNotNull(list.findViewHolderForAdapterPosition(last)).itemView.boundsInWindow().bottom shouldBeLessThanOrEqual
                    activity.window.decorView.height - NAVIGATION_BAR_HEIGHT
            }
        }
    }

    @Test
    fun `clicking a provider item in select mode finishes the activity`() {
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            scenario.onActivity { activity ->
                idleMainLooper()
                activity
                    .findViewById<RecyclerView>(R.id.provider_list)
                    .findViewHolderForAdapterPosition(1)!!
                    .itemView
                    .performClick()
            }
            idleMainLooper()
            scenario.onActivity { activity -> activity.isFinishing.shouldBeTrue() }
        }
    }

    @Test
    fun `a resting page has no enabled back callback`() {
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> activity.onBackPressedDispatcher.hasEnabledCallbacks() shouldBe false }
        }
    }

    @Test
    fun `clicking a provider item in info mode shows the provider info bottom sheet`() {
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            scenario.onActivity { activity ->
                idleMainLooper()
                activity
                    .findViewById<RecyclerView>(R.id.provider_list)
                    .findViewHolderForAdapterPosition(1)!!
                    .itemView
                    .performClick()
                idleMainLooper()
                activity.supportFragmentManager.findFragmentByTag(ProviderInfoBottomSheet::class.java.simpleName) shouldNotBe null
            }
        }
    }

    @Test
    fun `long-clicking a provider item in select mode shows the provider info bottom sheet and keeps the screen open`() {
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            scenario.onActivity { activity ->
                idleMainLooper()
                val handled =
                    activity
                        .findViewById<RecyclerView>(R.id.provider_list)
                        .findViewHolderForAdapterPosition(1)!!
                        .itemView
                        .performLongClick()
                idleMainLooper()
                handled.shouldBeTrue()
                activity.supportFragmentManager.findFragmentByTag(ProviderInfoBottomSheet::class.java.simpleName) shouldNotBe null
                activity.isFinishing shouldBe false
            }
        }
    }

    @Test
    fun `double tap on a provider item in info mode shows one provider info bottom sheet`() {
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val itemView =
                    activity
                        .findViewById<RecyclerView>(R.id.provider_list)
                        .findViewHolderForAdapterPosition(1)!!
                        .itemView
                itemView.performClick()
                itemView.performClick()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.supportFragmentManager.fragments.count { it is ProviderInfoBottomSheet } shouldBe 1
            }
        }
    }

    @Test
    fun `a provider info request shows one bottom sheet that a recreation does not show again`() {
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity
                    .findViewById<RecyclerView>(R.id.provider_list)
                    .findViewHolderForAdapterPosition(1)!!
                    .itemView
                    .performClick()
            }
            idleMainLooper()
            scenario.recreate()
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.supportFragmentManager.fragments.count { it is ProviderInfoBottomSheet } shouldBe 1
                ViewModelProvider(activity)[ProviderViewModel::class.java].navigation.value shouldBe ProviderNavigation.None
            }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h240dp")
    fun `the list in select mode scrolls to the selected provider and reports the scroll done`() {
        userSettings.selectedShortURLProvider = Spoome.Emoji
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val layoutManager = activity.findViewById<RecyclerView>(R.id.provider_list).layoutManager as LinearLayoutManager
                layoutManager.findFirstVisibleItemPosition() shouldBeGreaterThan 0
                (6 in layoutManager.findFirstCompletelyVisibleItemPosition()..layoutManager.findLastCompletelyVisibleItemPosition())
                    .shouldBeTrue()
                ViewModelProvider(activity)[ProviderViewModel::class.java].state.value.scrollToPosition shouldBe null
            }
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h240dp")
    fun `the list in info mode starts at the top`() {
        userSettings.selectedShortURLProvider = Spoome.Emoji
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val layoutManager = activity.findViewById<RecyclerView>(R.id.provider_list).layoutManager as LinearLayoutManager
                layoutManager.findFirstVisibleItemPosition() shouldBe 0
            }
        }
    }

    @Test
    fun `select mode titles the screen Providers and marks only the current provider`() {
        userSettings.selectedShortURLProvider = Spoome.Emoji
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.screenTitle() shouldBe "Providers"
                activity.markedProviderTitles() shouldBe listOf(Spoome.Emoji.name)
            }
        }
    }

    @Test
    fun `info mode titles the screen Provider info and marks no provider`() {
        userSettings.selectedShortURLProvider = Spoome.Emoji
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.screenTitle() shouldBe "Provider info"
                activity.markedProviderTitles() shouldBe emptyList()
            }
        }
    }

    @Test
    @Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "de")
    fun `the screen title is localized in German per mode`() {
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            scenario.onActivity { activity -> activity.screenTitle() shouldBe "Anbieter" }
        }
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            scenario.onActivity { activity -> activity.screenTitle() shouldBe "Anbieter-Info" }
        }
    }

    @Test
    fun `a recreation keeps the mode title and mark`() {
        userSettings.selectedShortURLProvider = Dagd
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.recreate()
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.screenTitle() shouldBe "Providers"
                activity.markedProviderTitles() shouldBe listOf("da.gd")
            }
        }
    }

    @Test
    fun `an intent without a mode finishes the activity`() {
        ActivityScenario.launch<ProviderActivity>(Intent(ApplicationProvider.getApplicationContext(), ProviderActivity::class.java)).use {
            it.state shouldBe Lifecycle.State.DESTROYED
        }
    }

    @Test
    fun `an intent with an unknown mode finishes the activity`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), ProviderActivity::class.java).putExtra(ProviderActivity.KEY_MODE, "Browse")
        ActivityScenario.launch<ProviderActivity>(intent).use {
            it.state shouldBe Lifecycle.State.DESTROYED
        }
    }

    @Test
    fun `a parceled launch intent keeps the mode`() {
        val parcel = Parcel.obtain()
        val restored =
            try {
                ProviderActivity.intent(ApplicationProvider.getApplicationContext(), ProviderScreenMode.Select).writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                Intent.CREATOR.createFromParcel(parcel)
            } finally {
                parcel.recycle()
            }
        ActivityScenario.launch<ProviderActivity>(restored).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> activity.screenTitle() shouldBe "Providers" }
        }
    }

    @Test
    fun `a row reads as one sentence with its state and keeps its info button apart`() {
        userSettings.selectedShortURLProvider = Dagd
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val row = activity.rowTitled("da.gd")
                row.contentDescription shouldBe "da.gd. Shows a preview page first. Own alias possible. Statistics."
                ViewCompat.getStateDescription(row) shouldBe "Selected"
                ViewCompat.getStateDescription(activity.rowTitled("is.gd")) shouldBe "Not selected"
                activity.rowTitled("t.ly").contentDescription shouldBe "t.ly. API key missing."
                row.findViewById<View>(R.id.providerInfo).contentDescription shouldBe "Provider info for da.gd"
                (row as ViewGroup).getChildAt(1).importantForAccessibility shouldBe View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        }
    }

    @Test
    @Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "de")
    fun `a row reads as one sentence in German`() {
        userSettings.selectedShortURLProvider = Dagd
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val row = activity.rowTitled("da.gd")
                row.contentDescription shouldBe "da.gd. Zeigt erst eine Zwischenseite. Eigenes Kürzel möglich. Statistik."
                ViewCompat.getStateDescription(row) shouldBe "Ausgewählt"
                row.findViewById<View>(R.id.providerInfo).contentDescription shouldBe "Anbieter-Info zu da.gd"
            }
        }
    }

    @Test
    fun `info mode shows no radio button and no selection state`() {
        launchProviderActivity(ProviderScreenMode.Info).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val row = activity.rowTitled("da.gd")
                row.findViewById<View>(R.id.providerRadio).isVisible.shouldBeFalse()
                ViewCompat.getStateDescription(row) shouldBe null
            }
        }
    }

    @Test
    fun `the info button shows the provider info and selects nothing`() {
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.rowTitled("da.gd").findViewById<View>(R.id.providerInfo).performClick() }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.supportFragmentManager.fragments.count { it is ProviderInfoBottomSheet } shouldBe 1
                activity.isFinishing shouldBe false
            }
        }
    }

    @Test
    fun `a saved key changes only the rows of its service`() {
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val adapter = activity.findViewById<RecyclerView>(R.id.provider_list).adapter as ProviderAdapter
                val changed = mutableListOf<Int>()
                adapter.registerAdapterDataObserver(
                    object : RecyclerView.AdapterDataObserver() {
                        override fun onItemRangeChanged(
                            positionStart: Int,
                            itemCount: Int,
                            payload: Any?,
                        ) {
                            changed += positionStart until positionStart + itemCount
                        }
                    },
                )

                apiKeys.apiKey = ApiKey.ofOrNull("abc123")
                awaitMainLooperUntil { changed.isNotEmpty() }
                idleMainLooper()

                changed shouldBe listOf(8, 9)
                activity.rowTitled("t.ly").contentDescription shouldBe "t.ly. API key saved."
            }
        }
    }

    @Test
    fun `the list shows no row until the stored keys are read`() {
        val read = CompletableDeferred<Unit>()
        apiKeys.gate = read
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.rows() shouldBe emptyList()

                read.complete(Unit)
                idleMainLooper()

                activity.rowTitled("t.ly").contentDescription shouldBe "t.ly. API key missing."
            }
        }
    }

    @Test
    fun `a provider without its key opens the key page and keeps the list`() {
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.rowTitled("t.ly").performClick()
                idleMainLooper()

                val started = shadowOf(activity).nextStartedActivity
                started.component?.className shouldBe KeyActivity::class.java.name
                started.getStringExtra("keyService") shouldBe "Tly"
                activity.isFinishing shouldBe false
                activity.findViewById<View>(R.id.key_pane).isVisible shouldBe false
            }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun `a wide screen shows the key page beside the list`() {
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.key_pane).isVisible shouldBe false

                repeat(2) {
                    activity.rowTitled("t.ly").performClick()
                    idleMainLooper()
                }

                shadowOf(activity).nextStartedActivity shouldBe null
                activity.findViewById<View>(R.id.key_pane).isVisible shouldBe true
                activity.findViewById<TextView>(R.id.key_pane_title).text.toString() shouldBe "Set up T.LY"
                activity.supportFragmentManager.fragments.count { it is KeyFragment } shouldBe 1
            }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun `the key page beside the list hides when the screen gets narrow and returns with the width`() {
        userSettings.selectedShortURLProvider = Tly.Default
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val pane = activity.findViewById<View>(R.id.key_pane)
                pane.isVisible shouldBe true
                activity.blocksScreenshots() shouldBe true
                activity.findViewById<EditText>(R.id.keyInput).setText("abc123")

                listOf(800 to false, 1280 to true).forEach { (width, shown) ->
                    activity.changeWidth(width)

                    idleMainLooper()

                    pane.isVisible shouldBe shown
                    activity.blocksScreenshots() shouldBe shown
                }
                activity.findViewById<EditText>(R.id.keyInput).text.toString() shouldBe "abc123"

                apiKeys.apiKey = ApiKey.ofOrNull("abc123")
                idleMainLooper()
                activity.blocksScreenshots() shouldBe false
                activity.findViewById<View>(R.id.replaceKey).performClick()
                idleMainLooper()
                activity.blocksScreenshots() shouldBe true
                activity.findViewById<View>(R.id.cancelReplace).performClick()
                idleMainLooper()
                activity.findViewById<View>(R.id.savedKey).isVisible shouldBe true
                activity.blocksScreenshots() shouldBe false
            }
        }
    }

    @Test
    fun `a narrow screen that opens at a provider without its key builds no key page`() {
        userSettings.selectedShortURLProvider = Tly.Default
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.key_pane).isVisible shouldBe false
                activity.supportFragmentManager.fragments.count { it is KeyFragment } shouldBe 0
                activity.blocksScreenshots() shouldBe false
            }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun `a stopped screen takes a width change`() {
        userSettings.selectedShortURLProvider = Tly.Default
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.onActivity { it.changeWidth(800) }
            scenario.moveToState(Lifecycle.State.RESUMED)
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.key_pane).isVisible shouldBe false
                activity.blocksScreenshots() shouldBe false
            }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun `the key page beside the list returns after a process death`() {
        ProviderScreenMode.entries.forEach(::restoresKeyPane)
    }

    private fun restoresKeyPane(mode: ProviderScreenMode) {
        val intent = ProviderActivity.intent(ApplicationProvider.getApplicationContext(), mode)
        val saved = Bundle()
        Robolectric.buildActivity(ProviderActivity::class.java, intent).setup().let { killed ->
            idleMainLooper()
            killed.get().rowTitled("t.ly").performClick()
            idleMainLooper()
            killed
                .pause()
                .stop()
                .saveInstanceState(saved)
                .destroy()
        }

        val restored = Robolectric.buildActivity(ProviderActivity::class.java, intent).setup(saved.copyThroughParcel())
        try {
            idleMainLooper()
            val activity = restored.get()
            activity.findViewById<View>(R.id.key_pane).isVisible shouldBe true
            activity.findViewById<View>(R.id.keyEditor).isShown shouldBe true
            activity.blocksScreenshots() shouldBe true
            activity.supportFragmentManager.fragments.count { it is KeyFragment } shouldBe 1
        } finally {
            restored.close()
        }
    }

    /** A new process gets only what the parcel holds. */
    private fun Bundle.copyThroughParcel(): Bundle {
        val parcel = Parcel.obtain()
        parcel.writeBundle(this)
        parcel.setDataPosition(0)
        return checkNotNull(parcel.readBundle(ProviderActivity::class.java.classLoader)).also { parcel.recycle() }
    }

    private fun ProviderActivity.changeWidth(widthDp: Int) {
        val configuration = Configuration(resources.configuration).apply { screenWidthDp = widthDp }
        @Suppress("DEPRECATION")
        resources.updateConfiguration(configuration, resources.displayMetrics)
        onConfigurationChanged(configuration)
    }

    private fun ProviderActivity.rows(): List<View> =
        findViewById<RecyclerView>(R.id.provider_list).children.filter { it.findViewById<View>(R.id.providerTitle) != null }.toList()

    private fun View.providerName(): String = findViewById<TextView>(R.id.providerTitle).text.toString()

    private fun ProviderActivity.rowTitled(title: String): View = rows().first { it.providerName() == title }

    private fun ProviderActivity.screenTitle(): String =
        (findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ToolbarLayout).expandedTitle.toString()

    private fun ProviderActivity.markedProviderTitles(): List<String> =
        rows().filter { it.findViewById<RadioButton>(R.id.providerRadio).isChecked }.map { it.providerName() }
}
