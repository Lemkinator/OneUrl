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
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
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
    fun `getURL by provider and longURL returns only matching rows`() =
        runTest {
            val matching = url("https://short.url/a", longURL = "https://match.com", provider = "da.gd")
            dao.insertIfAbsent(matching)
            dao.insertIfAbsent(url("https://short.url/b", longURL = "https://other.com", provider = "da.gd"))
            dao.insertIfAbsent(url("https://short.url/c", longURL = "https://match.com", provider = "is.gd"))

            dao.getURL("da.gd", "https://match.com") shouldBe listOf(matching)
        }

    @Test
    fun `getURL by provider and longURL returns the newest row first`() =
        runTest {
            dao.insertIfAbsent(url("https://short.url/first", longURL = "https://match.com"))
            dao.insertIfAbsent(url("https://short.url/second", longURL = "https://match.com"))
            dao.insertIfAbsent(url("https://short.url/third", longURL = "https://match.com"))

            dao.getURL("da.gd", "https://match.com").map { it.shortURL } shouldBe
                listOf("https://short.url/third", "https://short.url/second", "https://short.url/first")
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
    fun `delete by list removes every given row`() =
        runTest {
            val kept = url("https://short.url/keep")
            val removed = listOf(url("https://short.url/a"), url("https://short.url/b"))
            dao.insertIfAbsent(kept)
            removed.forEach { dao.insertIfAbsent(it) }

            dao.delete(removed)

            dao.getAll() shouldBe listOf(kept)
        }

    // URLDao_Impl generates its own concrete override of delete(List<URLDb>) (Room special-cases
    // @Transaction default methods), so the interface's own default body is only reachable through
    // a fake that doesn't override it.
    @Test
    fun `interface default delete by list delegates to per-url delete`() =
        runTest {
            val deleted = mutableListOf<String>()
            val fakeDao =
                object : URLDao {
                    override suspend fun insertIfAbsent(url: URLDb): Long = 0L

                    override suspend fun insertAll(urls: List<URLDb>) = Unit

                    override suspend fun getURL(shortURL: String): URLDb? = null

                    override suspend fun getByShortURLs(shortURLs: List<String>): List<URLDb> = emptyList()

                    override suspend fun getURL(
                        shortURLProvider: String,
                        longURL: String,
                    ): List<URLDb> = emptyList()

                    override suspend fun getAll(): List<URLDb> = emptyList()

                    override fun observeAll(): Flow<List<URLDb>> = emptyFlow()

                    override suspend fun update(url: URLDb) = Unit

                    override suspend fun setFavorite(
                        shortURL: String,
                        favorite: Boolean,
                    ) = Unit

                    override suspend fun updateMultiple(urls: List<URLDb>) = Unit

                    override suspend fun delete(shortURL: String) {
                        deleted += shortURL
                    }

                    override suspend fun deleteAll() = Unit
                }
            val urls = listOf(url("https://short.url/a"), url("https://short.url/b"))

            fakeDao.delete(urls)

            deleted shouldContainExactly urls.map { it.shortURL }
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
