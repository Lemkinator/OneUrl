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

package de.lemke.oneurl

import android.content.Context
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.color.MaterialColors
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import androidx.appcompat.R as appcompatR

@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppColorsTest {
    @get:Rule
    val closeTestResources = HiltTestRule.closeResourcesRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun lightTheme_usesViolet() {
        primaryColor() shouldBe 0xFF6455B5.toInt()
        context.getColor(R.color.primary_color) shouldBe 0xFF6455B5.toInt()
    }

    @Test
    @Config(qualifiers = "+night")
    fun darkTheme_usesLightViolet_andLauncherIconKeepsViolet() {
        primaryColor() shouldBe 0xFFB0A5F0.toInt()
        context.getColor(R.color.primary_color) shouldBe 0xFF6455B5.toInt()
    }

    @Test
    fun splashIcon_hasLauncherIconColor() = assertSplashIconColor()

    @Test
    @Config(qualifiers = "+night")
    fun splashIcon_hasLauncherIconColor_inDarkMode() = assertSplashIconColor()

    @Test
    fun qrCodeIcon_isViolet() = assertQrCodeIconColor()

    @Test
    @Config(qualifiers = "+night")
    fun qrCodeIcon_isViolet_inDarkMode() = assertQrCodeIconColor()

    private fun assertQrCodeIconColor() {
        val icon = checkNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_themed)).toBitmap(width = 240, height = 240)
        icon.getPixel(120, 6) shouldBe 0xFF6455B5.toInt()
    }

    private fun assertSplashIconColor() {
        listOf(R.drawable.ic_splash, R.drawable.ic_splash_animated).forEach { id ->
            val splash = checkNotNull(ContextCompat.getDrawable(context, id)).toBitmap(width = 240, height = 240)
            splash.getPixel(66, 120) shouldBe context.getColor(R.color.primary_color)
        }
    }

    private fun primaryColor() =
        MaterialColors.getColor(
            ContextThemeWrapper(context, context.applicationInfo.theme),
            appcompatR.attr.colorPrimary,
            "The theme has no colorPrimary",
        )
}
