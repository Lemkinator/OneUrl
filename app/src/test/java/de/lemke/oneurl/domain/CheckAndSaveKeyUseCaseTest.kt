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

package de.lemke.oneurl.domain

import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.FakeKeyCheckClient
import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.KeyCheck
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
class CheckAndSaveKeyUseCaseTest : ShouldSpec({
    val oldKey = checkNotNull(ApiKey.ofOrNull("old"))
    val newKey = checkNotNull(ApiKey.ofOrNull("new"))

    should("save a key that the service accepts") {
        val store = FakeApiKeyStore(oldKey)
        val client = FakeKeyCheckClient()
        val checkAndSaveKey = CheckAndSaveKeyUseCase(FakeNetworkMonitor(), client, store, UnconfinedTestDispatcher())

        checkAndSaveKey(KeyService.Tly, newKey) shouldBe KeySaveResult.Saved

        client.checked shouldBe listOf(KeyService.Tly to newKey)
        store.apiKey shouldBe newKey
    }

    should("keep the old key when the service does not accept the new one") {
        mapOf(
            KeyCheck.Unknown to KeySaveResult.UnknownKey,
            KeyCheck.NoAccess to KeySaveResult.NoAccess,
            KeyCheck.NoAnswer to KeySaveResult.NoAnswer,
        ).forEach { (check, expected) ->
            withClue(check) {
                val store = FakeApiKeyStore(oldKey)
                val client = FakeKeyCheckClient().apply { result = check }

                CheckAndSaveKeyUseCase(FakeNetworkMonitor(), client, store, UnconfinedTestDispatcher())(KeyService.Tly, newKey) shouldBe
                    expected

                store.apiKey shouldBe oldKey
            }
        }
    }

    should("send nothing without a connection") {
        val store = FakeApiKeyStore(oldKey)
        val client = FakeKeyCheckClient()

        CheckAndSaveKeyUseCase(
            FakeNetworkMonitor(online = false),
            client,
            store,
            UnconfinedTestDispatcher(),
        )(KeyService.Tly, newKey) shouldBe
            KeySaveResult.NoConnection

        client.checked shouldBe emptyList()
        store.apiKey shouldBe oldKey
    }

    should("report a store that cannot save") {
        val store = FakeApiKeyStore().apply { failing = true }

        CheckAndSaveKeyUseCase(
            FakeNetworkMonitor(),
            FakeKeyCheckClient(),
            store,
            UnconfinedTestDispatcher(),
        )(KeyService.Tly, newKey) shouldBe
            KeySaveResult.StoreFailed
    }
})
