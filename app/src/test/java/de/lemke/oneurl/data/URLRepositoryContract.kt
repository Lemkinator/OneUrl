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

package de.lemke.oneurl.data

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import de.lemke.oneurl.domain.model.AddURLResult
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.ShortURLProvider
import de.lemke.oneurl.domain.model.Tinyurl
import de.lemke.oneurl.domain.model.URL
import de.lemke.oneurl.domain.model.VgdIsgd.Isgd
import de.lemke.oneurl.domain.model.VgdIsgd.Vgd
import de.lemke.oneurl.domain.model.targetURL
import io.kotest.matchers.shouldBe
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Behaviour every [URLRepository] shares, so [FakeURLRepository] stays true to [DefaultURLRepository]. */
abstract class URLRepositoryContract {
    /** Runs every test; a repository must launch its notification work here for [settle] to wait for it. */
    protected val dispatcher = StandardTestDispatcher()

    abstract fun createRepository(): URLRepository

    private val first = url("https://da.gd/first")
    private val second = url("https://da.gd/second")
    private val third = url("https://da.gd/third")

    private suspend fun URLRepository.stored(): List<URL> = observeURLs().first()

    @Test
    fun `a new repository observes no urls`() =
        runTest(dispatcher) {
            createRepository().stored() shouldBe emptyList()
        }

    @Test
    fun `observeURLs lists added urls newest first`() =
        runTest(dispatcher) {
            val repository = createRepository()

            repository.addURL(first)
            repository.addURL(second)
            repository.addURL(third)

            repository.stored() shouldBe listOf(third, second, first)
        }

    @Test
    fun `observeURLs lists the newest added first, whatever the insert order`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val oldest = url("https://da.gd/oldest", added = ZonedDateTime.of(2024, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC))
            val middle = url("https://da.gd/middle", added = ZonedDateTime.of(2024, 6, 1, 0, 0, 0, 0, ZoneOffset.UTC))
            val newest = url("https://da.gd/newest", added = ZonedDateTime.of(2024, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC))

            repository.addURL(middle)
            repository.addURL(newest)
            repository.addURL(oldest)

