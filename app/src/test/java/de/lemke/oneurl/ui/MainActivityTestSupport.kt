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

import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.core.view.descendants
import androidx.recyclerview.widget.RecyclerView
import de.lemke.oneurl.R
import de.lemke.oneurl.data.URLRepository
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.URL
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import org.robolectric.fakes.RoboMenuItem
import com.google.android.material.R as materialR
import dev.oneuiproject.oneui.design.R as designR

internal fun menuItem(itemId: Int): MenuItem = RoboMenuItem(itemId)

internal fun MainActivity.searchView(): SearchView = (window.decorView as ViewGroup).descendants.filterIsInstance<SearchView>().first()

internal fun MainActivity.searchPill(): View = findViewById(designR.id.oui_des_home_search_view_container)

internal fun MainActivity.firstItemView(): View = findViewById<RecyclerView>(R.id.urlList).findViewHolderForAdapterPosition(0)!!.itemView

internal fun MainActivity.messageText(): String? = findViewById<TextView>(materialR.id.snackbar_text)?.text?.toString()

internal fun MainActivity.messageAction(): Button = findViewById(materialR.id.snackbar_action)

internal fun MainActivity.longClickFirstItem() {
    firstItemView().performLongClick()
}

internal fun URLRepository.seedUrl(
    shortURL: String,
    favorite: Boolean = false,
): URL = urlFixture(shortURL, favorite = favorite).also { runBlocking { addURL(it) } }

internal fun urlFixture(
    shortURL: String,
    favorite: Boolean = false,
) = URL(
    shortURL = shortURL,
    longURL = "https://example.com/${shortURL.substringAfterLast('/')}",
    shortURLProvider = Dagd,
    favorite = favorite,
    title = "title",
    description = "description",
    added = ZonedDateTime.parse("2024-01-15T10:30:00Z"),
)
