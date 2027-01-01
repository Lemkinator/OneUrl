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
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class DefaultApiKeyStoreTest : ApiKeyStoreContract() {
    private val secrets = FakeSecretStore()

    override fun createStore(): ApiKeyStore = DefaultApiKeyStore(secrets)

    @Test
    fun `get returns no key for a blank stored text`() =
        runTest {
            secrets.put("tlyApiKey", "  ")

            createStore().get(KeyService.Tly) shouldBe StoredKey.None
        }

    @Test
    fun `set stores the token under the key name`() =
        runTest {
            createStore().set(KeyService.Tly, ApiKey.ofOrNull("abc123"))

            secrets.stored("tlyApiKey") shouldBe "abc123"
        }

    @Test
    fun `get reports the store as unavailable when the secret store fails`() =
        runTest {
            secrets.put("tlyApiKey", "abc123")
            secrets.failure = IllegalStateException("keystore unavailable")

            createStore().get(KeyService.Tly) shouldBe StoredKey.Unavailable
        }

    @Test
    fun `set leaves the stored key when the secret store fails`() =
        runTest {
            secrets.put("tlyApiKey", "abc123")
            secrets.failure = IllegalStateException("keystore unavailable")

            createStore().set(KeyService.Tly, ApiKey.ofOrNull("other")) shouldBe KeyWrite.Failed
            createStore().set(KeyService.Tly, null) shouldBe KeyWrite.Failed

            secrets.failure = null
            secrets.stored("tlyApiKey") shouldBe "abc123"
        }

    @Test
    fun `get reports the store as unavailable when the secret store throws a cancellation while the caller is active`() =
        runTest {
            secrets.failure = CancellationException("timed out")

            createStore().get(KeyService.Tly) shouldBe StoredKey.Unavailable
        }

    @Test
    fun `set fails when the secret store throws a cancellation while the caller is active`() =
        runTest {
            secrets.failure = CancellationException("timed out")

            createStore().set(KeyService.Tly, ApiKey.ofOrNull("abc123")) shouldBe KeyWrite.Failed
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
            var result: StoredKey? = null
            val job = launch { result = DefaultApiKeyStore(suspended).get(KeyService.Tly) }
            runCurrent()

            job.cancelAndJoin()

            result shouldBe null
        }

    @Test
    fun `observe emits the stored key and each change once`() =
        runTest {
            val store = createStore()
            store.observe(KeyService.Tly).test {
                awaitItem() shouldBe StoredKey.None

                store.set(KeyService.Tly, ApiKey.ofOrNull("first"))
                awaitItem() shouldBe keyOf("first")

                store.set(KeyService.Tly, ApiKey.ofOrNull("first"))
                store.set(KeyService.Tly, null)
                awaitItem() shouldBe StoredKey.None
            }
        }
}
