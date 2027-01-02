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

package de.lemke.oneurl.data.database

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.lemke.oneurl.domain.model.sameSpellings
import de.lemke.oneurl.domain.model.targetURL
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class URLDaoTest {
    private lateinit var db: AppDatabase
    private lateinit var dao: URLDao

    private fun url(
        shortURL: String,
        longURL: String = "https://example.com",
        provider: String = "da.gd",
        favorite: Boolean = false,
    ) = URLDb(
        shortURL = shortURL,
        longURL = longURL,
        shortURLProvider = provider,
        favorite = favorite,
        title = "title",
        description = "description",
        added = ZonedDateTime.of(2024, 1, 2, 3, 4, 5, 0, ZoneOffset.UTC),
    )

    @Before
    fun setup() {
        db =
            Room
                .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        dao = db.urlDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `insert then getURL by shortURL returns the same entity`() =
        runTest {
            val entity = url("https://short.url/abc")

            dao.insertIfAbsent(entity)

            dao.getURL("https://short.url/abc") shouldBe entity
        }

    @Test
    fun `getURL by shortURL returns null when nothing matches`() =
        runTest {
            dao.getURL("https://short.url/missing") shouldBe null
        }

    @Test
    fun `insertIfAbsent keeps the stored row and returns -1`() =
        runTest {
            dao.insertIfAbsent(url("https://short.url/abc", favorite = true)) shouldNotBe -1L

            dao.insertIfAbsent(url("https://short.url/abc", favorite = false)) shouldBe -1L

            dao.getURL("https://short.url/abc")?.favorite shouldBe true
        }

    @Test
    fun `getByProviderContaining returns only the rows of the provider that contain the tail`() =
        runTest {
            val matching = url("https://short.url/a", longURL = "example.com/a?b=1%26c=2", provider = "is.gd")
            dao.insertIfAbsent(matching)
            dao.insertIfAbsent(url("https://short.url/b", longURL = "https://example.com/b", provider = "is.gd"))
            dao.insertIfAbsent(url("https://short.url/c", longURL = "example.com/a?b=1&c=2", provider = "da.gd"))

            dao.getByProviderContaining("is.gd", "/a?b=1&c=2") shouldBe listOf(matching)
        }

    @Test
    fun `getByProviderContaining returns every row of the provider for an empty tail`() =
        runTest {
            dao.insertIfAbsent(url("https://short.url/a", longURL = "example.com/a", provider = "is.gd"))
            dao.insertIfAbsent(url("https://short.url/b", longURL = "https://example.com/b", provider = "is.gd"))
            dao.insertIfAbsent(url("https://short.url/c", longURL = "example.com/a", provider = "da.gd"))

            dao.getByProviderContaining("is.gd", "").map { it.shortURL } shouldBe listOf("https://short.url/b", "https://short.url/a")
        }

    @Test
    fun `getByProviderContaining returns the newest row first`() =
        runTest {
            dao.insertIfAbsent(url("https://short.url/first", longURL = "https://match.com/x"))
            dao.insertIfAbsent(url("https://short.url/second", longURL = "https://match.com/x"))
            dao.insertIfAbsent(url("https://short.url/third", longURL = "https://match.com/x"))

            dao.getByProviderContaining("da.gd", "/x").map { it.shortURL } shouldBe
                listOf("https://short.url/third", "https://short.url/second", "https://short.url/first")
        }

    @Test
    fun `getByProviderContaining compares the tail literally and case-sensitively`() =
        runTest {
            dao.insertIfAbsent(url("https://short.url/a", longURL = "https://example.com/Ab%_c", provider = "is.gd"))

            dao.getByProviderContaining("is.gd", "/ab") shouldBe emptyList()
            dao.getByProviderContaining("is.gd", "/Ab%_c").size shouldBe 1
            dao.getByProviderContaining("is.gd", "/A_c") shouldBe emptyList()
        }

    @Test
    fun `getByProviderContaining cannot miss a row that spells the same URL differently`() =
        runTest {
            sameSpellings.forEachIndexed { index, (stored, queried) ->
                dao.insertIfAbsent(url("https://short.url/$index", longURL = stored, provider = "is.gd"))

                dao.getByProviderContaining("is.gd", targetURL(queried).canonical.tail).map { it.shortURL } shouldContain
                    "https://short.url/$index"
            }
        }

    @Test
    fun `insertAll stores every row and replaces a conflicting short URL`() =
        runTest {
            val replaced = url("https://short.url/a")
            val kept = url("https://short.url/b")
            dao.insertIfAbsent(replaced)

            dao.insertAll(listOf(replaced.copy(title = "replacement"), kept))

            dao.getAll() shouldContainExactly listOf(replaced.copy(title = "replacement"), kept)
        }

    @Test
    fun `getByShortURLs returns only the rows with a listed short URL`() =
        runTest {
            val first = url("https://short.url/a")
            val second = url("https://short.url/b")
            dao.insertAll(listOf(first, second, url("https://short.url/c")))

            dao.getByShortURLs(listOf("https://short.url/a", "https://short.url/b", "https://short.url/missing")) shouldContainExactly
                listOf(first, second)
            dao.getByShortURLs(emptyList()) shouldBe emptyList()
        }

    @Test
    fun `getAll returns every inserted row`() =
        runTest {
            val first = url("https://short.url/a")
            val second = url("https://short.url/b")
            dao.insertIfAbsent(first)
            dao.insertIfAbsent(second)

            dao.getAll() shouldContainExactly listOf(first, second)
        }

    @Test
    fun `observeAll emits the newest row first`() =
        runTest {
            dao.insertIfAbsent(url("https://short.url/first"))
            dao.insertIfAbsent(url("https://short.url/second"))
            dao.insertIfAbsent(url("https://short.url/third"))

            dao.observeAll().first().map { it.shortURL } shouldBe
                listOf("https://short.url/third", "https://short.url/second", "https://short.url/first")
        }

    @Test
    fun `observeAll lists a replaced row as the newest`() =
        runTest {
            dao.insertIfAbsent(url("https://short.url/first"))
            dao.insertIfAbsent(url("https://short.url/second"))
            dao.insertAll(listOf(url("https://short.url/first", favorite = true)))

            dao.observeAll().first().map { it.shortURL } shouldBe listOf("https://short.url/first", "https://short.url/second")
        }

    @Test
    fun `observeAll emits the current rows`() =
        runTest {
            val entity = url("https://short.url/abc")
            dao.insertIfAbsent(entity)

            dao.observeAll().first() shouldBe listOf(entity)
        }

    @Test
    fun `update replaces the row's fields`() =
        runTest {
            val entity = url("https://short.url/abc", favorite = false)
            dao.insertIfAbsent(entity)

            dao.update(entity.copy(favorite = true))

            dao.getURL("https://short.url/abc")?.favorite shouldBe true
        }

    @Test
    fun `updateMultiple replaces every given row`() =
        runTest {
            val first = url("https://short.url/a", favorite = false)
            val second = url("https://short.url/b", favorite = false)
            dao.insertIfAbsent(first)
            dao.insertIfAbsent(second)

            dao.updateMultiple(listOf(first.copy(favorite = true), second.copy(favorite = true)))

            dao.getAll().all { it.favorite } shouldBe true
        }

    @Test
    fun `delete by shortURL removes only that row`() =
        runTest {
            val kept = url("https://short.url/keep")
            dao.insertIfAbsent(kept)
            dao.insertIfAbsent(url("https://short.url/remove"))

            dao.delete("https://short.url/remove")

            dao.getAll() shouldBe listOf(kept)
        }

    @Test
    fun `take removes the given rows and returns them in insert order`() =
        runTest {
            val kept = url("https://short.url/keep")
            val a = url("https://short.url/a")
            val b = url("https://short.url/b")
            listOf(b, kept, a).forEach { dao.insertIfAbsent(it) }

            dao.take(listOf("https://short.url/a", "https://short.url/b", "https://short.url/missing")) shouldBe listOf(b, a)

            dao.getAll() shouldBe listOf(kept)
        }

    @Test
    fun `take reads only the given rows`() =
        runTest {
            val row = url("https://short.url/a")
            dao.insertIfAbsent(row)
            val lookupOnly =
                object : URLDao by dao {
                    override suspend fun getAllByInsert(): List<URLDb> = error("reads every row")

                    override suspend fun take(shortURLs: List<String>): List<URLDb> = super<URLDao>.take(shortURLs)
                }

            lookupOnly.take(listOf("https://short.url/a")) shouldBe listOf(row)

            dao.getAll() shouldBe emptyList()
        }

    @Test
    fun `take of more rows than one lookup holds keeps the insert order and the variable limit`() =
        runTest {
            val a = url("https://short.url/a")
            val b = url("https://short.url/b")
            listOf(b, a).forEach { dao.insertIfAbsent(it) }
            val limited =
                object : URLDao by dao {
                    override suspend fun getByShortURLs(shortURLs: List<String>): List<URLDb> = error("too many SQL variables")

                    override suspend fun take(shortURLs: List<String>): List<URLDb> = super<URLDao>.take(shortURLs)
                }

            limited.take(listOf(a.shortURL) + List(500) { "https://short.url/missing$it" } + b.shortURL) shouldBe listOf(b, a)

            dao.getAll() shouldBe emptyList()
        }

    @Test
    fun `insertAbsent adds only rows whose short url is not stored`() =
        runTest {
            val stored = url("https://short.url/a")
            val added = url("https://short.url/b")
            dao.insertIfAbsent(stored)

            dao.insertAbsent(listOf(stored.copy(title = "older"), added))

            dao.getAllByInsert() shouldBe listOf(stored, added)
        }

    // URLDao_Impl generates its own concrete override of each @Transaction default method, so the
    // interface's own default body is only reachable through a fake that doesn't override it.
    @Test
    fun `interface defaults of take and insertAbsent work row by row`() =
        runTest {
            val rows = mutableListOf(url("https://short.url/a"), url("https://short.url/b"), url("https://short.url/c"))
            val fakeDao =
                object : URLDao by dao {
                    override suspend fun getByShortURLs(shortURLs: List<String>): List<URLDb> = rows.filter { it.shortURL in shortURLs }

                    override suspend fun getAllByInsert(): List<URLDb> = rows.toList()

                    override suspend fun insertIfAbsent(url: URLDb): Long = if (rows.add(url)) 1 else -1

                    override suspend fun delete(shortURL: String) {
                        rows.removeAll { it.shortURL == shortURL }
                    }

                    override suspend fun take(shortURLs: List<String>): List<URLDb> = super<URLDao>.take(shortURLs)

                    override suspend fun insertAbsent(urls: List<URLDb>) = super<URLDao>.insertAbsent(urls)
                }

            val taken = fakeDao.take(listOf("https://short.url/c", "https://short.url/a"))

            taken.map { it.shortURL } shouldContainExactly listOf("https://short.url/a", "https://short.url/c")
            rows.map { it.shortURL } shouldContainExactly listOf("https://short.url/b")
            fakeDao.insertAbsent(taken)
            rows.map { it.shortURL } shouldContainExactly listOf("https://short.url/b", "https://short.url/a", "https://short.url/c")
        }

    @Test
    fun `deleteAll empties the table`() =
        runTest {
            dao.insertIfAbsent(url("https://short.url/a"))
            dao.insertIfAbsent(url("https://short.url/b"))

            dao.deleteAll()

            dao.getAll() shouldBe emptyList()
        }
}
