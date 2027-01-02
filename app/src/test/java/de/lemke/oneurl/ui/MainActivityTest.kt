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

import android.app.Application
import android.app.SearchManager
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.Intent.ACTION_PROCESS_TEXT
import android.content.Intent.ACTION_SEND
import android.content.Intent.ACTION_VIEW
import android.content.Intent.EXTRA_PROCESS_TEXT
import android.content.Intent.EXTRA_STREAM
import android.content.Intent.EXTRA_TEXT
import android.content.Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.speech.RecognizerIntent
import android.text.SpannableString
import android.view.Menu
import android.view.View
import android.widget.TextView
import androidx.annotation.IdRes
import androidx.appcompat.view.menu.MenuItemImpl
import androidx.appcompat.widget.Toolbar
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.children
import androidx.core.view.drawToBitmap
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.reflect.DeviceInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.bypassOobe
import de.lemke.commonutils.data.SettingsRepository
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.returnFromLaunchedScreen
import de.lemke.commonutils.shouldBePlainStartTo
import de.lemke.commonutils.shouldBePopOverTo
import de.lemke.commonutils.tapHomeSearchPill
import de.lemke.commonutils.ui.activity.CommonUtilsAboutActivity
import de.lemke.commonutils.ui.activity.CommonUtilsAboutMeActivity
import de.lemke.commonutils.ui.activity.CommonUtilsOOBEActivity
import de.lemke.commonutils.ui.activity.CommonUtilsSettingsActivity
import de.lemke.commonutils.ui.utils.onAppUpdateAvailable
import de.lemke.commonutils.ui.utils.tappedFile
import de.lemke.commonutils.ui.widget.HomeBackgroundView
import de.lemke.oneurl.R
import de.lemke.oneurl.data.URLRepository
import de.lemke.oneurl.di.ClockModule
import dev.oneuiproject.oneui.layout.NavDrawerLayout
import dev.oneuiproject.oneui.navigation.widget.DrawerNavigationView
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.inject.Inject
import leakcanary.AppWatcher
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.fakes.RoboMenu
import org.robolectric.shadows.ShadowActivity.IntentForResult
import androidx.appcompat.R as appcompatR
import dev.oneuiproject.oneui.design.R as designR

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
@UninstallModules(ClockModule::class)
class MainActivityTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @BindValue
    @JvmField
    val clock: Clock = Clock.fixed(Instant.parse("2026-12-30T12:00:00Z"), ZoneOffset.UTC)

    @Inject
    lateinit var settings: SettingsRepository

    @Inject
    lateinit var urlRepository: URLRepository

    @Before
    fun setup() {
        hiltRule.inject()
        settings.bypassOobe()
        if (!AppWatcher.isInstalled) {
            AppWatcher.manualInstall(ApplicationProvider.getApplicationContext<HiltTestApplication>())
        }
    }

    @After
    fun unmockStatics() {
        unmockkStatic(DeviceInfo::class)
        unmockkStatic(Context::onAppUpdateAvailable)
    }

    @Test
    fun `onCreate onboarding required finishes the activity`() {
        settings.lastVersionCode = -1
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.state shouldBe Lifecycle.State.DESTROYED
        }
    }

    @Test
    fun `onSaveInstanceState with initialized binding restores search mode`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.tapHomeSearchPill() }
            idleMainLooper()
            scenario.recreate()
            scenario.onActivity { activity ->
                activity.findViewById<NavDrawerLayout>(R.id.drawerLayout).isSearchMode.shouldBeTrue()
            }
        }
    }

    @Test
    fun `onNewIntent action search sets the query on the active search view`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            activity.tapHomeSearchPill()
            idleMainLooper()
            controller.newIntent(Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, "sometext"))
            idleMainLooper()
            activity.findViewById<android.widget.TextView>(appcompatR.id.search_src_text).text.toString() shouldBe "sometext"
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `onNewIntent non search action does not start search mode`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            controller.newIntent(Intent("some.other.action"))
            idleMainLooper()
            activity.findViewById<NavDrawerLayout>(R.id.drawerLayout).isSearchMode.shouldBeFalse()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `text selected in the list's own search field opens AddURLActivity`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            activity.tapHomeSearchPill()
            idleMainLooper()
            controller
                .pause()
                .newIntent(Intent(ACTION_PROCESS_TEXT).putExtra(EXTRA_PROCESS_TEXT, "https://example.com/searched"))
                .resume()
            idleMainLooper()
            val started = shadowOf(activity).nextStartedActivity
            started?.component?.className shouldBe AddURLActivity::class.java.name
            started.getStringExtra("url") shouldBe "https://example.com/searched"
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `text shared to the open list opens AddURLActivity`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            controller
                .pause()
                .newIntent(Intent(ACTION_SEND).setType("text/plain").putExtra(EXTRA_TEXT, "https://example.com/again"))
                .resume()
            idleMainLooper()
            val started = shadowOf(activity).nextStartedActivity
            started?.component?.className shouldBe AddURLActivity::class.java.name
            started.getStringExtra("url") shouldBe "https://example.com/again"
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a recreated list does not open the shared text a second time`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
                .putExtra(EXTRA_TEXT, "https://example.com/shared")
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent)
        shadowOf(controller.get()).setIsTaskRoot(false)
        controller.setup()
        try {
            idleMainLooper()
            shadowOf(controller.get()).nextStartedActivity.getStringExtra("url") shouldBe "https://example.com/shared"
            controller.recreate()
            idleMainLooper()
            shadowOf(controller.get()).nextStartedActivity shouldBe null
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a list reopened from the recent apps does not open the shared text again`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
                .addFlags(FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
                .putExtra(EXTRA_TEXT, "https://example.com/shared")
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        try {
            idleMainLooper()
            shadowOf(controller.get()).nextStartedActivity shouldBe null
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `styled shared text opens AddURLActivity`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
                .putExtra(EXTRA_TEXT, SpannableString("https://example.com/styled"))
        openInSenderTask(intent) { activity ->
            shadowOf(activity).nextStartedActivity?.getStringExtra("url") shouldBe "https://example.com/styled"
        }
    }

    @Test
    fun `a tapped file opens the settings with that file`() {
        openInSenderTask(tappedFileIntent()) { activity ->
            val started = shadowOf(activity).nextStartedActivity
            started.component?.className shouldBe CommonUtilsSettingsActivity::class.java.name
            started.tappedFile shouldBe Uri.parse(TAPPED_FILE)
        }
    }

    @Test
    fun `a file tapped while the list is open opens the settings with that file`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            controller.pause().newIntent(tappedFileIntent()).resume()
            idleMainLooper()
            val started = shadowOf(activity).nextStartedActivity
            started?.component?.className shouldBe CommonUtilsSettingsActivity::class.java.name
            started.tappedFile shouldBe Uri.parse(TAPPED_FILE)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a recreated list does not open the tapped file a second time`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, tappedFileIntent())
        shadowOf(controller.get()).setIsTaskRoot(false)
        controller.setup()
        try {
            idleMainLooper()
            shadowOf(controller.get()).nextStartedActivity.component?.className shouldBe CommonUtilsSettingsActivity::class.java.name
            controller.recreate()
            idleMainLooper()
            shadowOf(controller.get()).nextStartedActivity shouldBe null
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a list reopened from the recent apps does not open the tapped file again`() {
        val intent = tappedFileIntent().addFlags(FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        try {
            idleMainLooper()
            shadowOf(controller.get()).nextStartedActivity shouldBe null
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a link shared with the first start opens once after the onboarding`() {
        settings.lastVersionCode = -1
        val shared =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
                .putExtra(EXTRA_TEXT, "https://example.com/first")
        val first = Robolectric.buildActivity(MainActivity::class.java, shared).create()
        shadowOf(first.get()).nextStartedActivity.component?.className shouldBe CommonUtilsOOBEActivity::class.java.name
        first.destroy()
        settings.bypassOobe()
        val plainStart = Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)

        openInSenderTask(plainStart) { activity ->
            val started = shadowOf(activity).nextStartedActivity
            started.component?.className shouldBe AddURLActivity::class.java.name
            started.getStringExtra("url") shouldBe "https://example.com/first"
            shadowOf(activity).nextStartedActivity shouldBe null
        }
        openInSenderTask(plainStart) { activity -> shadowOf(activity).nextStartedActivity shouldBe null }
    }

    @Test
    fun `a plain start during the onboarding keeps the link shared before`() {
        settings.lastVersionCode = -1
        val context = ApplicationProvider.getApplicationContext<Application>()
        val plainStart = Intent(context, MainActivity::class.java)
        val shared = Intent(plainStart).setAction(ACTION_SEND).setType("text/plain").putExtra(EXTRA_TEXT, "https://example.com/first")
        listOf(shared, plainStart).forEach { start ->
            Robolectric.buildActivity(MainActivity::class.java, start).create().destroy()
            shadowOf(context).clearNextStartedActivities()
        }
        settings.bypassOobe()

        openInSenderTask(plainStart) { activity ->
            shadowOf(activity).nextStartedActivity?.getStringExtra("url") shouldBe "https://example.com/first"
        }
    }

    @Test
    fun `a tapped file waits for the onboarding`() {
        settings.lastVersionCode = -1
        val controller = Robolectric.buildActivity(MainActivity::class.java, tappedFileIntent()).create()
        try {
            val started = shadowOf(controller.get()).nextStartedActivity
            started.component?.className shouldBe CommonUtilsOOBEActivity::class.java.name
            started.tappedFile shouldBe Uri.parse(TAPPED_FILE)
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `a tapped file on a One UI tablet opens the settings as a pop-over`() {
        mockkStatic(DeviceInfo::class)
        every { DeviceInfo.isOneUI() } returns true
        openInSenderTask(tappedFileIntent()) { activity ->
            shadowOf(activity).nextStartedActivityForResult.shouldBePopOver(CommonUtilsSettingsActivity::class.java)
        }
    }

    @Test
    fun `a shared file opens the settings with that file`() {
        openInSenderTask(sharedFileIntent()) { activity ->
            val started = shadowOf(activity).nextStartedActivity
            started.component?.className shouldBe CommonUtilsSettingsActivity::class.java.name
            started.tappedFile shouldBe Uri.parse(TAPPED_FILE)
            shadowOf(activity).nextStartedActivity shouldBe null
        }
    }

    @Test
    fun `a file shared to the open list opens the settings with that file`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            controller.pause().newIntent(sharedFileIntent()).resume()
            idleMainLooper()
            val started = shadowOf(activity).nextStartedActivity
            started?.component?.className shouldBe CommonUtilsSettingsActivity::class.java.name
            started.tappedFile shouldBe Uri.parse(TAPPED_FILE)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a recreated list does not open the shared file a second time`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, sharedFileIntent())
        shadowOf(controller.get()).setIsTaskRoot(false)
        controller.setup()
        try {
            idleMainLooper()
            shadowOf(controller.get()).nextStartedActivity.component?.className shouldBe CommonUtilsSettingsActivity::class.java.name
            controller.recreate()
            idleMainLooper()
            shadowOf(controller.get()).nextStartedActivity shouldBe null
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a shared file waits for the onboarding`() {
        settings.lastVersionCode = -1
        val controller = Robolectric.buildActivity(MainActivity::class.java, sharedFileIntent()).create()
        try {
            val started = shadowOf(controller.get()).nextStartedActivity
            started.component?.className shouldBe CommonUtilsOOBEActivity::class.java.name
            started.tappedFile shouldBe Uri.parse(TAPPED_FILE)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a shared link with a preview picture opens only AddURLActivity`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
                .putExtra(EXTRA_TEXT, "https://example.com/shared")
        intent.clipData = ClipData.newRawUri(null, Uri.parse(TAPPED_FILE))
        openInSenderTask(intent) { activity ->
            val started = shadowOf(activity).nextStartedActivity
            started.component?.className shouldBe AddURLActivity::class.java.name
            started.getStringExtra("url") shouldBe "https://example.com/shared"
            shadowOf(activity).nextStartedActivity shouldBe null
        }
    }

    @Test
    fun `a shared text file without text starts nothing`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
                .putExtra(EXTRA_STREAM, Uri.parse(TAPPED_FILE))
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> shadowOf(activity).nextStartedActivity shouldBe null }
        }
    }

    /** Opens the list above a screen of another app, as a tap or a selected text does. */
    private fun openInSenderTask(
        intent: Intent,
        block: (MainActivity) -> Unit,
    ) {
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent)
        shadowOf(controller.get()).setIsTaskRoot(false)
        controller.setup()
        try {
            idleMainLooper()
            controller.get().isFinishing.shouldBeFalse()
            block(controller.get())
        } finally {
            controller.destroy()
        }
    }

    private fun sharedFileIntent() =
        Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .setAction(ACTION_SEND)
            .setType("application/octet-stream")
            .putExtra(EXTRA_STREAM, Uri.parse(TAPPED_FILE))

    private fun tappedFileIntent() =
        Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
            .setAction(ACTION_VIEW)
            .setDataAndType(Uri.parse(TAPPED_FILE), "application/octet-stream")

    @Test
    fun `onPrepareOptionsMenu shows only-show-favorites item while filter is off`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val menu = activity.mainToolbarMenu()
                menu.findItem(R.id.menu_item_show_all).isVisible.shouldBeFalse()
                menu.findItem(R.id.menu_item_only_show_favorites).isVisible.shouldBeTrue()
            }
        }
    }

    @Test
    fun `onPrepareOptionsMenu with a null menu returns early without crashing`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> activity.onPrepareOptionsMenu(null).shouldBeTrue() }
        }
    }

    @Test
    fun `onPrepareOptionsMenu with a menu missing the filter items does not crash`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.onPrepareOptionsMenu(RoboMenu(activity)).shouldBeTrue()
            }
        }
    }

    @Test
    fun `onOptionsItemSelected toggles filterFavorite and flips the menu visibility both ways`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> activity.onOptionsItemSelected(menuItem(R.id.menu_item_only_show_favorites)).shouldBeTrue() }
            idleMainLooper()
            scenario.onActivity { activity ->
                val menu = activity.mainToolbarMenu()
                menu.findItem(R.id.menu_item_show_all).isVisible.shouldBeTrue()
                menu.findItem(R.id.menu_item_only_show_favorites).isVisible.shouldBeFalse()
            }
            scenario.onActivity { activity -> activity.onOptionsItemSelected(menuItem(R.id.menu_item_show_all)).shouldBeTrue() }
            idleMainLooper()
            scenario.onActivity { activity ->
                val menu = activity.mainToolbarMenu()
                menu.findItem(R.id.menu_item_show_all).isVisible.shouldBeFalse()
                menu.findItem(R.id.menu_item_only_show_favorites).isVisible.shouldBeTrue()
            }
        }
    }

    @Test
    fun `onOptionsItemSelected unknown item delegates to super and returns false`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.onOptionsItemSelected(menuItem(Menu.NONE)).shouldBeFalse()
            }
        }
    }

    @Test
    fun `checkIntent action send with text opens AddURLActivity with the shared text`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
                .putExtra(EXTRA_TEXT, "https://example.com/shared")
        openInSenderTask(intent) { activity ->
            val started = shadowOf(activity).nextStartedActivity
            started.component?.className shouldBe AddURLActivity::class.java.name
            started.getStringExtra("url") shouldBe "https://example.com/shared"
        }
    }

    @Test
    fun `checkIntent action send with blank text does nothing`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
                .putExtra(EXTRA_TEXT, "   ")
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> shadowOf(activity).nextStartedActivity shouldBe null }
        }
    }

    @Test
    fun `checkIntent action process text with text opens AddURLActivity with the selected text`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_PROCESS_TEXT)
                .putExtra(EXTRA_PROCESS_TEXT, "https://example.com/selected")
        openInSenderTask(intent) { activity ->
            val started = shadowOf(activity).nextStartedActivity
            started.component?.className shouldBe AddURLActivity::class.java.name
            started.getStringExtra("url") shouldBe "https://example.com/selected"
        }
    }

    @Test
    fun `checkIntent action process text with blank text does nothing`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_PROCESS_TEXT)
                .putExtra(EXTRA_PROCESS_TEXT, "   ")
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> shadowOf(activity).nextStartedActivity shouldBe null }
        }
    }

    @Test
    fun `checkIntent action send with a non text-plain type does nothing`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("image/png")
                .putExtra(EXTRA_TEXT, "https://example.com/wrong-type")
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> shadowOf(activity).nextStartedActivity shouldBe null }
        }
    }

    @Test
    fun `checkIntent action send without extra text does nothing`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_SEND)
                .setType("text/plain")
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> shadowOf(activity).nextStartedActivity shouldBe null }
        }
    }

    @Test
    fun `checkIntent action process text without extra does nothing`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), MainActivity::class.java)
                .setAction(ACTION_PROCESS_TEXT)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity -> shadowOf(activity).nextStartedActivity shouldBe null }
        }
    }

    @Test
    fun `startSearch onStart hides the fab and pre-fills the query from settings`() {
        settings.search = "prefill"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.tapHomeSearchPill()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.addFab).isVisible.shouldBeFalse()
                activity.searchView().query.toString() shouldBe "prefill"
            }
        }
    }

    @Test
    fun `startSearch onQuery non-submit updates settings and view model search`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.tapHomeSearchPill() }
            idleMainLooper()
            scenario.onActivity { activity -> activity.searchView().setQuery("abc", false) }
            idleMainLooper()
            settings.search shouldBe "abc"
        }
    }

    @Test
    fun `startSearch onQuery submit updates settings and view model search`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.tapHomeSearchPill() }
            idleMainLooper()
            scenario.onActivity { activity -> activity.searchView().setQuery("xyz", true) }
            idleMainLooper()
            settings.search shouldBe "xyz"
        }
    }

    @Test
    fun `startSearch onEnd without action mode shows the fab again`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.tapHomeSearchPill() }
            idleMainLooper()
            scenario.onActivity { activity -> activity.findViewById<NavDrawerLayout>(R.id.drawerLayout).endSearchMode() }
            idleMainLooper()
            scenario.onActivity { activity -> activity.findViewById<View>(R.id.addFab).isVisible.shouldBeTrue() }
        }
    }

    @Test
    fun `a search intent ends a selection and shows the fab after the search`() {
        urlRepository.seedUrl("https://da.gd/searchend1")
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val drawerLayout = activity.findViewById<NavDrawerLayout>(R.id.drawerLayout)
            idleMainLooper()
            activity.longClickFirstItem()
            idleMainLooper()
            drawerLayout.isActionMode.shouldBeTrue()
            controller.newIntent(Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, "da.gd"))
            idleMainLooper()
            "search=${drawerLayout.isSearchMode} action=${drawerLayout.isActionMode}" shouldBe "search=true action=false"
            activity.findViewById<View>(R.id.addFab).isVisible.shouldBeFalse()
            drawerLayout.endSearchMode()
            idleMainLooper()
            activity.findViewById<View>(R.id.addFab).isVisible.shouldBeTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a search intent outside the search opens it with the query`() {
        settings.search = "old"
        openWithSearchIntent(Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, "sometext")) shouldBe "sometext"
        settings.search shouldBe "sometext"
    }

    @Test
    fun `a search intent without a query opens the search with the last query`() {
        settings.search = "old"
        openWithSearchIntent(Intent(Intent.ACTION_SEARCH)) shouldBe "old"
    }

    private fun openWithSearchIntent(intent: Intent): String {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        return try {
            idleMainLooper()
            controller.newIntent(intent)
            idleMainLooper()
            controller
                .get()
                .findViewById<NavDrawerLayout>(R.id.drawerLayout)
                .isSearchMode
                .shouldBeTrue()
            controller
                .get()
                .searchView()
                .query
                .toString()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `the moving light fills the page behind the list and follows the injected clock`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val light = activity.findViewById<HomeBackgroundView>(R.id.homeBackground)
                light.clock shouldBe clock
                light.isImportantForAccessibility.shouldBeFalse()
                light.height shouldBe activity.findViewById<View>(R.id.drawerLayout).height
            }
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the page draws the light beside the rows and the card over it`() {
        urlRepository.seedUrl("https://da.gd/light1")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.homeBackground).foreground = Color.RED.toDrawable()
                val row = activity.firstItemView().boundsInWindow()
                val page = activity.findViewById<View>(R.id.drawerLayout).drawToBitmap()
                page.getPixel(1, row.centerY()) shouldBe Color.RED
                page.getPixel(row.left, row.centerY()) shouldBe 0xFFFCFCFF.toInt()
                page.getPixel(row.centerX(), row.bottom + 2) shouldBe Color.RED
            }
        }
    }

    @Test
    fun `the search pill shows its hint at the start`() = assertPillHint("Search links")

    @Test
    @Config(qualifiers = "+de")
    fun `the search pill shows its German hint at the start`() = assertPillHint("Links suchen")

    private fun assertPillHint(hint: String) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.searchPill().isShown.shouldBeTrue()
                activity.findViewById<TextView>(designR.id.oui_des_search_src_text).text.toString() shouldBe hint
            }
        }
    }

    @Test
    fun `back ends the search at once and keeps the query`() {
        settings.search = "no such link"
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.tapHomeSearchPill() }
            idleMainLooper()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<NavDrawerLayout>(R.id.drawerLayout).isSearchMode.shouldBeFalse()
                activity.searchPill().isShown.shouldBeTrue()
                settings.search shouldBe "no such link"
            }
        }
    }

    @Test
    fun `the search pill has no voice button without a speech app`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.findViewById<View>(designR.id.oui_des_search_voice_btn).isVisible.shouldBeFalse() }
        }
    }

    @Test
    fun `the search pill has a voice button with a speech app`() {
        val recognizer = ComponentName("com.speech", "com.speech.Recognizer")
        shadowOf(ApplicationProvider.getApplicationContext<HiltTestApplication>().packageManager).run {
            addActivityIfNotPresent(recognizer)
            addIntentFilterForActivity(
                recognizer,
                IntentFilter(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { addCategory(Intent.CATEGORY_DEFAULT) },
            )
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.findViewById<View>(designR.id.oui_des_search_voice_btn).isShown.shouldBeTrue() }
        }
    }

    @Test
    @Config(qualifiers = "w359dp-h640dp")
    fun `the add button sits above the pill on a narrow page`() =
        withAddButtonAndPill { button, pill ->
            button.bottom shouldBeLessThanOrEqual pill.top
            button.left shouldBeGreaterThan pill.centerX()
        }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun `the add button sits right of the pill and level with it on a common phone`() =
        withAddButtonAndPill { button, pill ->
            button.left shouldBeGreaterThan pill.right
            button.centerY() shouldBe pill.centerY()
        }

    @Test
    @Config(qualifiers = "w960dp-h600dp-land")
    fun `the add button sits right of the pill in landscape`() =
        withAddButtonAndPill { button, pill ->
            button.left shouldBeGreaterThan pill.right
            button.centerY() shouldBe pill.centerY()
        }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w411dp-h891dp")
    fun `the add button sits left of the pill in a right-to-left language`() =
        withAddButtonAndPill { button, pill ->
            button.right shouldBeLessThan pill.left
            button.left shouldBeGreaterThan 0
        }

    private fun withAddButtonAndPill(check: (button: Rect, pill: Rect) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                check(activity.findViewById<View>(R.id.addFab).boundsInWindow(), activity.searchPill().boundsInWindow())
            }
        }
    }

    @Test
    fun `phone menu has the favorites item and six entries in order`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.menuTitles() shouldBe
                    listOf(
                        "Only show favorites",
                        "Generate QR code",
                        "Provider info",
                        "Help",
                        "About OneURL",
                        "About me",
                        "Settings",
                    )
            }
        }
    }

    @Test
    @Config(qualifiers = "+de")
    fun `phone menu has German titles`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.menuTitles() shouldBe
                    listOf(
                        "Nur Favoriten anzeigen",
                        "QR-Code generieren",
                        "Anbieter-Info",
                        "Hilfe",
                        "Über OneURL",
                        "Über mich",
                        "Einstellungen",
                    )
            }
        }
    }

    @Test
    @Config(qualifiers = "sw599dp")
    fun `the drawer is locked below 600dp`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val drawerLayout = activity.findViewById<NavDrawerLayout>(R.id.drawerLayout)
                drawerLayout.isDrawerLocked().shouldBeTrue()
                drawerLayout.showNavigationButton.shouldBeFalse()
            }
        }
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `a tablet has the drawer and keeps only the favorites item in the menu`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<NavDrawerLayout>(R.id.drawerLayout).isDrawerLocked().shouldBeFalse()
                activity.menuTitles() shouldBe listOf("Only show favorites")
                activity.mainToolbarMenu().findItem(R.id.leaks_dest) shouldBe null
                activity.onOptionsItemSelected(menuItem(R.id.menu_item_only_show_favorites))
            }
            idleMainLooper()
            scenario.onActivity { activity -> activity.menuTitles() shouldBe listOf("Show all") }
        }
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `the tablet drawer starts closed with the settings on top`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<NavDrawerLayout>(R.id.drawerLayout).isOpen.shouldBeFalse()
                val rowTops =
                    listOf(
                        R.id.settings_dest,
                        R.id.qr_code_dest,
                        R.id.provider_dest,
                        R.id.help_dest,
                        R.id.about_app_dest,
                        R.id.about_me_dest,
                    ).map { activity.findViewById<View>(it).boundsInWindow().top }
                rowTops shouldBe rowTops.sorted()
                rowTops.distinct().size shouldBe 6
            }
        }
    }

    @Test
    fun `the about entry of the phone menu has a badge when an update is available`() {
        mockkStatic(Context::onAppUpdateAvailable)
        every { any<Context>().onAppUpdateAvailable(any()) } answers { secondArg<() -> Unit>()() }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                navigationEntry(activity, R.id.about_app_dest).badgeText shouldBe ""
                navigationEntry(activity, R.id.settings_dest).badgeText shouldBe null
            }
        }
    }

    @Test
    fun `navigation item qr_code_dest opens GenerateQRCodeActivity`() =
        assertNavItemStarts(R.id.qr_code_dest, GenerateQRCodeActivity::class.java.name)

    @Test
    fun `navigation item provider_dest opens ProviderActivity in info mode`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                navigationEntry(activity, R.id.provider_dest).invoke()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                val started = shadowOf(activity).nextStartedActivityForResult
                started.intent.component?.className shouldBe ProviderActivity::class.java.name
                started.intent.getStringExtra(ProviderActivity.KEY_MODE) shouldBe "Info"
                started.options shouldBe null
            }
        }
    }

    @Test
    fun `navigation item help_dest opens HelpActivity`() = assertNavItemStarts(R.id.help_dest, HelpActivity::class.java.name)

    @Test
    fun `navigation item about_app_dest opens CommonUtilsAboutActivity`() =
        assertNavItemStarts(R.id.about_app_dest, CommonUtilsAboutActivity::class.java.name)

    @Test
    fun `navigation item about_me_dest opens CommonUtilsAboutMeActivity`() =
        assertNavItemStarts(R.id.about_me_dest, CommonUtilsAboutMeActivity::class.java.name)

    @Test
    fun `navigation item settings_dest opens CommonUtilsSettingsActivity`() =
        assertNavItemStarts(R.id.settings_dest, CommonUtilsSettingsActivity::class.java.name)

    private fun navigateTo(
        @IdRes navItemId: Int,
        isOneUi: Boolean,
        taps: Int = 1,
    ): List<IntentForResult> {
        mockkStatic(DeviceInfo::class)
        every { DeviceInfo.isOneUI() } returns isOneUi
        val started = mutableListOf<IntentForResult>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val item = navigationEntry(activity, navItemId)
                repeat(taps) { item.invoke() }
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                generateSequence { shadowOf(activity).nextStartedActivityForResult }.forEach(started::add)
            }
        }
        return started
    }

    private fun IntentForResult.shouldBePopOver(cls: Class<*>) = intent.shouldBePopOverTo(cls, options)

    private fun IntentForResult.shouldBePlainStart(cls: Class<*>) = intent.shouldBePlainStartTo(cls, options)

    @Test
    @Config(qualifiers = "sw600dp")
    fun `help_dest on a One UI tablet opens as a pop-over`() {
        navigateTo(R.id.help_dest, isOneUi = true).single().shouldBePopOver(HelpActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `about_app_dest on a One UI tablet opens as a pop-over`() {
        navigateTo(R.id.about_app_dest, isOneUi = true).single().shouldBePopOver(CommonUtilsAboutActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `about_me_dest on a One UI tablet opens as a pop-over`() {
        navigateTo(R.id.about_me_dest, isOneUi = true).single().shouldBePopOver(CommonUtilsAboutMeActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `settings_dest on a One UI tablet opens as a pop-over`() {
        navigateTo(R.id.settings_dest, isOneUi = true).single().shouldBePopOver(CommonUtilsSettingsActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw599dp")
    fun `help_dest on a One UI phone opens plainly`() {
        navigateTo(R.id.help_dest, isOneUi = true).single().shouldBePlainStart(HelpActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw599dp")
    fun `about_app_dest on a One UI phone opens plainly`() {
        navigateTo(R.id.about_app_dest, isOneUi = true)
            .single()
            .shouldBePlainStart(CommonUtilsAboutActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw599dp")
    fun `about_me_dest on a One UI phone opens plainly`() {
        navigateTo(R.id.about_me_dest, isOneUi = true)
            .single()
            .shouldBePlainStart(CommonUtilsAboutMeActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw599dp")
    fun `settings_dest on a One UI phone opens plainly`() {
        navigateTo(R.id.settings_dest, isOneUi = true)
            .single()
            .shouldBePlainStart(CommonUtilsSettingsActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `help_dest on a non-One UI tablet opens plainly`() {
        navigateTo(R.id.help_dest, isOneUi = false).single().shouldBePlainStart(HelpActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `about_app_dest on a non-One UI tablet opens plainly`() {
        navigateTo(R.id.about_app_dest, isOneUi = false)
            .single()
            .shouldBePlainStart(CommonUtilsAboutActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `about_me_dest on a non-One UI tablet opens plainly`() {
        navigateTo(R.id.about_me_dest, isOneUi = false)
            .single()
            .shouldBePlainStart(CommonUtilsAboutMeActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `settings_dest on a non-One UI tablet opens plainly`() {
        navigateTo(R.id.settings_dest, isOneUi = false)
            .single()
            .shouldBePlainStart(CommonUtilsSettingsActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `qr_code_dest on a One UI tablet is not a pop-over`() {
        navigateTo(R.id.qr_code_dest, isOneUi = true).single().shouldBePlainStart(GenerateQRCodeActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `provider_dest on a One UI tablet is not a pop-over`() {
        navigateTo(R.id.provider_dest, isOneUi = true).single().shouldBePlainStart(ProviderActivity::class.java)
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `double tap on settings_dest on a One UI tablet pops over once`() {
        navigateTo(R.id.settings_dest, isOneUi = true, taps = 2)
            .single()
            .shouldBePopOver(CommonUtilsSettingsActivity::class.java)
    }

    @Test
    fun `navigation item leaks_dest opens leak canary`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                navigationEntry(activity, R.id.leaks_dest).invoke()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                shadowOf(activity)
                    .nextStartedActivity
                    ?.component
                    ?.className
                    ?.contains("leakcanary", ignoreCase = true)
                    .shouldBeTrue()
            }
        }
    }

    @Test
    fun `navigation item unmapped id is not handled and starts nothing`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.onNavigationItemSelected(menuItem(UNMAPPED_NAV_ITEM_ID)) shouldBe false
            }
            idleMainLooper()
            scenario.onActivity { activity -> shadowOf(activity).nextStartedActivity shouldBe null }
        }
    }

    @Test
    fun `double tap on a navigation item opens its screen once`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val item = navigationEntry(activity, R.id.help_dest)
                item.invoke()
                item.invoke()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                val shadowActivity = shadowOf(activity)
                shadowActivity.nextStartedActivity.component?.className shouldBe HelpActivity::class.java.name
                shadowActivity.nextStartedActivity shouldBe null
            }
        }
    }

    @Test
    @Config(qualifiers = "sw600dp")
    fun `a pop-over navigation item opens its screen again after the user returns`() {
        mockkStatic(DeviceInfo::class)
        every { DeviceInfo.isOneUI() } returns true
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                navigationEntry(activity, R.id.settings_dest).invoke()
            }
            scenario.returnFromLaunchedScreen()
            scenario.onActivity { activity ->
                navigationEntry(activity, R.id.settings_dest).invoke()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                val started = generateSequence { shadowOf(activity).nextStartedActivityForResult }.toList()
                started.size shouldBe 2
                started.forEach { it.shouldBePopOver(CommonUtilsSettingsActivity::class.java) }
            }
        }
    }

    @Test
    fun `a navigation item opens its screen again after the user returns`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                navigationEntry(activity, R.id.help_dest).invoke()
            }
            scenario.returnFromLaunchedScreen()
            scenario.onActivity { activity ->
                navigationEntry(activity, R.id.help_dest).invoke()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                val shadowActivity = shadowOf(activity)
                shadowActivity.nextStartedActivity.component?.className shouldBe HelpActivity::class.java.name
                shadowActivity.nextStartedActivity.component?.className shouldBe HelpActivity::class.java.name
            }
        }
    }

    @Test
    fun `double tap on the add fab opens one AddURLActivity`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                val addFab = activity.findViewById<View>(R.id.addFab)
                addFab.performClick()
                addFab.performClick()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                val shadowActivity = shadowOf(activity)
                shadowActivity.nextStartedActivity.component?.className shouldBe AddURLActivity::class.java.name
                shadowActivity.nextStartedActivity shouldBe null
            }
        }
    }

    private fun assertNavItemStarts(
        @IdRes navItemId: Int,
        expectedClassName: String,
    ) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                navigationEntry(activity, navItemId).invoke()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                shadowOf(activity).nextStartedActivity?.component?.className shouldBe expectedClassName
            }
        }
    }

    // NavDrawerLayout wires setSupportActionBar to its own internal Toolbar rather than the
    // window's native action bar, so shadowOf(activity).optionsMenu (which shadows the framework
    // panel-menu path) never populates - read the real Toolbar's own Menu instead.
    private fun MainActivity.mainToolbarMenu(): Menu = findViewById<Toolbar>(designR.id.toolbarlayout_main_toolbar).menu

    /** The entry of the three-dot menu on phones, the drawer row on tablets. */
    private fun navigationEntry(
        activity: MainActivity,
        @IdRes itemId: Int,
    ): MenuItemImpl =
        (
            activity.mainToolbarMenu().findItem(itemId)
                ?: activity.findViewById<DrawerNavigationView>(R.id.navigationView).findMenuItem(itemId)
        )
            as MenuItemImpl

    private fun MainActivity.menuTitles(): List<String> =
        mainToolbarMenu()
            .children
            .filter { it.isVisible && it.itemId != R.id.leaks_dest }
            .map { it.title.toString() }
            .toList()

    private companion object {
        const val UNMAPPED_NAV_ITEM_ID = 987654321
        const val TAPPED_FILE = "content://files/document/42"
    }
}
