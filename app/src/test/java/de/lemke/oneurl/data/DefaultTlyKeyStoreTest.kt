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
import de.lemke.oneurl.domain.model.TlyApiKey
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class DefaultTlyKeyStoreTest : TlyKeyStoreContract() {
    private val secrets = FakeSecretStore()

    override fun createStore(): TlyKeyStore = DefaultTlyKeyStore(secrets)

    @Test
    fun `get returns no key for a blank stored text`() =
        runTest {
            secrets.put("tlyApiKey", "  ")

            createStore().get() shouldBe StoredTlyKey.None
        }

    @Test
    fun `set stores the token under the key name`() =
        runTest {
            createStore().set(TlyApiKey.ofOrNull("abc123"))

            secrets.stored("tlyApiKey") shouldBe "abc123"
        }

    @Test
    fun `get reports the store as unavailable when the secret store fails`() =
        runTest {
            secrets.put("tlyApiKey", "abc123")
            secrets.failure = IllegalStateException("keystore unavailable")

            createStore().get() shouldBe StoredTlyKey.Unavailable
        }

    @Test
    fun `set leaves the stored key when the secret store fails`() =
        runTest {
            secrets.put("tlyApiKey", "abc123")
            secrets.failure = IllegalStateException("keystore unavailable")

            createStore().set(TlyApiKey.ofOrNull("other")) shouldBe TlyKeyWrite.Failed
            createStore().set(null) shouldBe TlyKeyWrite.Failed

            secrets.failure = null
            secrets.stored("tlyApiKey") shouldBe "abc123"
        }

    @Test
    fun `get reports the store as unavailable when the secret store throws a cancellation while the caller is active`() =
        runTest {
            secrets.failure = CancellationException("timed out")

            createStore().get() shouldBe StoredTlyKey.Unavailable
        }

    @Test
    fun `set fails when the secret store throws a cancellation while the caller is active`() =
        runTest {
            secrets.failure = CancellationException("timed out")

            createStore().set(TlyApiKey.ofOrNull("abc123")) shouldBe TlyKeyWrite.Failed
        }

    @Test
    fun `get does not return a result when the caller is cancelled`() =
        runTest {
            val suspended =
                object : SecretStore {
                    override suspend fun get(key: String): String? = awaitCancellation()

                    override suspend fun put(
                        key: String,
                        value: String,
                    ) = awaitCancellation()

                    override suspend fun delete(key: String) = awaitCancellation()
                }
            var result: StoredTlyKey? = null
            val job = launch { result = DefaultTlyKeyStore(suspended).get() }
            runCurrent()

            job.cancelAndJoin()

            result shouldBe null
        }
}
