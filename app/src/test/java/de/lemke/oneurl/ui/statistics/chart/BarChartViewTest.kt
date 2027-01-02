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
import android.graphics.Paint
import android.graphics.Rect
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.lemke.oneurl.R
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val WIDTH = 800

private class DrawnText(
    val text: String,
    val left: Float,
    val right: Float,
)

private class Recorder(
    bitmap: Bitmap,
) : Canvas(bitmap) {
    val texts = mutableListOf<DrawnText>()
    val barColors = mutableListOf<Int>()

    override fun drawText(
        text: String,
        x: Float,
        y: Float,
        paint: Paint,
    ) {
        val width = paint.measureText(text)
        val left = if (paint.textAlign == Paint.Align.RIGHT) x - width else x - width / 2
        texts += DrawnText(text, left, left + width)
    }

    override fun drawRoundRect(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        rx: Float,
        ry: Float,
        paint: Paint,
    ) {
        barColors += paint.color
    }
}

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BarChartViewTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun bar(
        count: Int,
        label: String? = null,
        description: String = "",
        isStrong: Boolean = false,
    ) = Bar(count.toLong(), label, isStrong, description)

    private fun week() = BarChart(listOf(2, 4, 0, 1, 1, 1, 1).mapIndexed { day, count -> bar(count, description = "day $day") })

    private fun BarChartView.layOut() {
        measure(MeasureSpec.makeMeasureSpec(WIDTH, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun view(chart: BarChart) =
        BarChartView(context).also {
            it.chart = chart
            it.layOut()
        }

    private fun BarChartView.drawn() = Recorder(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)).also(::draw)

    private fun BarChartView.node(id: Int): AccessibilityNodeInfo? = accessibilityNodeProvider.createAccessibilityNodeInfo(id)

    private fun BarChartView.touch(
        action: Int,
        x: Float,
    ) = dispatchTouchEvent(MotionEvent.obtain(0L, 0L, action, x, height / 2f, 0))

    private fun clicksOf(
        chart: BarChart = week(),
        touch: BarChartView.() -> Unit,
    ): List<Int> {
        val clicks = mutableListOf<Int>()
        val view = view(chart)
        FrameLayout(context).addView(view)
        view.onBarClick = { clicks += it }
        view.touch()
        return clicks
    }

    @Test
    fun `numbers the axis and draws only bars with a count`() {
        val drawn = view(week()).drawn()

        drawn.texts.map { it.text } shouldBe listOf("0", "2", "4")
        drawn.barColors.size shouldBe 6
    }

    @Test
    fun `draws a strong bar in the accent color and the others in the soft one`() {
        val colors = view(BarChart(listOf(bar(1), bar(1, isStrong = true)))).drawn().barColors

        colors shouldBe listOf(context.getColor(R.color.statistics_accent_soft), context.getColor(R.color.primary_color_themed))
    }

    @Test
    fun `asks for no new layout for the data it shows`() {
        val view = view(week())

        view.chart = week()
        view.isLayoutRequested.shouldBeFalse()

        view.chart = BarChart(listOf(bar(1, description = "new")))
        view.isLayoutRequested.shouldBeTrue()
        view.node(0)?.contentDescription.toString() shouldBe "new"
    }

    @Test
    fun `skips labels that would touch the last drawn one at twice the font size`() {
        RuntimeEnvironment.setFontScale(2f)

        val drawn = view(BarChart((1..31).map { bar(1, label = "$it.") })).drawn().texts.filter { it.text.endsWith(".") }

        drawn.first().text shouldBe "1."
        drawn.map { it.text } shouldNotContain "2."
        drawn.zipWithNext().all { (left, right) -> left.right < right.left }.shouldBeTrue()
    }

    @Test
    fun `keeps the first label inside the view`() {
        val bars = List(24) { bar(1, label = if (it == 0) "a long first day" else null) }

        view(BarChart(bars))
            .drawn()
            .texts
            .single { it.text.startsWith("a") }
            .left shouldBe 0f
    }

    @Test
    fun `a tap anywhere in the column of a bar clicks it`() {
        clicksOf {
            touch(MotionEvent.ACTION_DOWN, 1f).shouldBeTrue()
            touch(MotionEvent.ACTION_UP, 2f)
        } shouldBe listOf(0)
    }

    @Test
    fun `a tap beside the bars clicks none`() {
        clicksOf {
            touch(MotionEvent.ACTION_DOWN, WIDTH - 1f)
            touch(MotionEvent.ACTION_UP, WIDTH - 1f)
            touch(MotionEvent.ACTION_DOWN, -1f)
            touch(MotionEvent.ACTION_UP, -1f)
        } shouldBe emptyList()
    }

    @Test
    fun `a second finger neither clicks nor ends the press of the first`() {
        val clicks = mutableListOf<Int>()
        val view = view(week())
        FrameLayout(context).addView(view)
        view.onBarClick = { clicks += it }

        view.touch(MotionEvent.ACTION_DOWN, 1f)
        view.touch(MotionEvent.ACTION_POINTER_DOWN, 1f)
        view.touch(MotionEvent.ACTION_POINTER_UP, 1f)
        clicks shouldBe emptyList()

        view.touch(MotionEvent.ACTION_UP, 1f)
        clicks shouldBe listOf(0)
    }

    @Test
    fun `a press that ends on another bar clicks none, also not with a later key press`() {
        clicksOf {
            touch(MotionEvent.ACTION_DOWN, 1f)
            touch(MotionEvent.ACTION_MOVE, WIDTH / 2f)
            touch(MotionEvent.ACTION_UP, WIDTH / 2f)
            performClick()
        } shouldBe emptyList()
    }

    @Test
    fun `a canceled press clicks none, also not with a later key press`() {
        clicksOf {
            touch(MotionEvent.ACTION_DOWN, 1f)
            touch(MotionEvent.ACTION_CANCEL, 1f)
            performClick()
        } shouldBe emptyList()
    }

    @Test
    fun `gives every bar one TalkBack entry with its description`() {
        val view = view(week())

        (0..6).map { view.node(it)?.contentDescription.toString() } shouldBe (0..6).map { "day $it" }
        view.node(View.NO_ID)?.childCount shouldBe 7
    }

    @Test
    fun `answers a request for a bar that is gone with an empty entry`() {
        val node = checkNotNull(view(week()).node(30))
        val bounds = Rect()
        @Suppress("DEPRECATION")
        node.getBoundsInParent(bounds)

        node.contentDescription.toString() shouldBe ""
        bounds.isEmpty.shouldBeTrue()
    }

    @Test
    fun `focuses the bar under the finger of an explore-by-touch user`() {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
        val view = view(week())
        FrameLayout(context).addView(view)
        val middle = view.height / 2f

        fun focusesBarAt(
            x: Float,
            y: Float,
        ) = view.dispatchGenericMotionEvent(
            MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_HOVER_ENTER, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN },
        )

        focusesBarAt(1f, middle).shouldBeTrue()
        focusesBarAt(-1f, middle).shouldBeFalse()
        focusesBarAt(WIDTH - 1f, middle).shouldBeFalse()
        focusesBarAt(1f, 0f).shouldBeFalse()
        focusesBarAt(1f, view.height - 0.5f).shouldBeFalse()
    }

    @Test
    fun `offers no click on a TalkBack entry`() {
        view(week()).accessibilityNodeProvider.performAction(0, AccessibilityNodeInfo.ACTION_CLICK, null) shouldBe false
    }
}
