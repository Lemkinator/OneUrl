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
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.lemke.oneurl.data.FakeVolleyQueue
import de.lemke.oneurl.domain.testUrl
import de.lemke.oneurl.ui.ProviderTag
import de.lemke.oneurl.ui.tags
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import java.util.Locale
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What the provider page promises about a service matches what the app does with it. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class ProviderFeatureTest {
    private val providers = ShortURLProviderCompanion.providersFor(Locale.GERMAN)

    @Test
    fun `a service has the statistics feature exactly when the app shows a statistics page or a visit count`() {
        providers.forEach { provider ->
            withClue(provider.name) {
                val queue = FakeVolleyQueue()
                val shortURL = "${provider.baseURL}/abc"
                provider.getURLClickCount(queue, testUrl(shortURL = shortURL, provider = provider)) {}

                (ProviderFeature.Statistics in provider.features) shouldBe
                    (queue.added.isNotEmpty() || provider.getAnalyticsURL(shortURL) != null)
            }
        }
    }

    @Test
    fun `exactly da_gd, v_gd and murl show a page before the target`() {
        providers.filter { ProviderFeature.PreviewPage in it.features } shouldBe listOf(VgdIsgd.Vgd, Dagd, Murl)
    }

    @Test
    fun `tags keep their order`() {
        Dagd.tags(emptySet()) shouldBe listOf(ProviderTag.PreviewPage, ProviderTag.OwnAlias, ProviderTag.Statistics)
        Spoome.Emoji.tags(emptySet()) shouldBe listOf(ProviderTag.EmojisOnly, ProviderTag.OwnAlias, ProviderTag.Statistics)
        Tly.Jpegly.tags(emptySet()) shouldBe listOf(ProviderTag.KeyMissing)
        Tly.Jpegly.tags(setOf(KeyService.Tly)) shouldBe listOf(ProviderTag.KeyReady)
    }
}