            repository.stored() shouldBe listOf(newest, middle, oldest)
        }

    @Test
    fun `observeURLs compares added as instants across offsets`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val earlier = url("https://da.gd/earlier", added = ZonedDateTime.parse("2026-10-27T10:00+02:00"))
            val later = url("https://da.gd/later", added = ZonedDateTime.parse("2026-10-27T09:30+01:00"))

            repository.addURL(later)
            repository.addURL(earlier)

            repository.stored() shouldBe listOf(later, earlier)
        }

    @Test
    fun `observeURLs keeps the newer insert first for equal added instants`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val utc = url("https://da.gd/utc", added = ZonedDateTime.parse("2026-10-27T09:00Z"))
            val offset = url("https://da.gd/offset", added = ZonedDateTime.parse("2026-10-27T10:00+01:00"))

            repository.addURL(utc)
            repository.addURL(offset)

            repository.stored() shouldBe listOf(offset, utc)
        }

    @Test
    fun `observeURLs breaks equal added instants by insert order, not by local time`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val utc = url("https://da.gd/utc", added = ZonedDateTime.parse("2026-10-27T09:00Z"))
            val offset = url("https://da.gd/offset", added = ZonedDateTime.parse("2026-10-27T10:00+01:00"))

            repository.addURL(offset)
            repository.addURL(utc)

            repository.stored() shouldBe listOf(utc, offset)
        }

    @Test
    fun `getURL by short url returns the stored url or null`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)

            repository.getURL("https://da.gd/first") shouldBe first
            repository.getURL("https://da.gd/missing") shouldBe null
        }

    @Test
    fun `findByLongURL lists the matching urls newest first`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val otherLongURL = url("https://da.gd/other", longURL = "https://other.example.com")
            val otherProvider = url("https://tinyurl.com/x", provider = Tinyurl)
            repository.addURL(first)
            repository.addURL(otherLongURL)
            repository.addURL(otherProvider)
            repository.addURL(second)

            repository.findByLongURL(Dagd, targetURL(LONG_URL)) shouldBe listOf(second, first)
            repository.findByLongURL(Tinyurl, targetURL(LONG_URL)) shouldBe listOf(otherProvider)
            repository.findByLongURL(Tinyurl, targetURL("https://other.example.com")) shouldBe emptyList()
        }

    @Test
    fun `findByLongURL lists the newest added first, whatever the insert order`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val oldest = url("https://da.gd/oldest", added = ZonedDateTime.of(2024, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC))
            val middle = url("https://da.gd/middle", added = ZonedDateTime.of(2024, 6, 1, 0, 0, 0, 0, ZoneOffset.UTC))
            val newest = url("https://da.gd/newest", added = ZonedDateTime.of(2024, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC))

            repository.addURL(middle)
            repository.addURL(newest)
            repository.addURL(oldest)

            repository.findByLongURL(Dagd, targetURL(LONG_URL)) shouldBe listOf(newest, middle, oldest)
        }

    @Test
    fun `findByLongURL keeps the newer insert first for equal added instants`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val utc = url("https://da.gd/utc", added = ZonedDateTime.parse("2026-10-27T09:00Z"))
            val offset = url("https://da.gd/offset", added = ZonedDateTime.parse("2026-10-27T10:00+01:00"))

            repository.addURL(utc)
            repository.addURL(offset)

            repository.findByLongURL(Dagd, targetURL(LONG_URL)) shouldBe listOf(offset, utc)
        }

    @Test
    fun `findByLongURL finds rows of the provider that spell the long URL the same way, newest added first`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val a =
                url(
                    "https://is.gd/a",
                    longURL = "example.com/a?b=1%26c=2",
                    provider = Isgd,
                    added = ZonedDateTime.parse("2024-01-01T00:00Z"),
                )
            val b =
                url(
                    "https://is.gd/b",
                    longURL = "HTTPS://Example.com:443/a?b=1&c=2",
                    provider = Isgd,
                    added = ZonedDateTime.parse("2024-06-01T00:00Z"),
                )
            val c = url("https://is.gd/c", longURL = "https://example.com/a/?b=1&c=2", provider = Isgd)
            val d = url("https://v.gd/d", longURL = "example.com/a?b=1%26c=2", provider = Vgd)
            listOf(a, b, c, d).forEach { repository.addURL(it) }

            repository.findByLongURL(Isgd, targetURL("https://example.com/a?b=1&c=2")) shouldBe listOf(b, a)
        }

    @Test
    fun `findByLongURL finds a row whose long URL has no path`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val bare = url("https://is.gd/bare", longURL = "Example.com", provider = Isgd)
            repository.addURL(bare)

            repository.findByLongURL(Isgd, targetURL("https://example.com")) shouldBe listOf(bare)
        }

    @Test
    fun `findByLongURL skips a row with a blank long URL`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val blank = url("https://is.gd/blank", longURL = "", provider = Isgd)
            val bare = url("https://is.gd/bare", longURL = "example.com", provider = Isgd)
            listOf(blank, bare).forEach { repository.addURL(it) }

            repository.findByLongURL(Isgd, targetURL("https://example.com")) shouldBe listOf(bare)
        }

    @Test
    fun `addURL of a stored short url keeps the stored url and the added order`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val older = url("https://da.gd/older", added = ZonedDateTime.of(2024, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC))
            val newer = url("https://da.gd/newer", added = ZonedDateTime.of(2024, 6, 1, 0, 0, 0, 0, ZoneOffset.UTC))
            repository.addURL(older) shouldBe AddURLResult.Added
            repository.addURL(newer) shouldBe AddURLResult.Added

            repository.addURL(older.copy(title = "replaced")) shouldBe AddURLResult.AlreadyStored

            repository.stored() shouldBe listOf(newer, older)
        }

    @Test
    fun `addURL of a stored short url keeps its place among equal added instants`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)
            repository.addURL(second)

            repository.addURL(first.copy(title = "replaced")) shouldBe AddURLResult.AlreadyStored

            repository.stored() shouldBe listOf(second, first)
        }

    @Test
    fun `updateURL replaces the stored url in place`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)
            repository.addURL(second)
            val favorite = first.copy(favorite = true)

            repository.updateURL(favorite)

            repository.stored() shouldBe listOf(second, favorite)
        }

    @Test
    fun `updateURL of an unknown short url stores nothing`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)

            repository.updateURL(second)

            repository.stored() shouldBe listOf(first)
        }

    @Test
    fun `updateURLs replaces every given url in place`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)
            repository.addURL(second)
            repository.addURL(third)
            val renamedFirst = first.copy(title = "first")
            val renamedThird = third.copy(title = "third")

            repository.updateURLs(listOf(renamedFirst, renamedThird))

            repository.stored() shouldBe listOf(renamedThird, second, renamedFirst)
        }

    @Test
    fun `updateURLs re-sorts a url whose added instant changed`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)
            repository.addURL(second)
            val readded = first.copy(added = ZonedDateTime.of(2025, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC))

            repository.updateURLs(listOf(readded))

            repository.stored() shouldBe listOf(readded, second)
        }

    @Test
    fun `updateURLs breaks equal added instants by insert order after the added instant changed`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val instant = ZonedDateTime.of(2024, 6, 1, 0, 0, 0, 0, ZoneOffset.UTC)
            val insertedFirst = url("https://da.gd/b", added = ZonedDateTime.of(2024, 12, 1, 0, 0, 0, 0, ZoneOffset.UTC))
            val insertedSecond = url("https://da.gd/a", added = instant)
            repository.addURL(insertedFirst)
            repository.addURL(insertedSecond)

            repository.updateURL(insertedFirst.copy(added = instant))

            repository.stored() shouldBe listOf(insertedSecond, insertedFirst.copy(added = instant))
        }

    @Test
    fun `setFavorite changes only the star of the stored url`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)
            repository.addURL(second)

            repository.setFavorite("https://da.gd/first", true)

            repository.stored() shouldBe listOf(second, first.copy(favorite = true))

            repository.setFavorite("https://da.gd/first", false)

            repository.stored() shouldBe listOf(second, first)
        }

    @Test
    fun `setFavorite of an unknown short url changes nothing`() =
        observeWhileWriting { repository ->
            repository.setFavorite("https://da.gd/missing", true)
            settle()

            expectNoEvents()
            repository.stored() shouldBe listOf(second, first)
        }

    @Test
    fun `deleteURL removes the url with the same short url`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)
            repository.addURL(second)

            repository.deleteURL(first.copy(title = "stale copy"))

            repository.stored() shouldBe listOf(second)
            repository.getURL("https://da.gd/first") shouldBe null
        }

    @Test
    fun `deleteURLs removes every given url and ignores unknown ones`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)
            repository.addURL(second)
            repository.addURL(third)

            repository.deleteURLs(listOf(first, third, url("https://da.gd/missing")))

            repository.stored() shouldBe listOf(second)
        }

    @Test
    fun `restoreURLs brings back everything that belonged to the deleted urls`() =
        runTest(dispatcher) {
            val repository = createRepository()
            val starred = first.copy(favorite = true, title = "own title", description = "own text")
            listOf(starred, second, third).forEach { repository.addURL(it) }

            val deleted = repository.deleteURLs(listOf(third, starred, url("https://da.gd/missing")))
            repository.restoreURLs(deleted)

            deleted.count shouldBe 2
            repository.stored() shouldBe listOf(third, starred, second)
        }

    @Test
    fun `restoreURLs keeps the newer entry of a short url that was added again`() =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.addURL(first)
            val deleted = repository.deleteURL(first)
            val again = first.copy(title = "added again")
            repository.addURL(again)

            repository.restoreURLs(deleted)

            repository.stored() shouldBe listOf(again)
        }

    @Test
    fun `deleteURL of an unknown short url returns nothing to restore`() =
        runTest(dispatcher) {
            createRepository().deleteURL(first).count shouldBe 0
        }

    private fun observeWhileWriting(block: suspend ReceiveTurbine<List<URL>>.(URLRepository) -> Unit) =
        runTest(dispatcher) {
            val repository = createRepository()
            repository.observeURLs().test {
                awaitItem() shouldBe emptyList()
                repository.addURL(first)
                awaitItem() shouldBe listOf(first)
                repository.addURL(second)
                awaitItem() shouldBe listOf(second, first)
                block(repository)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `observeURLs emits after addURL but not for a stored short url`() =
        observeWhileWriting { repository ->
            repository.addURL(third)
            awaitItem() shouldBe listOf(third, second, first)

            repository.addURL(third) shouldBe AddURLResult.AlreadyStored
            settle()
            expectNoEvents()
        }

    @Test
    fun `observeURLs emits after updateURL, also for unchanged values`() =
        observeWhileWriting { repository ->
            val favorite = first.copy(favorite = true)
            repository.updateURL(favorite)
            awaitItem() shouldBe listOf(second, favorite)

            repository.updateURL(favorite)
            awaitItem() shouldBe listOf(second, favorite)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun settle() = dispatcher.scheduler.advanceUntilIdle()

    @Test
    fun `settle delivers the emission of a matching write`() =
        observeWhileWriting { repository ->
            val favorite = first.copy(favorite = true)
            repository.updateURL(favorite)
            settle()

            // Turbine's takeItem() throws inside any suspending block, so read the channel without suspending.
            asChannel().tryReceive().getOrNull() shouldBe listOf(second, favorite)
            expectNoEvents()
        }

    @Test
    fun `observeURLs does not emit after updateURL of an unknown short url`() =
        observeWhileWriting { repository ->
            repository.updateURL(third)
            repository.updateURLs(listOf(third, url("https://da.gd/missing")))
            settle()

            expectNoEvents()
        }

    @Test
    fun `observeURLs emits after deleteURL and not after deleting an unknown short url`() =
        observeWhileWriting { repository ->
            repository.deleteURL(third)
            repository.deleteURLs(listOf(third))
            settle()
            expectNoEvents()

            repository.deleteURL(first)

            awaitItem() shouldBe listOf(second)
        }

    private companion object {
        const val LONG_URL = "https://example.com"

        fun url(
            shortURL: String,
            longURL: String = LONG_URL,
            provider: ShortURLProvider = Dagd,
            added: ZonedDateTime = ZonedDateTime.of(2024, 1, 2, 3, 4, 5, 0, ZoneOffset.UTC),
        ) = URL(
            shortURL = shortURL,
            longURL = longURL,
            shortURLProvider = provider,
            favorite = false,
            title = "title",
            description = "description",
            added = added,
        )
    }
}
