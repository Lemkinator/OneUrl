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

package de.lemke.oneurl.di

import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

class ClockModuleTest : ShouldSpec({
    val before = TimeZone.getDefault()

    afterTest { TimeZone.setDefault(before) }

    should("follow a change of the device's time zone") {
        TimeZone.setDefault(TimeZone.getTimeZone("Europe/Berlin"))
        val clock = ClockModule.provideClock()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))

        clock.zone shouldBe ZoneId.of("Asia/Tokyo")
    }

    should("give the current time") {
        Duration.between(ClockModule.provideClock().instant(), Instant.now()).abs().toMinutes() shouldBeLessThan 1L
    }

    should("keep a zone that is asked for") {
        ClockModule.provideClock().withZone(ZoneOffset.UTC).zone shouldBe ZoneOffset.UTC
    }
})
