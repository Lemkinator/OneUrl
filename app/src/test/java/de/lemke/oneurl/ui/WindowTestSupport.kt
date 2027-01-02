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

import android.app.Activity
import android.graphics.Insets
import android.graphics.Rect
import android.view.View
import android.view.View.OnLayoutChangeListener
import android.view.WindowInsets
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.inputmethod.InputMethodManager
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ancestors
import androidx.core.view.children
import androidx.core.widget.NestedScrollView
import de.lemke.commonutils.idleMainLooper
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputMethodManager

internal const val NAVIGATION_BAR_HEIGHT = 48
internal const val KEYBOARD_HEIGHT = 200

private val UNMEASURED_BOUNDS = Rect(0, 0, 0, -16)

internal fun View.boundsInWindow(): Rect {
    val (left, top) = IntArray(2).also(::getLocationInWindow)
    return Rect(left, top, left + width, top + height)
}

/**
 * Gives the first layout the scroll bounds that One UI publishes for an unmeasured scroll view. On some starts the floating bars replace
 * them before that layout, on others after it. Call it before the activity starts.
 */
internal fun NestedScrollView.layOutBeforeFloatingBars() {
    var measuredBounds: Rect? = null
    var isWaiting = true
    val holdBack =
        OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (isWaiting) {
                measuredBounds = seslGetAvailableBounds()
                seslSetAvailableBounds(UNMEASURED_BOUNDS)
            }
        }
    ancestors
        .filterIsInstance<CoordinatorLayout>()
        .first()
        .children
        .forEach { it.addOnLayoutChangeListener(holdBack) }
    addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        if (isWaiting) measuredBounds?.let(::seslSetAvailableBounds)
        isWaiting = false
    }
}

internal fun Activity.showNavigationBar() = dispatchBottomInset(WindowInsets.Type.navigationBars(), NAVIGATION_BAR_HEIGHT)

/** Needs [ShadowActiveInputMethod] and a focused text field: ToolbarLayout ignores a keyboard that belongs to another window. */
internal fun Activity.showKeyboard() = dispatchBottomInset(WindowInsets.Type.ime(), KEYBOARD_HEIGHT)

private fun Activity.dispatchBottomInset(
    type: Int,
    height: Int,
) {
    val insets =
        WindowInsets
            .Builder()
            .setInsets(type, Insets.of(0, 0, 0, height))
            .setVisible(type, true)
            .build()
    findViewById<View>(android.R.id.content).dispatchApplyWindowInsets(insets)
    idleMainLooper()
}

/** Reports the focused view as the one the keyboard serves. Robolectric reports none. */
@Implements(InputMethodManager::class)
class ShadowActiveInputMethod : ShadowInputMethodManager() {
    @Implementation
    override fun isActive(view: View?): Boolean = true
}

/** The system leaves the window out of screenshots and the picture in the recent apps. */
internal fun Activity.blocksScreenshots(): Boolean = window.attributes.flags and FLAG_SECURE != 0
