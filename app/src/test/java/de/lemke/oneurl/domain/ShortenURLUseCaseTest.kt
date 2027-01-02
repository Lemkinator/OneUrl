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

package de.lemke.oneurl.domain

import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.FakePageTitleFetcher
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.FakeURLRepository
import de.lemke.oneurl.data.FakeUrlhausClient
import de.lemke.oneurl.domain.generateURL.GenerateURLUseCase
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.Shareaholic
import de.lemke.oneurl.domain.model.ShortenURLResult
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.domain.model.UrlhausResult
import de.lemke.oneurl.domain.model.Zwsim
import de.lemke.oneurl.domain.model.targetURL
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

private const val LINK = "https://example.com"

/** The progress step shown when it starts, with the requests made up to then. */
private data class Step(
    val message: Int,
    val checked: List<String>,
    val titleRequests: List<String>,
    val created: Int,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ShortenURLUseCaseTest : ShouldSpec(
    {
        lateinit var repository: FakeURLRepository
        lateinit var networkMonitor: FakeNetworkMonitor
        lateinit var urlhausClient: FakeUrlhausClient
        lateinit var pageTitleFetcher: FakePageTitleFetcher
        lateinit var shortURLClient: FakeShortURLClient
        lateinit var shortenURL: ShortenURLUseCase
        val steps = mutableListOf<Step>()

        fun record(message: Int) {
            steps +=
                Step(message, urlhausClient.checked.toList(), pageTitleFetcher.requested.toList(), shortURLClient.created.size)
        }

        beforeTest {
            steps.clear()
            repository = FakeURLRepository()
            networkMonitor = FakeNetworkMonitor()
            urlhausClient = FakeUrlhausClient()
            pageTitleFetcher = FakePageTitleFetcher().apply { titles[LINK] = "Example" }
            shortURLClient = FakeShortURLClient().apply { results[Dagd] = GenerateURLResult.Success("https://da.gd/xyz") }
            shortenURL =
                ShortenURLUseCase(
                    GetURLUseCase(repository, UnconfinedTestDispatcher()),
                    GetURLTitleUseCase(pageTitleFetcher),
                    GenerateURLUseCase(
                        networkMonitor,
                        CheckURLSafetyUseCase(urlhausClient),
                        shortURLClient,
                        FakeApiKeyStore(),
                        UnconfinedTestDispatcher(),
                    ),
                    AddURLUseCase(repository, UnconfinedTestDispatcher()),
                )
        }

        should("check the link before it requests the page title, and request the title before it shortens") {
            val result = shortenURL(Dagd, targetURL(LINK), "", "", ::record)

            result shouldBe ShortenURLResult.Added("https://da.gd/xyz", "Example")
            steps shouldBe
                listOf(
                    Step(R.string.checking_internet, emptyList(), emptyList(), 0),
                    Step(R.string.checking_url, emptyList(), emptyList(), 0),
                    Step(R.string.fetching_title, listOf("https://example.com"), emptyList(), 0),
                    Step(R.string.generating_url, listOf("https://example.com"), listOf("https://example.com"), 0),
                )
        }

        should("request no page title for a link URLhaus lists") {
            urlhausClient.results[LINK] = UrlhausResult.Blacklisted("listed", "urlhaus-link", null)

            val result = shortenURL(Dagd, targetURL(LINK), "", "", ::record)

            result shouldBe ShortenURLResult.Failed(GenerateURLError.BlacklistedURL("listed", "urlhaus-link", null))
            steps.map(Step::message) shouldBe listOf(R.string.checking_internet, R.string.checking_url)
            pageTitleFetcher.requested shouldBe emptyList()
            repository.urls shouldBe emptyList()
        }

        listOf(Tly.Default, Zwsim, Shareaholic).forEach { provider ->
            should("find the stored link of ${provider.name}, which takes no alias, when an alias is left over") {
                val stored = testUrl("${provider.baseURL}/xyz", provider)
                repository.addURL(stored)

                val result = shortenURL(provider, targetURL(LINK), "leftover", "", ::record)

                result shouldBe ShortenURLResult.AlreadyShortened("${provider.baseURL}/xyz")
                shortURLClient.created shouldBe emptyList()
            }
        }

        should("create under the alias when the stored link of a provider with aliases has another one") {
            repository.addURL(testUrl("https://da.gd/other"))

            shortenURL(Dagd, targetURL(LINK), "xyz", "", ::record) shouldBe ShortenURLResult.Added("https://da.gd/xyz", "Example")

            shortURLClient.created shouldBe listOf(FakeShortURLClient.Create(Dagd, LINK, "xyz"))
        }

        should("request no page title without validated internet") {
            networkMonitor.online = false

            val result = shortenURL(Dagd, targetURL(LINK), "", "", ::record)

            result shouldBe ShortenURLResult.Failed(GenerateURLError.NoInternet)
            steps.map(Step::message) shouldBe listOf(R.string.checking_internet)
            pageTitleFetcher.requested shouldBe emptyList()
        }
    },
)
