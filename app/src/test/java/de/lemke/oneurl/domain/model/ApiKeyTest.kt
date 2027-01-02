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

package de.lemke.oneurl.domain.model

import io.kotest.matchers.shouldBe
import org.junit.Test

class ApiKeyTest {
    @Test
    fun `ofOrNull keeps the token of a plain key`() {
        ApiKey.ofOrNull("abc123")?.token shouldBe "abc123"
    }

    @Test
    fun `ofOrNull trims surrounding whitespace`() {
        ApiKey.ofOrNull("  abc123\n")?.token shouldBe "abc123"
    }

    @Test
    fun `ofOrNull returns null for an empty text`() {
        ApiKey.ofOrNull("") shouldBe null
    }

    @Test
    fun `ofOrNull returns null for a blank text`() {
        ApiKey.ofOrNull(" \t\n") shouldBe null
    }

    @Test
    fun `toString hides the token`() {
        ApiKey.ofOrNull("abc123").toString() shouldBe "ApiKey(****)"
    }

    @Test
    fun `ending shows the last four characters of a long key`() {
        ApiKey.ofOrNull("0123456789ab3f9a")?.ending shouldBe "3f9a"
    }

    @Test
    fun `ending shows nothing of a short key`() {
        ApiKey.ofOrNull("0123456789a3f9a")?.ending shouldBe ""
    }
}
