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

import app.cash.turbine.test
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first

class ObserveServicesWithKeyUseCaseTest : ShouldSpec({
    should("follow the stored keys") {
        val store = FakeApiKeyStore()

        ObserveServicesWithKeyUseCase(store)().test {
            awaitItem() shouldBe emptySet()

            store.set(KeyService.Tly, ApiKey.ofOrNull("abc123"))
            awaitItem() shouldBe setOf(KeyService.Tly)

            store.set(KeyService.Tly, null)
            awaitItem() shouldBe emptySet()
        }
    }

    should("count an unreadable key as missing") {
        val store = FakeApiKeyStore(ApiKey.ofOrNull("abc123")).apply { failing = true }

        ObserveServicesWithKeyUseCase(store)().first() shouldBe emptySet()
    }
})
