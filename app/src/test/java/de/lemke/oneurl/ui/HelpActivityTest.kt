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
import android.view.View
import androidx.test.core.app.ActivityScenario
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.oneurl.R
import io.kotest.matchers.shouldBe
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class HelpActivityTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    fun `the provider info button opens ProviderActivity in info mode`() {
        withHelpActivity { activity ->
            activity.findViewById<View>(R.id.providerInfoButton).performClick()

            val started = shadowOf(activity).nextStartedActivityForResult
            started.intent.component?.className shouldBe ProviderActivity::class.java.name
            started.intent.getStringExtra(ProviderActivity.KEY_MODE) shouldBe "Info"
            started.options shouldBe null
        }
    }

    @Test
    fun `double tap on the provider info button opens one ProviderActivity`() {
        withHelpActivity { activity ->
            val providerInfoButton = activity.findViewById<View>(R.id.providerInfoButton)

            providerInfoButton.performClick()
            providerInfoButton.performClick()

            val shadowActivity = shadowOf(activity)
            shadowActivity.nextStartedActivity.component?.className shouldBe ProviderActivity::class.java.name
            shadowActivity.nextStartedActivity shouldBe null
        }
    }

    @Test
    fun `a resting page has no enabled back callback`() {
        withHelpActivity { activity ->
            idleMainLooper()
            activity.onBackPressedDispatcher.hasEnabledCallbacks() shouldBe false
        }
    }

    @Test
    fun `double tap on the contact button opens one email draft`() {
        withHelpActivity { activity ->
            val contactMeButton = activity.findViewById<View>(R.id.contactMeButton)

            contactMeButton.performClick()
            contactMeButton.performClick()

            val shadowActivity = shadowOf(activity)
            val emailIntent = shadowActivity.nextStartedActivity
            emailIntent.action shouldBe Intent.ACTION_SENDTO
            emailIntent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList() shouldBe listOf("oneurl@leonard-lemke.com")
            shadowActivity.nextStartedActivity shouldBe null
        }
    }

    @Test
    fun `the help text says where a link goes`() {
        withHelpActivity { activity ->
            activity.getString(R.string.help_text).substringBefore(" For more information") shouldBe
                "OneURL stores your links on your device. To shorten a link, the app sends it to the service you choose, " +
                "to URLhaus for a malware check, and to the website of the link for the page title."
        }
    }

    @Test
    @Config(qualifiers = "de")
    fun `the German help text says where a link goes`() {
        withHelpActivity { activity ->
            activity.getString(R.string.help_text).substringBefore(" Weitere Informationen") shouldBe
                "OneURL speichert Ihre Links auf Ihrem Gerät. Zum Kürzen sendet die App den Link an den gewählten Dienst, " +
                "an URLhaus zur Prüfung auf Schadsoftware und an die Website des Links für den Seitentitel."
        }
    }

    private fun withHelpActivity(block: (HelpActivity) -> Unit) {
        ActivityScenario.launch(HelpActivity::class.java).use { scenario -> scenario.onActivity(block) }
    }
}
