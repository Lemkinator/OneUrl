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

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import de.lemke.oneurl.R
import java.text.NumberFormat
import kotlin.math.roundToInt
import de.lemke.commonutils.android.R as commonutilsAndroidR
import dev.oneuiproject.oneui.design.R as designR

private const val PLOT_HEIGHT_DP = 100f
private const val TEXT_SP = 11f
private const val LINE_DP = 1f
private const val MIN_AXIS_DP = 24f
private const val AXIS_GAP_DP = 4f
private const val LABEL_GAP_DP = 6f
private const val HALF = 0.5f

/** Bars over a base line, with an axis at the end side. TalkBack reads each bar as one entry. */
class BarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private class ChartText(
        val text: String,
        val x: Float,
        val baseline: Float,
        val paint: Paint,
    )

    private val density = resources.displayMetrics.density
    private val strongPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.primary_color_themed) }
    private val softPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.statistics_accent_soft) }
    private val linePaint =
        Paint().apply {
            color = context.getColor(designR.color.oui_des_list_divider_color)
            strokeWidth = LINE_DP * density
        }
    private val labelPaint = textPaint(Paint.Align.CENTER)
    private val axisPaint = textPaint(Paint.Align.RIGHT)

    private var plotEnd = 0f
    private var blocks: List<BarBlock> = emptyList()
    private var gridLines: List<GridLine> = emptyList()
    private var texts: List<ChartText> = emptyList()
    private var areas: List<ChartArea> = emptyList()
    private var touchedBar = -1
    private val accessibilityHelper = ChartAccessibilityHelper(this) { areas }

    /** Gets the index of a tapped bar. Any point of its column counts, so a low bar is as easy to hit as a high one. */
    var onBarClick: (Int) -> Unit = {}

    var chart: BarChart = BarChart(emptyList())
        set(value) {
            if (value == field) return
            field = value
            rebuild()
            requestLayout()
            invalidate()
            accessibilityHelper.invalidateRoot()
        }

    init {
        ViewCompat.setAccessibilityDelegate(this, accessibilityHelper)
        isFocusable = true
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val height = (topSpace() + PLOT_HEIGHT_DP * density + labelSpace()).roundToInt()
        setMeasuredDimension(resolveSize(suggestedMinimumWidth, widthMeasureSpec), resolveSize(height, heightMeasureSpec))
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        rebuild()
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        accessibilityHelper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchedBar = barAt(event.x)
            }

            MotionEvent.ACTION_UP -> {
                if (touchedBar >= 0 && touchedBar == barAt(event.x)) performClick() else touchedBar = -1
            }

            MotionEvent.ACTION_CANCEL -> {
                touchedBar = -1
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (touchedBar >= 0) onBarClick(touchedBar)
        touchedBar = -1
        return true
    }

    override fun onDraw(canvas: Canvas) {
        for (index in gridLines.indices) canvas.drawLine(0f, gridLines[index].y, plotEnd, gridLines[index].y, linePaint)
        for (index in blocks.indices) {
            val block = blocks[index]
            val paint = if (block.isStrong) strongPaint else softPaint
            canvas.drawRoundRect(block.box.left, block.box.top, block.box.right, block.box.bottom, block.radius, block.radius, paint)
        }
        for (index in texts.indices) canvas.drawText(texts[index].text, texts[index].x, texts[index].baseline, texts[index].paint)
    }

    private fun barAt(x: Float): Int = areas.indexOfFirst { x >= it.box.left && x < it.box.right }

    private fun textPaint(align: Paint.Align) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(commonutilsAndroidR.color.commonutils_secondary_text_icon_color)
            textAlign = align
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, TEXT_SP, resources.displayMetrics)
            fontFeatureSettings = "tnum"
        }

    private fun topSpace(): Float = axisPaint.fontSpacing * HALF

    private fun labelSpace(): Float = labelPaint.fontSpacing + LABEL_GAP_DP * density

    private fun rebuild() {
        val format = NumberFormat.getIntegerInstance()
        val widest = axisPaint.measureText(format.format(2 * axisStep(chart.highest)))
        plotEnd = width - maxOf(MIN_AXIS_DP * density, widest + AXIS_GAP_DP * density)
        val plot = Box(0f, topSpace(), plotEnd, height - labelSpace())
        val geometry = BarChartGeometry(plot, density, chart)
        areas = chart.bars.zip(geometry.slots) { bar, slot -> ChartArea(slot, bar.description) }
        blocks = geometry.blocks
        gridLines = geometry.gridLines
        val centered = (axisPaint.ascent() + axisPaint.descent()) * HALF
        val axisTexts = gridLines.map { ChartText(format.format(it.value), width.toFloat(), it.y - centered, axisPaint) }
        texts = axisTexts + labelTextsOf(geometry, plot.bottom)
    }

    /** The labels that fit: one that would touch the last one kept is left out. */
    private fun labelTextsOf(
        geometry: BarChartGeometry,
        plotBottom: Float,
    ): List<ChartText> {
        val baseline = plotBottom + LABEL_GAP_DP * density - labelPaint.ascent()
        var takenUpTo = Float.NEGATIVE_INFINITY
        return chart.bars.mapIndexedNotNull { index, bar ->
            val label = bar.label ?: return@mapIndexedNotNull null
            val half = labelPaint.measureText(label) * HALF
            val center = maxOf(half, minOf(geometry.slots[index].centerX, width - half))
            if (center - half < takenUpTo + AXIS_GAP_DP * density) return@mapIndexedNotNull null
            takenUpTo = center + half
            ChartText(label, center, baseline, labelPaint)
        }
    }
}
