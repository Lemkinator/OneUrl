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

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.annotation.Px
import androidx.core.content.withStyledAttributes
import androidx.core.view.isEmpty
import androidx.recyclerview.widget.RecyclerView
import androidx.appcompat.R as appcompatR

/** Paints one rounded card behind the rows of a list without a background and keeps [spaceBelow] free under the last row. */
internal class LinkCardDecoration(context: Context) : RecyclerView.ItemDecoration() {
    @Px
    var spaceBelow = 0

    private val radius = context.resources.getDimension(appcompatR.dimen.sesl_rounded_corner_radius)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        context.withStyledAttributes(attrs = intArrayOf(android.R.attr.colorBackground)) { paint.color = getColor(0, 0) }
    }

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State,
    ) {
        outRect.bottom = if (parent.getChildAdapterPosition(view) == state.itemCount - 1) spaceBelow else 0
    }

    override fun onDraw(
        canvas: Canvas,
        parent: RecyclerView,
        state: RecyclerView.State,
    ) {
        if (parent.isEmpty()) return
        val first = parent.getChildAt(0)
        val last = parent.getChildAt(parent.childCount - 1)
        val startsHere = parent.getChildAdapterPosition(first) == 0
        val endsHere = parent.getChildAdapterPosition(last) == state.itemCount - 1
        val top = if (startsHere) first.top.toFloat() else -radius
        val bottom = if (endsHere) last.bottom.toFloat() else parent.height + radius
        canvas.drawRoundRect(0f, top, parent.width.toFloat(), bottom, radius, radius, paint)
    }
}
