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

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager.MATCH_DEFAULT_ONLY
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class FileTapFilterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun isOffered(
        address: String,
        type: String,
    ): Boolean {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(address), type)
        return offersMainActivity(view)
    }

    private fun isOfferedForShare(type: String): Boolean = offersMainActivity(Intent(Intent.ACTION_SEND).setType(type))

    private fun offersMainActivity(intent: Intent): Boolean =
        context.packageManager
            .queryIntentActivities(intent.setPackage(context.packageName), MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.name == MainActivity::class.java.name }

    @Test
    fun `the app is offered for a file of unknown type`() {
        isOffered("content://files/document/42", "application/octet-stream") shouldBe true
    }

    @Test
    fun `the app is not offered for a file of a known type`() {
        isOffered("content://files/document/42", "image/jpeg") shouldBe false
        isOffered("content://files/document/42", "application/pdf") shouldBe false
        isOffered("content://files/document/42", "application/zip") shouldBe false
    }

    @Test
    fun `the app is not offered for a file address`() {
        isOffered("file:///sdcard/Download/a.oneurl", "application/octet-stream") shouldBe false
    }

    @Test
    fun `the app is offered for a shared file of unknown type only`() {
        isOfferedForShare("application/octet-stream") shouldBe true
        isOfferedForShare("image/jpeg") shouldBe false
        isOfferedForShare("application/pdf") shouldBe false
        isOfferedForShare("application/zip") shouldBe false
    }

    @Test
    fun `the app is not offered for several shared files`() {
        val share = Intent(Intent.ACTION_SEND_MULTIPLE).setType("application/octet-stream")
        offersMainActivity(share) shouldBe false
    }
}
