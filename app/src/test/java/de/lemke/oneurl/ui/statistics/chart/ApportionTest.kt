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

package de.lemke.oneurl.ui.statistics.chart

import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe

class ApportionTest : ShouldSpec(
    {
        should("raise every small size and take the excess from the large one") {
            apportion(listOf(1f, 1f, 11f, 87f), least = 10f) shouldBe listOf(10f, 10f, 10f, 70f)
        }

        should("outgrow a sum that cannot hold the least for each") {
            apportion(listOf(1f, 1f), least = 5f) shouldBe listOf(5f, 5f)
        }
    },
)
