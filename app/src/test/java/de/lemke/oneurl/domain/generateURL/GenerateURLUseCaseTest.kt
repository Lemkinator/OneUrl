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

package de.lemke.oneurl.domain.generateURL

import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.FakeShortURLClient.Create
import de.lemke.oneurl.data.FakeUrlhausClient
import de.lemke.oneurl.domain.CheckURLSafetyUseCase
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.KeyService
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.domain.model.UrlhausResult
import de.lemke.oneurl.domain.model.Zwsim
import de.lemke.oneurl.domain.model.targetURL
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

@OptIn(ExperimentalCoroutinesApi::class)
class GenerateURLUseCaseTest : ShouldSpec(
    {
        lateinit var networkMonitor: FakeNetworkMonitor
        lateinit var urlhausClient: FakeUrlhausClient
        lateinit var shortURLClient: FakeShortURLClient
        lateinit var apiKeys: FakeApiKeyStore
        lateinit var generateURL: GenerateURLUseCase

        beforeTest {
            networkMonitor = FakeNetworkMonitor()
            urlhausClient = FakeUrlhausClient()
            shortURLClient = FakeShortURLClient()
            apiKeys = FakeApiKeyStore()
            generateURL =
                GenerateURLUseCase(
                    networkMonitor,
                    CheckURLSafetyUseCase(urlhausClient),
                    shortURLClient,
                    apiKeys,
                    UnconfinedTestDispatcher(),
                )
        }

        should("fail with KeyMissing for a service without its key and send the link nowhere") {
            val progress = mutableListOf<Int>()

            val result = generateURL(Tly.Default, targetURL("https://example.com"), "", progress::add) {}

            result shouldBe GenerateURLResult.Failure(GenerateURLError.KeyMissing(KeyService.Tly))
            progress shouldBe emptyList()
            urlhausClient.checked shouldBe emptyList()
            shortURLClient.created shouldBe emptyList()
        }

        should("shorten through a service whose key is stored") {
            apiKeys.apiKey = ApiKey.ofOrNull("abc123")
            shortURLClient.results[Tly.Default] = GenerateURLResult.Success("https://t.ly/xyz")

            generateURL(Tly.Default, targetURL("https://example.com"), "", {}) {} shouldBe GenerateURLResult.Success("https://t.ly/xyz")
        }

        should("fail with NoInternet without validated internet and check nothing else") {
            networkMonitor.online = false
            val progress = mutableListOf<Int>()

            val result = generateURL(Dagd, targetURL("https://example.com"), "alias", progress::add) {}

            result shouldBe GenerateURLResult.Failure(GenerateURLError.NoInternet)
            progress shouldBe listOf(R.string.checking_internet)
            urlhausClient.checked shouldBe emptyList()
            shortURLClient.created shouldBe emptyList()
        }

        should("fail with BlacklistedURL when URLhaus lists the url") {
            urlhausClient.results["https://example.com"] = UrlhausResult.Blacklisted("blacklisted", "urlhaus-link", "vt-link")
            val progress = mutableListOf<Int>()

            val result = generateURL(Dagd, targetURL("https://example.com"), "alias", progress::add) {}

            result shouldBe GenerateURLResult.Failure(GenerateURLError.BlacklistedURL("blacklisted", "urlhaus-link", "vt-link"))
            progress shouldBe listOf(R.string.checking_internet, R.string.checking_url)
            shortURLClient.created shouldBe emptyList()
        }

        should("check and shorten the url as given and report each step") {
            shortURLClient.results[Dagd] = GenerateURLResult.Success("https://da.gd/xyz")
            val progress = mutableListOf<Int>()

            val result = generateURL(Dagd, targetURL("https://example.com"), "alias", progress::add) {}

            result shouldBe GenerateURLResult.Success("https://da.gd/xyz")
            progress shouldBe listOf(R.string.checking_internet, R.string.checking_url, R.string.generating_url)
            urlhausClient.checked shouldBe listOf("https://example.com")
            shortURLClient.created shouldBe listOf(Create(Dagd, "https://example.com", "alias"))
        }

        should("fail with URLTooLong above the 500 characters of zws.im before anything is checked or sent") {
            val progress = mutableListOf<Int>()

            val result = generateURL(Zwsim, targetURL("https://example.com/".padEnd(501, 'a')), "", progress::add) {}

            result shouldBe GenerateURLResult.Failure(GenerateURLError.URLTooLong("zws.im", 500))
            progress shouldBe emptyList()
            urlhausClient.checked shouldBe emptyList()
            shortURLClient.created shouldBe emptyList()
        }

        should("send a link of exactly 500 characters to zws.im") {
            val longURL = "https://example.com/".padEnd(500, 'a')
            shortURLClient.results[Zwsim] = GenerateURLResult.Success("https://zws.im/abc")

            val result = generateURL(Zwsim, targetURL(longURL), "", {}) {}

            result shouldBe GenerateURLResult.Success("https://zws.im/abc")
            shortURLClient.created shouldBe listOf(Create(Zwsim, longURL, ""))
        }

        should("return the provider's Failure") {
            shortURLClient.results[Dagd] = GenerateURLResult.Failure(GenerateURLError.RateLimitExceeded)

            val result = generateURL(Dagd, targetURL("https://example.com"), "alias", {}) {}

            result shouldBe GenerateURLResult.Failure(GenerateURLError.RateLimitExceeded)
        }
    },
)
