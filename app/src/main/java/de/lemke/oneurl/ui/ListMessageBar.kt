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
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import androidx.core.view.ViewCompat
import androidx.core.view.marginBottom
import androidx.core.view.updateLayoutParams
import com.google.android.material.snackbar.Snackbar
import de.lemke.commonutils.ui.utils.copyToClipboard
import de.lemke.oneurl.R
import de.lemke.oneurl.data.DeletedURLs
import dev.oneuiproject.oneui.ktx.dpToPx
import com.google.android.material.R as materialR

/** Shows a [ListMessage.Content] in a bar that floats above the controls at the bottom of the page, see [floatAbove]. */
internal class ListMessageBar(
    private val activity: Activity,
    private val onUndo: (DeletedURLs) -> Unit,
    private val onHandled: (ListMessage.Content) -> Unit,
) {
    private var shownMessage: ListMessage.Content? = null
    private var shownSnackbar: Snackbar? = null
    private var clearance = 0

    fun floatAbove(clearance: Int) {
        this.clearance = clearance
        shownSnackbar?.keepClear()
    }

    fun display(message: ListMessage.Content) {
        if (message === shownMessage) return
        shownMessage = message
        val snackbar = snackbarOf(message).addCallback(DismissCallback(message))
        // The clearance holds the navigation bar and the keyboard already, and the snackbar adds both itself.
        ViewCompat.setOnApplyWindowInsetsListener(snackbar.view) { _, insets -> insets }
        snackbar.view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> snackbar.keepClear() }
        snackbar.keepClear()
        snackbar.show()
        shownSnackbar = snackbar
    }

    private fun snackbarOf(message: ListMessage.Content): Snackbar =
        when (message) {
            is ListMessage.LinkCreated -> {
                snackbarOf(activity.getString(R.string.short_link_created))
                    .setAction(R.string.copy_link) { activity.copyToClipboard(message.shortURL, message.title) }
            }

            is ListMessage.LinksDeleted -> {
                val count = message.deleted.count
                snackbarOf(activity.resources.getQuantityString(R.plurals.links_deleted, count, count))
                    .setAction(R.string.undo) { onUndo(message.deleted) }
            }
        }

    private fun snackbarOf(text: String): Snackbar =
        Snackbar
            .make(activity.findViewById(android.R.id.content), text, DURATION_MS)
            .setActionTextColor(activity.getColor(R.color.message_action))

    /** The content of the snackbar keeps its own distance to the bottom, which changes with the keyboard in landscape. */
    private fun Snackbar.keepClear() {
        val ownDistance = view.findViewById<View>(materialR.id.snackbar_content_layout).marginBottom
        val margin = clearance + GAP_DP.dpToPx(activity.resources) - ownDistance
        if (view.marginBottom != margin) view.updateLayoutParams<MarginLayoutParams> { bottomMargin = margin }
    }

    private inner class DismissCallback(
        private val message: ListMessage.Content,
    ) : Snackbar.Callback() {
        override fun onDismissed(
            transientBottomBar: Snackbar,
            event: Int,
        ) {
            if (shownMessage === message) {
                shownMessage = null
                shownSnackbar = null
            }
            // The recreated page shows the message again.
            if (!activity.isChangingConfigurations) onHandled(message)
        }
    }

    private companion object {
        const val DURATION_MS = 5000
        const val GAP_DP = 12f
    }
}
