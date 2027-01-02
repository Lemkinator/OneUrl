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

package de.lemke.oneurl.ui

import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe

class AddButtonPlacementTest : ShouldSpec({
    context("the pill is 245dp wide") {
        listOf(
            359f to AddButtonPlacement(end = 24f, bottom = 76f, spaceBelowLinks = 72f),
            388f to AddButtonPlacement(end = 24f, bottom = 76f, spaceBelowLinks = 72f),
            389f to AddButtonPlacement(end = 8f, bottom = 14f, spaceBelowLinks = 0f),
            393f to AddButtonPlacement(end = 9f, bottom = 14f, spaceBelowLinks = 0f),
            411f to AddButtonPlacement(end = 13.5f, bottom = 14f, spaceBelowLinks = 0f),
            600f to AddButtonPlacement(end = 24f, bottom = 14f, spaceBelowLinks = 0f),
        ).forEach { (pageWidth, placement) ->
            should("give $placement on a page of $pageWidth dp") {
                AddButtonPlacement.of(pageWidth, pillWidth = 245f, pillTop = 68f) shouldBe placement
            }
        }
    }

    should("put the button beside the wider landscape pill") {
        AddButtonPlacement.of(pageWidth = 960f, pillWidth = 341f, pillTop = 68f) shouldBe
            AddButtonPlacement(end = 24f, bottom = 14f, spaceBelowLinks = 0f)
    }

    should("tell where the top edge of the button is") {
        AddButtonPlacement(end = 24f, bottom = 14f, spaceBelowLinks = 0f).top shouldBe 70f
    }
})
