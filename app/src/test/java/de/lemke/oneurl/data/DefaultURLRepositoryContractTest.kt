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

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.lemke.oneurl.data.database.AppDatabase
import de.lemke.oneurl.data.database.URLDb
import io.kotest.matchers.shouldBe
import java.time.ZonedDateTime
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DefaultURLRepositoryContractTest : URLRepositoryContract() {
    private val database =
        Room
            .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCoroutineContext(dispatcher)
            .build()

    override fun createRepository(): URLRepository = DefaultURLRepository(database.urlDao())

    @Test
    fun `restoreURLs keeps the name of a provider this version does not know`() =
        runTest(dispatcher) {
            val dao = database.urlDao()
            val repository = createRepository()
            val row =
                URLDb(
                    shortURL = "https://new.example/a",
                    longURL = "https://example.com",
                    shortURLProvider = "a later provider",
                    favorite = true,
                    title = "title",
                    description = "description",
                    added = ZonedDateTime.parse("2026-10-27T10:00+01:00"),
                )
            dao.insertIfAbsent(row)

            repository.restoreURLs(repository.deleteURL(repository.getURL(row.shortURL)!!))

            dao.getAll() shouldBe listOf(row)
        }

    @After
    fun closeDatabase() {
        database.close()
    }
}
