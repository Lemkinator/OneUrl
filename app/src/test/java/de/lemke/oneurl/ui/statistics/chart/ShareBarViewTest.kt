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

package de.lemke.oneurl.ui.statistics.chart

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.View.MeasureSpec
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val WIDTH = 100
private const val HEIGHT = 8

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShareBarViewTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun view() =
        ShareBarView(context).also {
            it.measure(MeasureSpec.makeMeasureSpec(WIDTH, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(HEIGHT, MeasureSpec.EXACTLY))
            it.layout(0, 0, WIDTH, HEIGHT)
        }

    private fun view(
        whole: Int,
        vararg shares: Share,
    ) = view().also { it.render(ShareFill(shares.toList(), whole.toLong())) }

    private fun ShareBarView.pixel(x: Int): Int {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        return bitmap.getPixel(x, HEIGHT / 2)
    }

    @Test
    fun `draws nothing before it has a fill`() {
        view().pixel(50) shouldBe Color.TRANSPARENT
    }

    @Test
    fun `draws its share from the start edge over the track`() {
        val view = view(100, Share(25, Color.RED))

        view.pixel(20) shouldBe Color.RED
        val track = view.pixel(30)
        (track == Color.RED || track == Color.TRANSPARENT) shouldBe false
        view.pixel(90) shouldBe track
    }

    @Test
    fun `splits the whole with a gap and leaves out a share of nothing`() {
        val view = view(100, Share(50, Color.RED), Share(0, Color.GREEN), Share(50, Color.BLUE))

        view.pixel(40) shouldBe Color.RED
        view.pixel(49) shouldBe Color.TRANSPARENT
        view.pixel(60) shouldBe Color.BLUE
        view.pixel(95) shouldBe Color.BLUE
    }

    @Test
    fun `keeps a tiny share as long as the bar is high`() {
        view(10_000, Share(1, Color.RED)).pixel(HEIGHT / 2) shouldBe Color.RED
    }

    @Test
    fun `fills from the right edge of a right-to-left layout`() {
        val view = view(100, Share(25, Color.RED))
        view.layoutDirection = View.LAYOUT_DIRECTION_RTL

        view.pixel(90) shouldBe Color.RED
        (view.pixel(10) == Color.RED) shouldBe false
    }

    @Test
    fun `asks for no more than its minimum width where the parent leaves the width open`() {
        val view = ShareBarView(context)
        view.minimumWidth = WIDTH

        view.measure(
            MeasureSpec.makeMeasureSpec(3 * WIDTH, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(HEIGHT, MeasureSpec.EXACTLY),
        )

        view.measuredWidth shouldBe WIDTH
    }
}
