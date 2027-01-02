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
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.graphics.withScale
import de.lemke.oneurl.R

private const val GAP_DP = 2f

/** The [shares] of a [whole], which is more than 0. */
data class ShareFill(
    val shares: List<Share>,
    val whole: Long,
)

data class Share(
    val count: Long,
    @param:ColorInt val color: Int,
)

/** A horizontal bar with one or more shares from the start edge; a track shows what is missing to the whole. */
class ShareBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private class Part(
        val start: Float,
        val end: Float,
        @param:ColorInt val color: Int,
    )

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackColor = context.getColor(R.color.statistics_track)
    private var parts: List<Part> = emptyList()

    private var fill: ShareFill? = null

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        setMeasuredDimension(resolveSize(suggestedMinimumWidth, widthMeasureSpec), resolveSize(suggestedMinimumHeight, heightMeasureSpec))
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

    override fun onDraw(canvas: Canvas) {
        val mirrored = if (layoutDirection == LAYOUT_DIRECTION_RTL) -1f else 1f
        val radius = height / 2f
        canvas.withScale(x = mirrored, pivotX = width / 2f) {
            for (index in parts.indices) {
                paint.color = parts[index].color
                drawRoundRect(parts[index].start, 0f, parts[index].end, height.toFloat(), radius, radius, paint)
            }
        }
    }

    fun render(fill: ShareFill) {
        this.fill = fill
        rebuild()
        invalidate()
    }

    /** No part is shorter than the bar is high, so a share of one click still shows. */
    private fun rebuild() {
        parts = emptyList()
        val fill = fill ?: return
        val shares = fill.shares.filter { it.count > 0 }
        val rest = fill.whole - shares.sumOf { it.count }
        val counts = shares.map { it.count } + listOfNotNull(rest.takeIf { it > 0 })
        val sizes = apportion(counts.map { width.toFloat() * it / fill.whole }, height.toFloat())
        val gap = GAP_DP * resources.displayMetrics.density
        var start = 0f
        val track = if (rest > 0) listOf(Part(0f, width.toFloat(), trackColor)) else emptyList()
        parts =
            track +
            shares.mapIndexed { index, share ->
                val end = start + sizes[index]
                Part(start, if (index == shares.lastIndex) end else end - gap, share.color).also { start = end }
            }
    }
}
