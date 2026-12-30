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

package de.lemke.oneurl

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.lemke.oneurl.data.database.URLDb
import de.lemke.oneurl.di.PersistenceModule
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.longs.shouldBeInRange
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private val neverBackedUp = setOf("cache", "code_cache", "no_backup")

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class BackupSizeTest {
    @Test
    fun `ten thousand links stay below 10 MB`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val database = PersistenceModule.provideAppDatabase(context)
            val firstAdded = ZonedDateTime.of(2012, 1, 1, 8, 15, 30, 123_000_000, ZoneId.of("Europe/Berlin"))

            database.urlDao().insertAll(
                List(10_000) { index ->
                    URLDb(
                        shortURL = "https://da.gd/" + index.toString().padStart(10, '0'),
                        longURL = "https://example.com/".padEnd(300, 'a'),
                        shortURLProvider = "da.gd",
                        favorite = false,
                        title = "t".repeat(80),
                        description = "d".repeat(100),
                        added = firstAdded.plusHours(12L * index),
                    )
                },
            )
            database.urlDao().getAll() shouldHaveSize 10_000
            database.close()

            context.backedUpBytes() shouldBeInRange 5_000_000L..10_000_000L
        }

    private fun Context.backedUpBytes(): Long =
        dataDir
            .walkTopDown()
            .onEnter { it.name !in neverBackedUp }
            .filter { it.isFile }
            .sumOf { it.length() }
}
