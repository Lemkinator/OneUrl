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
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private const val LINK = "https://spoo.me/abc"

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class FileStatisticsStoreTest : StatisticsStoreContract() {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val folder = File(context.cacheDir, "statistics")

    override fun createStore(): StatisticsStore = FileStatisticsStore(context, UnconfinedTestDispatcher())

    private suspend fun readAfterReplacing(
        old: String,
        new: String,
    ) = createStore().run {
        write(LINK, full)
        val file = folder.listFiles().orEmpty().single()
        file.writeText(file.readText().replace(old, new))
        read(LINK)
    }

    @Test
    fun `a file name does not tell the link`() =
        runTest {
            createStore().write("https://spoo.me/abc", full)

            val file = folder.listFiles().orEmpty().single()
            file.name shouldNotContain "abc."
            file.readText() shouldNotContain "spoo.me"
        }

    @Test
    fun `a file that is no JSON counts as no statistics`() = runTest { readAfterReplacing("{", "") shouldBe null }

    @Test
    fun `a file without a needed value counts as no statistics`() =
        runTest {
            readAfterReplacing("total", "sum") shouldBe null
            readAfterReplacing("count\"", "sum\"") shouldBe null
            readAfterReplacing("lastDay", "day") shouldBe null
        }

    @Test
    fun `a file with an unreadable time counts as no statistics`() = runTest { readAfterReplacing("2027-", "x") shouldBe null }

    @Test
    fun `a value of a later app version is ignored`() = runTest { readAfterReplacing("\"total\"", """"later":1,"total"""") shouldBe full }

    @Test
    fun `an unreadable path counts as no statistics`() =
        runTest {
            val store = createStore()
            store.write(LINK, full)
            val file = folder.listFiles().orEmpty().single()
            file.delete()
            file.mkdir()

            store.read(LINK) shouldBe null
        }

    @Test
    fun `a write that fails keeps the app running`() =
        runTest {
            folder.writeText("a file where the folder belongs")
            val store = createStore()

            store.write(LINK, full)

            store.read(LINK) shouldBe null
        }
}
