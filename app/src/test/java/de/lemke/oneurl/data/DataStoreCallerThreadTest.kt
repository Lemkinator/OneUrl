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
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.Serializer
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** KSafe reads its DataStore with `runBlocking` on `Dispatchers.Default`, so a read must not need a thread of its caller to end. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DataStoreCallerThreadTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val onlyCallerThread = Executors.newSingleThreadExecutor()
    private val callers = CoroutineScope(onlyCallerThread.asCoroutineDispatcher() + SupervisorJob())
    private val storeThread = Executors.newSingleThreadExecutor()
    private val storeScope = CoroutineScope(storeThread.asCoroutineDispatcher() + SupervisorJob())
    private val serializer = PausedSerializer()

    @After
    fun stopThreads() {
        serializer.resume.countDown()
        callers.cancel()
        storeScope.cancel()
        onlyCallerThread.shutdownNow()
        storeThread.shutdownNow()
    }

    @Test
    fun `the first read ends while a second read blocks the only thread of its caller`() {
        val file = folder.newFile().apply { writeText("stored") }
        val store = DataStoreFactory.create(serializer = serializer, scope = storeScope, produceFile = { file })
        val threadTaken = CountDownLatch(1)

        val first = callers.async { store.data.first() }
        serializer.reading.awaitOrFail()
        val second =
            callers.async {
                threadTaken.countDown()
                runBlocking { store.data.first() }
            }
        threadTaken.awaitOrFail()
        serializer.resume.countDown()

        runBlocking { withTimeoutOrNull(10.seconds) { awaitAll(first, second) } } shouldBe listOf("stored", "stored")
    }

    private fun CountDownLatch.awaitOrFail() = check(await(10, TimeUnit.SECONDS)) { "The read did not get this far" }

    /** Stops inside the read of the file until [resume]. */
    private class PausedSerializer : Serializer<String> {
        val reading = CountDownLatch(1)
        val resume = CountDownLatch(1)

        override val defaultValue = ""

        override suspend fun readFrom(input: InputStream): String {
            reading.countDown()
            resume.await()
            return input.reader().readText()
        }

        override suspend fun writeTo(
            t: String,
            output: OutputStream,
        ) = output.write(t.encodeToByteArray())
    }
}
