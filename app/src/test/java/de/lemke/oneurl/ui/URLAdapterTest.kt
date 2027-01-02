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

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.text.Spanned
import android.text.style.TextAppearanceSpan
import android.view.View
import android.widget.FrameLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.awaitMainLooperUntil
import de.lemke.commonutils.bypassOobe
import de.lemke.commonutils.data.SettingsRepository
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeQRCodeRenderer
import de.lemke.oneurl.data.FakeQRCodeRenderer.Render
import de.lemke.oneurl.data.QRCodeCache
import de.lemke.oneurl.domain.GenerateQRCodeUseCase
import de.lemke.oneurl.domain.GetQRCodeThumbnailUseCase
import de.lemke.oneurl.domain.model.URL
import de.lemke.oneurl.domain.testUrl
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import dev.oneuiproject.oneui.R as oneuiR

@OptIn(ExperimentalCoroutinesApi::class)
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class URLAdapterTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var qrCodeCache: QRCodeCache

    @Inject
    lateinit var settings: SettingsRepository

    private val dispatcher = UnconfinedTestDispatcher()
    private val adapterScope = CoroutineScope(Job() + dispatcher)
    private val renderer = FakeQRCodeRenderer(freshBitmap(), placeholder = freshBitmap())
    private val generateQRCode = GenerateQRCodeUseCase(renderer)

    @Before
    fun setup() {
        hiltRule.inject()
        settings.bypassOobe()
    }

    @After
    fun tearDown() {
        adapterScope.cancel()
    }

    private fun freshBitmap() = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    private fun withAdapter(
        defaultDispatcher: CoroutineDispatcher = dispatcher,
        block: (URLAdapter, URLAdapter.ViewHolder) -> Unit,
    ) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val adapter =
                    URLAdapter(
                        context = activity,
                        getQRCodeThumbnail = GetQRCodeThumbnailUseCase(qrCodeCache, generateQRCode, defaultDispatcher),
                        scope = adapterScope,
                        onAllSelectorStateChanged = {},
                        onBlockActionMode = {},
                    )
                val holder = adapter.onCreateViewHolder(FrameLayout(activity), 0)
                block(adapter, holder)
            }
        }
    }

    @Test
    fun `onViewRecycled with no pending qr load is a no-op`() {
        withAdapter { adapter, holder ->
            val drawableBefore = holder.listItemImg.drawable
            adapter.onViewRecycled(holder)
            holder.listItemImg.drawable shouldBe drawableBefore
            renderer.renders shouldBe emptyList()
        }
    }

    @Test
    fun `onViewRecycled cancels a pending qr load's UI update but keeps the cache write`() {
        val pendingDispatcher = StandardTestDispatcher()
        withAdapter(defaultDispatcher = pendingDispatcher) { adapter, holder ->
            val url = testUrl("https://short.url/recycle")
            adapter.submitList(listOf(url))

            adapter.onBindViewHolder(holder, 0)
            // setImageBitmap(null) wraps a BitmapDrawable(resources, null), not a null drawable.
            val placeholderDrawable = holder.listItemImg.drawable
            adapter.onViewRecycled(holder)
            pendingDispatcher.scheduler.advanceUntilIdle()

            val qrSizePx =
                holder.itemView.context.resources
                    .getDimensionPixelSize(R.dimen.list_item_qr_size)
            renderer.renders shouldBe listOf(Render(url.shortURL, null))
            qrCodeCache[url.shortURL, qrSizePx] shouldNotBe null
            holder.listItemImg.drawable shouldBe placeholderDrawable
        }
    }

    @Test
    fun `rebinding a holder mid-load keeps the thumbnail of the url bound last when the first load finishes later`() {
        val pendingDispatcher = StandardTestDispatcher()
        withAdapter(defaultDispatcher = pendingDispatcher) { adapter, holder ->
            val first = testUrl("https://short.url/rebind-first")
            val second = testUrl("https://short.url/rebind-second")
            adapter.submitList(listOf(first, second))
            awaitMainLooperUntil { adapter.isCurrentList(listOf(first, second)) }
            val qrSizePx =
                holder.itemView.context.resources
                    .getDimensionPixelSize(R.dimen.list_item_qr_size)
            val secondBitmap = freshBitmap()
            qrCodeCache[second.shortURL, qrSizePx] = secondBitmap

            adapter.onBindViewHolder(holder, 0)
            adapter.onBindViewHolder(holder, 1)
            (holder.listItemImg.drawable as BitmapDrawable).bitmap shouldBeSameInstanceAs secondBitmap
            pendingDispatcher.scheduler.advanceUntilIdle()

            (holder.listItemImg.drawable as BitmapDrawable).bitmap shouldBeSameInstanceAs secondBitmap
            qrCodeCache[first.shortURL, qrSizePx] shouldNotBe null
        }
    }

    @Test
    fun `bind uses a cached thumbnail without generating a new one`() {
        withAdapter { adapter, holder ->
            val url = testUrl("https://short.url/cached")
            val qrSizePx =
                holder.itemView.context.resources
                    .getDimensionPixelSize(R.dimen.list_item_qr_size)
            val cached = freshBitmap()
            qrCodeCache[url.shortURL, qrSizePx] = cached
            adapter.submitList(listOf(url))

            adapter.onBindViewHolder(holder, 0)

            (holder.listItemImg.drawable as BitmapDrawable).bitmap shouldBe cached
            renderer.renders shouldBe emptyList()
        }
    }

    @Test
    fun `bind on cache miss shows the generated thumbnail for a still-bound holder`() {
        withAdapter { adapter, holder ->
            val url = testUrl("https://short.url/miss")
            adapter.submitList(listOf(url))

            adapter.onBindViewHolder(holder, 0)

            val qrSizePx =
                holder.itemView.context.resources
                    .getDimensionPixelSize(R.dimen.list_item_qr_size)
            val bitmap = (holder.listItemImg.drawable as BitmapDrawable).bitmap
            bitmap.width shouldBe qrSizePx
            bitmap.height shouldBe qrSizePx
            qrCodeCache[url.shortURL, qrSizePx] shouldBeSameInstanceAs bitmap
            renderer.renders shouldBe listOf(Render(url.shortURL, null))
        }
    }

    @Test
    fun `bind shows the description, else the title, else the added date as the second subtitle`() {
        withAdapter { adapter, holder ->
            val described = testUrl("https://short.url/described", title = "a title").copy(description = "a description")
            val titled = testUrl("https://short.url/titled", title = "a title").copy(description = " ")
            val bare = testUrl("https://short.url/bare", title = "").copy(description = "")
            adapter.submitList(listOf(described, titled, bare))
            awaitMainLooperUntil { adapter.isCurrentList(listOf(described, titled, bare)) }

            adapter.onBindViewHolder(holder, 0)
            holder.listItemSubtitle2.text.toString() shouldBe "a description"
            adapter.onBindViewHolder(holder, 1)
            holder.listItemSubtitle2.text.toString() shouldBe "a title"
            adapter.onBindViewHolder(holder, 2)
            holder.listItemSubtitle2.text.toString() shouldBe bare.addedFormatMedium
        }
    }

    @Test
    fun `a HIGHLIGHT payload shows the description, else the title, else the added date as the second subtitle`() {
        withAdapter { adapter, holder ->
            val described = testUrl("https://short.url/described", title = "a title").copy(description = "a description")
            val titled = testUrl("https://short.url/titled", title = "a title").copy(description = " ")
            val bare = testUrl("https://short.url/bare", title = "").copy(description = "")
            adapter.submitList(listOf(described, titled, bare))
            awaitMainLooperUntil { adapter.isCurrentList(listOf(described, titled, bare)) }
            val highlight = mutableListOf<Any>(URLAdapter.Payload.HIGHLIGHT)

            adapter.onBindViewHolder(holder, 0, highlight)
            holder.listItemSubtitle2.text.toString() shouldBe "a description"
            adapter.onBindViewHolder(holder, 1, highlight)
            holder.listItemSubtitle2.text.toString() shouldBe "a title"
            adapter.onBindViewHolder(holder, 2, highlight)
            holder.listItemSubtitle2.text.toString() shouldBe bare.addedFormatMedium
        }
    }

    @Test
    fun `bind swaps the favorite icon between favorite and non-favorite states`() {
        withAdapter { adapter, holder ->
            adapter.submitList(listOf(testUrl("https://short.url/fav-on", favorite = true)))
            adapter.onBindViewHolder(holder, 0)
            val favoriteIcon = holder.listItemFav.compoundDrawablesRelative[2]
            holder.listItemFav.contentDescription shouldBe "Remove from favorites"

            var committed = false
            adapter.submitList(listOf(testUrl("https://short.url/fav-on", favorite = false))) { committed = true }
            awaitMainLooperUntil { committed }
            adapter.onBindViewHolder(holder, 0)
            val nonFavoriteIcon = holder.listItemFav.compoundDrawablesRelative[2]
            holder.listItemFav.contentDescription shouldBe "Add to favorites"

            shadowOf(favoriteIcon).createdFromResId shouldBe oneuiR.drawable.ic_oui_favorite_on
            shadowOf(nonFavoriteIcon).createdFromResId shouldBe oneuiR.drawable.ic_oui_favorite_off
        }
    }

    @Test
    fun `getItemViewType always returns 0`() {
        withAdapter { adapter, _ ->
            adapter.getItemViewType(0) shouldBe 0
        }
    }

    @Test
    fun `submitList runs the commit callback once the diffed list is current`() {
        withAdapter { adapter, _ ->
            adapter.submitList(listOf(testUrl("https://short.url/old")))
            var positionAtCommit: Int? = null
            adapter.submitList(listOf(testUrl("https://short.url/new"), testUrl("https://short.url/old"))) {
                positionAtCommit = adapter.positionOf("https://short.url/new")
            }
            awaitMainLooperUntil { positionAtCommit != null }
            positionAtCommit shouldBe 0
        }
    }

    @Test
    fun `positionOf returns NO_POSITION for a url outside the current list`() {
        withAdapter { adapter, _ ->
            adapter.submitList(listOf(testUrl("https://short.url/listed")))
            adapter.positionOf("https://short.url/listed") shouldBe 0
            adapter.positionOf("https://short.url/missing") shouldBe RecyclerView.NO_POSITION
        }
    }

    @Test
    fun `isCurrentList compares the committed list by content`() {
        withAdapter { adapter, _ ->
            val listed = testUrl("https://short.url/listed")
            adapter.submitList(listOf(listed))
            adapter.isCurrentList(listOf(listed)) shouldBe true
            adapter.isCurrentList(listOf(listed.copy(favorite = true))) shouldBe false
        }
    }

    @Test
    fun `itemView click invokes onClickItem with the position, url, and holder`() {
        val url = testUrl("https://short.url/click")
        withAttachedAdapter(listOf(url)) { adapter, holder ->
            var capturedPosition: Int? = null
            var capturedUrl: URL? = null
            var capturedHolder: URLAdapter.ViewHolder? = null
            adapter.onClickItem = { position, u, h ->
                capturedPosition = position
                capturedUrl = u
                capturedHolder = h
            }

            holder.itemView.performClick()

            capturedPosition shouldBe 0
            capturedUrl shouldBe url
            capturedHolder shouldBe holder
        }
    }

    @Test
    fun `itemView long-click invokes onLongClickItem and returns true`() {
        val url = testUrl("https://short.url/longclick")
        withAttachedAdapter(listOf(url)) { adapter, holder ->
            var longClickedRow: View? = null
            adapter.onLongClickItem = { longClickedRow = it }

            val handled = holder.itemView.performLongClick()

            handled.shouldBeTrue()
            longClickedRow shouldBe holder.itemView
        }
    }

    @Test
    fun `itemView click without a registered onClickItem callback is a safe no-op`() {
        val url = testUrl("https://short.url/click-unregistered")
        withAttachedAdapter(listOf(url)) { _, holder ->
            holder.itemView.performClick().shouldBeTrue()
        }
    }

    @Test
    fun `itemView long-click without a registered onLongClickItem callback still returns true`() {
        val url = testUrl("https://short.url/longclick-unregistered")
        withAttachedAdapter(listOf(url)) { _, holder ->
            holder.itemView.performLongClick().shouldBeTrue()
        }
    }

    @Test
    fun `listItemFav click without a registered onClickItemFavorite callback is a safe no-op`() {
        val url = testUrl("https://short.url/fav-click-unregistered")
        withAttachedAdapter(listOf(url)) { _, holder ->
            holder.listItemFav.performClick().shouldBeTrue()
        }
    }

    @Test
    fun `listItemFav click invokes onClickItemFavorite with the position and url`() {
        val url = testUrl("https://short.url/fav-click")
        withAttachedAdapter(listOf(url)) { adapter, holder ->
            var capturedPosition: Int? = null
            var capturedUrl: URL? = null
            adapter.onClickItemFavorite = { position, u ->
                capturedPosition = position
                capturedUrl = u
            }

            holder.listItemFav.performClick()

            capturedPosition shouldBe 0
            capturedUrl shouldBe url
        }
    }

    @Test
    fun `highlightWord setter notifies once per distinct value and skips a no-op re-set`() {
        withAdapter { adapter, _ ->
            adapter.submitList(listOf(testUrl("https://short.url/highlight-notify")))
            val observer = CountingAdapterObserver()
            adapter.registerAdapterDataObserver(observer)

            adapter.highlightWord = "term"
            observer.changeCount shouldBe 1

            adapter.highlightWord = "term"
            observer.changeCount shouldBe 1

            adapter.highlightWord = "other"
            observer.changeCount shouldBe 2
        }
    }

    @Test
    fun `onBindViewHolder with SELECTION_MODE payload animates the selection state`() {
        val url = testUrl("https://short.url/selection-mode")
        withAttachedAdapter(listOf(url)) { adapter, holder ->
            // toggleActionMode reads MultiSelectorDelegate's own adapter reference, which is only
            // set once this adapter is attached to a real RecyclerView (see withAttachedAdapter).
            adapter.toggleActionMode(true)

            adapter.onBindViewHolder(holder, 0, mutableListOf(URLAdapter.Payload.SELECTION_MODE))

            holder.selectableLayout.isSelectionMode.shouldBeTrue()
        }
    }

    @Test
    fun `onBindViewHolder with HIGHLIGHT payload re-highlights the bound text`() {
        withAdapter { adapter, holder ->
            val url = testUrl("https://short.url/highlight-term")
            adapter.submitList(listOf(url))
            adapter.highlightWord = "short"

            adapter.onBindViewHolder(holder, 0, mutableListOf(URLAdapter.Payload.HIGHLIGHT))

            val text = holder.listItemTitle.text
            val spans = (text as Spanned).getSpans(0, text.length, TextAppearanceSpan::class.java)
            spans.isNotEmpty().shouldBeTrue()
        }
    }

    private fun withAttachedAdapter(
        urls: List<URL>,
        block: (URLAdapter, URLAdapter.ViewHolder) -> Unit,
    ) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val adapter =
                    URLAdapter(
                        context = activity,
                        getQRCodeThumbnail = GetQRCodeThumbnailUseCase(qrCodeCache, generateQRCode, dispatcher),
                        scope = adapterScope,
                        onAllSelectorStateChanged = {},
                        onBlockActionMode = {},
                    )
                adapter.submitList(urls)
                val recyclerView =
                    RecyclerView(activity).apply {
                        layoutManager = LinearLayoutManager(activity)
                        this.adapter = adapter
                    }
                // MultiSelectorDelegate's own adapter reference (needed by toggleActionMode) is
                // only set via this explicit call, not by assigning RecyclerView.adapter above.
                adapter.configureWith(recyclerView)
                val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
                val heightSpec = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
                recyclerView.measure(widthSpec, heightSpec)
                recyclerView.layout(0, 0, 1080, 1920)
                val holder = recyclerView.findViewHolderForAdapterPosition(0) as URLAdapter.ViewHolder
                block(adapter, holder)
            }
        }
    }

    private class CountingAdapterObserver : RecyclerView.AdapterDataObserver() {
        var changeCount = 0

        override fun onItemRangeChanged(
            positionStart: Int,
            itemCount: Int,
            payload: Any?,
        ) {
            changeCount++
        }
    }
}
