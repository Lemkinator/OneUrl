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
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.oneurl.R
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class HelpActivityTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    @Config(qualifiers = "w360dp-h400dp")
    fun `the last button stays above the navigation bar`() {
        withHelpActivity { activity ->
            activity.showNavigationBar()
            activity.findViewById<NestedScrollView>(R.id.helpContent).run { scrollTo(0, getChildAt(0).height) }
            idleMainLooper()
            activity.findViewById<View>(R.id.contactMeButton).boundsInWindow().bottom shouldBeLessThanOrEqual
                activity.window.decorView.height - NAVIGATION_BAR_HEIGHT
        }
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
            emailIntent.getStringExtra(Intent.EXTRA_TEXT) shouldBe "By far, this is the greatest app I’ve ever used!"
            shadowActivity.nextStartedActivity shouldBe null
        }
    }

    private fun withHelpActivity(block: (HelpActivity) -> Unit) {
        ActivityScenario.launch(HelpActivity::class.java).use { scenario -> scenario.onActivity(block) }
    }
}
