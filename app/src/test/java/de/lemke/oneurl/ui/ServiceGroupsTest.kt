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
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.ui.activity.CommonUtilsSettingsActivity
import de.lemke.commonutils.ui.utils.setupCommonUtilsSettingsActivity
import de.lemke.oneurl.R
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.settingsPreferences
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainInOrder
import io.kotest.matchers.shouldBe
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the three ways to an API key show while no key is stored. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "w360dp-h1600dp")
class ServiceGroupsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var userSettings: UserSettings

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    fun `the provider page shows both groups with their tags`() {
        launchProviderActivity(ProviderScreenMode.Select).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<RecyclerView>(R.id.provider_list).texts() shouldContainInOrder
                    listOf(
                        "Ready to use",
                        "da.gd",
                        "Preview page",
                        "Own alias",
                        "Statistics",
                        "With your own key",
                        "t.ly",
                        "Key missing",
                        "t.ly (ibit.ly)",
                        "Key missing",
                    )
            }
        }
    }

    @Test
    fun `the add page offers the setup for a selected service without a key`() {
        userSettings.selectedShortURLProvider = Tly.Default
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.contentTexts() shouldContainInOrder listOf("t.ly", "T.LY needs a key", "Set up") }
        }
    }

    @Test
    fun `the settings name the services with a key`() {
        setupCommonUtilsSettingsActivity(settingsPreferences)
        ActivityScenario.launch(CommonUtilsSettingsActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.contentTexts() shouldContain "API key"
                activity.contentTexts() shouldContain "T.LY"
            }
        }
    }

    @Test
    fun `the settings entry opens the key page`() {
        setupCommonUtilsSettingsActivity(settingsPreferences)
        ActivityScenario.launch(CommonUtilsSettingsActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity
                    .findViewById<ViewGroup>(android.R.id.content)
                    .descendants
                    .first { it is TextView && it.text.toString() == "API key" }
                    .let { title -> generateSequence(title) { it.parent as? View }.first { it.isClickable } }
                    .performClick()
                idleMainLooper()

                val started = shadowOf(activity).nextStartedActivity
                started.component?.className shouldBe KeyActivity::class.java.name
                started.getStringExtra("keyService") shouldBe "Tly"
            }
        }
    }

    private fun AppCompatActivity.contentTexts(): List<String> = findViewById<ViewGroup>(android.R.id.content).texts()

    private fun View.texts(): List<String> =
        when {
            !isVisible -> emptyList()
            this is TextView -> listOf(text.toString())
            this is ViewGroup -> children.flatMap { it.texts() }.toList()
            else -> emptyList()
        }
}
