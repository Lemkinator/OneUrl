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

package de.lemke.oneurl.data.backup

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.lemke.commonutils.backup.BackupResult
import de.lemke.commonutils.backup.BackupState
import de.lemke.commonutils.backup.BackupStateHolder
import de.lemke.commonutils.backup.DefaultBackupDocuments
import de.lemke.commonutils.backup.core.ImportMode
import de.lemke.commonutils.di.CommonUtilsBackupModule
import de.lemke.commonutils.ui.utils.DocumentPick
import de.lemke.oneurl.BuildConfig
import de.lemke.oneurl.data.database.AppDatabase
import de.lemke.oneurl.data.database.URLDb
import de.lemke.oneurl.di.BackupModule
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.types.shouldBeInstanceOf
import java.io.File
import java.time.ZonedDateTime
import java.util.Optional
import java.util.TimeZone
import java.util.zip.ZipFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val GOLDEN_FILE = "backup/golden.oneurl"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class UrlBackupGoldenFileTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val target = File.createTempFile("golden-export", ".oneurl")
    private val database =
        Room
            .inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    private val holder =
        BackupStateHolder(
            scope,
            CommonUtilsBackupModule.engine(
                setOf(UrlBackupSection(database.urlDao())),
                RoomBackupTransaction(database),
                BackupModule.provideBackupApp(),
                Optional.empty(),
            ),
            DefaultBackupDocuments(context, dispatcher),
            dispatcher,
        )
    private val originalZone = TimeZone.getDefault()
    private val createdAtValue = Regex("""(?<="createdAt":")[^"]*""")
    private val appVersionCodeValue = Regex("""(?<="appVersionCode":)\d+""")

    @Before
    fun useBerlinZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalZone)
        scope.cancel()
        database.close()
        target.delete()
    }

    private fun goldenFile(): File = File(checkNotNull(javaClass.classLoader?.getResource(GOLDEN_FILE)).toURI())

    private suspend fun settled(): BackupState = holder.state.first { it != BackupState.Working }

    private suspend fun export(file: File) {
        database.urlDao().insertAll(fixedRows())
        holder.export("OneURL")
        holder.onExportTargetPicked(DocumentPick.Created(Uri.fromFile(file)))
        settled() shouldBe BackupState.Result(BackupResult.Exported)
    }

    private fun zipContent(file: File): Map<String, String> =
        ZipFile(file).use { zip ->
            zip.entries().toList().associate { it.name to zip.getInputStream(it).readBytes().decodeToString() }
        }

    private fun stableManifest(manifest: String): String = manifest.replace(createdAtValue, "*").replace(appVersionCodeValue, "*")

    @Test
    fun `the golden file imports as the urls it was written from`(): Unit =
        runBlocking {
            holder.import()
            holder.onImportFilePicked(Uri.fromFile(goldenFile()))
            val preview = settled().shouldBeInstanceOf<BackupState.Preview>().preview
            preview.sections.map { Triple(it.id, it.entries, it.skipped) } shouldBe listOf(Triple("urls", 6, 0))
            preview.skippedSections shouldBe emptyList()

            holder.restore(ImportMode.MERGE)
            settled().shouldBeInstanceOf<BackupState.Result>().result.shouldBeInstanceOf<BackupResult.Restored>()

            database.urlDao().getAll() shouldBe expectedRows()
        }

    @Test
    fun `an export of the same urls writes the content of the golden file`(): Unit =
        runBlocking {
            export(target)

            val written = zipContent(target)
            val golden = zipContent(goldenFile())
            written.keys shouldBe setOf("manifest.json", "sections/urls.json")
            golden.keys shouldBe written.keys
            written.getValue("sections/urls.json") shouldBe golden.getValue("sections/urls.json")

            val manifest = written.getValue("manifest.json")
            val createdAt = checkNotNull(createdAtValue.find(manifest)).value
            createdAt shouldMatch Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(Z|[+-]\d{2}:\d{2})""")
            checkNotNull(appVersionCodeValue.find(manifest)).value shouldBe BuildConfig.VERSION_CODE.toString()
            stableManifest(manifest) shouldBe stableManifest(golden.getValue("manifest.json"))
        }
}

private const val ZERO_WIDTH_URL = "https://owo.vc/\u200b\u200c\u200d"
private const val NON_ASCII_TITLE = "Grüße aus Köln – 漢字 🧩"
private const val MULTI_LINE_DESCRIPTION = """Zeile 1
Zeile 2: "ü" € \ /"""
private const val QUERY_URL = "https://example.com/straße?a=1&b=%26c"

private fun fixedRows(): List<URLDb> =
    listOf(
        URLDb(
            "https://da.gd/abc",
            QUERY_URL,
            "da.gd",
            true,
            NON_ASCII_TITLE,
            MULTI_LINE_DESCRIPTION,
            ZonedDateTime.parse("2026-10-27T14:30:00+01:00[Europe/Berlin]"),
        ),
        URLDb(
            "https://is.gd/xyz",
            "https://example.com/b",
            "is.gd",
            false,
            "",
            "",
            ZonedDateTime.parse("2026-06-15T09:05:07.123+02:00[Europe/Berlin]"),
        ),
        URLDb(
            "https://gg.gg/old",
            "https://example.com/c",
            "gg.gg",
            false,
            "gg",
            "",
            ZonedDateTime.parse("2024-03-01T23:15:00+09:00[Asia/Tokyo]"),
        ),
        URLDb(ZERO_WIDTH_URL, "https://example.com/d", "owo.vc (zws)", true, "", "zws", ZonedDateTime.parse("2023-12-31T23:59:59Z[UTC]")),
        URLDb(
            "https://bit.ly/e",
            "https://example.com/e",
            "t.ly (bit.ly)",
            false,
            "bitly",
            "",
            ZonedDateTime.parse("2025-07-04T08:00:00-04:00[America/New_York]"),
        ),
        URLDb(
            "https://gone.example/q",
            "https://example.com/f",
            "gone.example",
            false,
            "",
            "",
            ZonedDateTime.parse("2025-02-28T12:00:00+05:30[Asia/Kolkata]"),
        ),
    )

private fun expectedRows(): List<URLDb> =
    listOf(
        URLDb(
            "https://da.gd/abc",
            "https://example.com/straße?a=1&b=%26c",
            "da.gd",
            true,
            "Grüße aus Köln – 漢字 🧩",
            """Zeile 1
Zeile 2: "ü" € \ /""",
            ZonedDateTime.parse("2026-10-27T14:30:00+01:00[Europe/Berlin]"),
        ),
        URLDb(
            "https://is.gd/xyz",
            "https://example.com/b",
            "is.gd",
            false,
            "",
            "",
            ZonedDateTime.parse("2026-06-15T09:05:07.123+02:00[Europe/Berlin]"),
        ),
        URLDb(
            "https://gg.gg/old",
            "https://example.com/c",
            "gg.gg",
            false,
            "gg",
            "",
            ZonedDateTime.parse("2024-03-01T15:15:00+01:00[Europe/Berlin]"),
        ),
        URLDb(
            "https://owo.vc/\u200b\u200c\u200d",
            "https://example.com/d",
            "owo.vc (zws)",
            true,
            "",
            "zws",
            ZonedDateTime.parse("2024-01-01T00:59:59+01:00[Europe/Berlin]"),
        ),
        URLDb(
            "https://bit.ly/e",
            "https://example.com/e",
            "t.ly (bit.ly)",
            false,
            "bitly",
            "",
            ZonedDateTime.parse("2025-07-04T14:00:00+02:00[Europe/Berlin]"),
        ),
        URLDb(
            "https://gone.example/q",
            "https://example.com/f",
            "gone.example",
            false,
            "",
            "",
            ZonedDateTime.parse("2025-02-28T07:30:00+01:00[Europe/Berlin]"),
        ),
    )
