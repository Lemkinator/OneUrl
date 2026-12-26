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

package de.lemke.oneurl

import android.app.Application
import android.content.Context
import android.content.pm.ComponentInfo
import android.content.pm.PackageManager.GET_ACTIVITIES
import android.content.pm.PackageManager.GET_PROVIDERS
import android.content.pm.PackageManager.GET_RECEIVERS
import android.content.pm.PackageManager.GET_SERVICES
import android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS
import androidx.test.core.app.ApplicationProvider
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class ManifestComponentsTest {
    @Test
    fun `the app declares no component of ML Kit, Google datatransport or the camera library`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val flags = GET_ACTIVITIES or GET_PROVIDERS or GET_RECEIVERS or GET_SERVICES or MATCH_DISABLED_COMPONENTS
        val manifest = context.packageManager.getPackageInfo(context.packageName, flags)
        val components =
            listOf<Array<out ComponentInfo>?>(manifest.activities, manifest.providers, manifest.receivers, manifest.services)
                .flatMap { it.orEmpty().asList() }
                .map { it.name }

        components shouldContain "androidx.core.content.FileProvider"
        components
            .filter { name ->
                listOf("com.google.mlkit.", "com.google.android.datatransport.", "androidx.camera.").any(name::startsWith)
            }.shouldBeEmpty()
    }
}
