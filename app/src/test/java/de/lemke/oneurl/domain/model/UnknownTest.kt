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

import android.app.Application
import de.lemke.oneurl.data.FakeVolleyQueue
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// android.util.Log touches a static native binding under the default unit-test "not mocked" stub
// jar, hence Robolectric here.
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class UnknownTest {
    private val queue = FakeVolleyQueue()
    private val unknown = Unknown()

    @Test
    fun `is not enabled`() {
        unknown.enabled.shouldBeFalse()
    }

    @Test
    fun `getCreateRequest reports Unknown once, never succeeds and returns no request`() {
        val errors = mutableListOf<GenerateURLError>()

        val request =
            unknown.getCreateRequest(
                queue,
                targetURL("https://example.com"),
                "alias",
                { fail("unexpected success") },
                errors::add,
            )

        errors shouldBe listOf(GenerateURLError.Unknown())
        request.shouldBeNull()
    }
}
