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
import android.content.pm.PackageManager.GET_PROVIDERS
import android.content.pm.PackageManager.GET_SERVICES
import android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.assertions.withClue
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class ManifestComponentsTest {
    @Test
    fun `the app and its libraries declare only known providers and services`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val flags = GET_PROVIDERS or GET_SERVICES or MATCH_DISABLED_COMPONENTS
        val manifest = context.packageManager.getPackageInfo(context.packageName, flags)
        val components = manifest.providers.orEmpty().map { it.name } + manifest.services.orEmpty().map { it.name }

        withClue(
            "The background parts of the libraries changed. Android's backup takes the files they store. If the app does not " +
                "need a new part (ML Kit, camera), remove its dependency. If it stores no secret and little data, add its name here. " +
                "Otherwise add an exclude rule to the backup rules first. If a name is gone, delete it here.",
        ) {
            components.shouldContainExactlyInAnyOrder(
                "androidx.core.content.FileProvider",
                "androidx.room.MultiInstanceInvalidationService",
                "androidx.startup.InitializationProvider",
                "de.lemke.commonutils.ui.utils.ColorOnPrimaryProvider",
                "leakcanary.internal.LeakCanaryFileProvider",
                "leakcanary.internal.MainProcessAppWatcherInstaller",
                "leakcanary.internal.PlumberInstaller",
            )
        }
    }
}
