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

import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.lemke.commonutils.backup.core.BackupApp
import de.lemke.commonutils.backup.core.BackupEngine
import de.lemke.commonutils.backup.core.BackupFileExtension
import de.lemke.commonutils.backup.core.BackupReadResult
import de.lemke.commonutils.backup.core.ImportMode
import de.lemke.commonutils.backup.exportFiles
import de.lemke.commonutils.data.FakeSharedPreferences
import de.lemke.oneurl.data.DefaultURLRepository
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.FakePageTitleFetcher
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.FakeUrlhausClient
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.data.backup.RoomBackupTransaction
import de.lemke.oneurl.data.backup.UrlBackupSection
import de.lemke.oneurl.data.database.AppDatabase
import de.lemke.oneurl.data.database.URLDb
import de.lemke.oneurl.domain.AddURLUseCase
import de.lemke.oneurl.domain.CheckURLSafetyUseCase
import de.lemke.oneurl.domain.GetURLTitleUseCase
import de.lemke.oneurl.domain.GetURLUseCase
import de.lemke.oneurl.domain.ObserveServicesWithKeyUseCase
import de.lemke.oneurl.domain.ProcessLongURLUseCase
import de.lemke.oneurl.domain.ShortenURLUseCase
import de.lemke.oneurl.domain.generateURL.GenerateURLUseCase
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.VgdIsgd.Isgd
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class LongURLIdentityTest {
    private val testDispatcher = StandardTestDispatcher()
    private val scope = CoroutineScope(Job() + testDispatcher)
    private val database =
        Room
            .inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryCoroutineContext(testDispatcher)
            .build()
    private val repository = DefaultURLRepository(database.urlDao())
    private val section = UrlBackupSection(database.urlDao())
    private val engine =
        BackupEngine(
            setOf(section),
            RoomBackupTransaction(database),
            BackupApp("oneurl", 45, BackupFileExtension(".oneurl")),
            { "2026-10-27T14:30:00+01:00" },
        )
    private val shortURLClient = FakeShortURLClient().apply { results[Isgd] = GenerateURLResult.Success("https://is.gd/X") }
    private val seed =
        URLDb(
            shortURL = "https://is.gd/X",
            longURL = "example.com/a?b=1%26c=2",
            shortURLProvider = "is.gd",
            favorite = true,
            title = "Alt",
            description = "Rechnung",
            added = ZonedDateTime.of(2024, 1, 2, 3, 4, 5, 0, ZoneOffset.UTC),
        )

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun resetMainAndCloseDatabase() {
        scope.cancel()
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `a new install stores the real address and finds it again`() =
        runTest(testDispatcher) {
            val viewModel = newViewModel()

            viewModel.submit("example.com/a?b=1&c=2", "", "")
            advanceUntilIdle()
            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            stored().single().longURL shouldBe "https://example.com/a?b=1&c=2"

            viewModel.onOutcomeHandled(AddUrlOutcome.Saved)
            viewModel.submit("https://example.com/a?b=1&c=2", "", "")
            advanceUntilIdle()

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("https://is.gd/X")
            shortURLClient.created.size shouldBe 1
        }

    @Test
    fun `an update finds the row with an encoded ampersand and keeps it untouched`() =
        runTest(testDispatcher) {
            database.urlDao().insertIfAbsent(seed)
            val viewModel = newViewModel()

            viewModel.submit("example.com/a?b=1&c=2", "", "Neu")
            advanceUntilIdle()

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("https://is.gd/X")
            shortURLClient.created shouldBe emptyList()
            stored() shouldBe listOf(seed)
        }

    @Test
    fun `an update keeps the row when the lookup misses and the provider returns its short url`() =
        runTest(testDispatcher) {
            val slashed = seed.copy(longURL = "https://example.com/a/")
            database.urlDao().insertIfAbsent(slashed)
            val viewModel = newViewModel()

            viewModel.submit("https://example.com/a", "", "Neu")
            advanceUntilIdle()

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("https://is.gd/X")
            shortURLClient.created.size shouldBe 1
            stored() shouldBe listOf(slashed)
        }

    @Test
    fun `a restore brings back a row that the lookup still finds`() =
        runTest(testDispatcher) {
            database.urlDao().insertIfAbsent(seed)
            val ready = engine.read(engine.exportFiles().toMutableMap())
            ready.shouldBeInstanceOf<BackupReadResult.Ready>()
            section.clear()

            engine
                .restore(ready, ImportMode.MERGE)
                .sections
                .single()
                .added shouldBe 1
            val viewModel = newViewModel()
            viewModel.submit("example.com/a?b=1&c=2", "", "Neu")
            advanceUntilIdle()

            viewModel.outcome.value shouldBe AddUrlOutcome.AlreadyShortened("https://is.gd/X")
            shortURLClient.created shouldBe emptyList()
            stored() shouldBe listOf(seed)
        }

    @Test
    fun `a stored row with tracking stays untouched and its link gets a new clean entry`() =
        runTest(testDispatcher) {
            val tracked = seed.copy(longURL = "https://example.com/a?utm_source=x&id=5")
            database.urlDao().insertIfAbsent(tracked)
            shortURLClient.results[Isgd] = GenerateURLResult.Success("https://is.gd/Y")
            val viewModel = newViewModel()

            viewModel.submit("https://example.com/a?utm_source=x&id=5", "", "")
            advanceUntilIdle()

            viewModel.outcome.value shouldBe AddUrlOutcome.Saved
            val rows = stored().associateBy { it.shortURL }
            rows["https://is.gd/X"] shouldBe tracked
            rows["https://is.gd/Y"]?.longURL shouldBe "https://example.com/a?id=5"
            rows.size shouldBe 2
        }

    private suspend fun stored(): List<URLDb> =
        database
            .urlDao()
            .getAll()
            .map { it.copy(added = it.added.withZoneSameInstant(ZoneOffset.UTC)) }

    private fun newViewModel(): AddURLViewModel {
        val apiKeys = FakeApiKeyStore()
        val pageTitleFetcher = FakePageTitleFetcher()
        val generateURL =
            GenerateURLUseCase(FakeNetworkMonitor(), CheckURLSafetyUseCase(FakeUrlhausClient()), shortURLClient, apiKeys, testDispatcher)
        val userSettings = UserSettings(FakeSharedPreferences(), scope)
        return AddURLViewModel(
            SavedStateHandle(),
            userSettings,
            ShortenURLUseCase(
                GetURLUseCase(repository, testDispatcher),
                GetURLTitleUseCase(pageTitleFetcher),
                generateURL,
                AddURLUseCase(repository, testDispatcher),
            ),
            ProcessLongURLUseCase(userSettings),
            ListMessages(),
            ObserveServicesWithKeyUseCase(apiKeys),
        )
    }
}
