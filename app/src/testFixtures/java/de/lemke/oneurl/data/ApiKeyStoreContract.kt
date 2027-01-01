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

import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Behavior every [ApiKeyStore] must show. */
abstract class ApiKeyStoreContract {
    protected abstract fun createStore(): ApiKeyStore

    protected fun keyOf(text: String) = StoredKey.Key(requireNotNull(ApiKey.ofOrNull(text)))

    @Test
    fun getReturnsNullBeforeAKeyWasStored() =
        runTest {
            createStore().get(KeyService.Tly) shouldBe StoredKey.None
        }

    @Test
    fun getReturnsTheStoredKey() =
        runTest {
            val store = createStore()

            store.set(KeyService.Tly, ApiKey.ofOrNull("abc123")) shouldBe KeyWrite.Saved

            store.get(KeyService.Tly) shouldBe keyOf("abc123")
        }

    @Test
    fun setReplacesTheStoredKey() =
        runTest {
            val store = createStore()
            store.set(KeyService.Tly, ApiKey.ofOrNull("first")) shouldBe KeyWrite.Saved

            store.set(KeyService.Tly, ApiKey.ofOrNull("second")) shouldBe KeyWrite.Saved

            store.get(KeyService.Tly) shouldBe keyOf("second")
        }

    @Test
    fun setNullRemovesTheStoredKey() =
        runTest {
            val store = createStore()
            store.set(KeyService.Tly, ApiKey.ofOrNull("abc123")) shouldBe KeyWrite.Saved

            store.set(KeyService.Tly, null) shouldBe KeyWrite.Saved

            store.get(KeyService.Tly) shouldBe StoredKey.None
        }

    @Test
    fun observeFollowsAChange() =
        runTest {
            val store = createStore()
            val changed = async(start = CoroutineStart.UNDISPATCHED) { store.observe(KeyService.Tly).first { it != StoredKey.None } }

            store.set(KeyService.Tly, ApiKey.ofOrNull("abc123")) shouldBe KeyWrite.Saved

            changed.await() shouldBe keyOf("abc123")
        }
}
