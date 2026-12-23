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

import de.lemke.oneurl.data.database.URLDb
import de.lemke.oneurl.data.database.urlFromDb
import de.lemke.oneurl.data.database.urlToDb
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import java.time.ZonedDateTime
import java.util.Locale

private val baseURLs =
    mapOf(
        "is.gd" to "https://is.gd",
        "v.gd" to "https://v.gd",
        "da.gd" to "https://da.gd",
        "kurzelinks.de" to "https://kurzelinks.de",
        "0cn.de" to "https://0cn.de",
        "t1p.de" to "https://t1p.de",
        "ogy.de" to "https://ogy.de",
        "lstu.fr" to "https://lstu.fr",
        "tinu.be" to "https://tinu.be",
        "ulvis.net" to "https://ulvis.net",
        "tinyurl.com" to "https://tinyurl.com",
        "1s.is" to "https://1s.is",
        "gg.gg" to "https://gg.gg",
        "l4f.com" to "https://l4f.com",
        "1pt.co" to "https://1pt.co",
        "tny.im" to "https://tny.im",
        "go.shr.lc" to "https://www.shareaholic.com",
        "murl.com" to "https://murl.com",
        "t.ly" to "https://t.ly",
        "t.ly (ibit.ly)" to "https://t.ly",
        "t.ly (twtr.to)" to "https://t.ly",
        "t.ly (jpeg.ly)" to "https://t.ly",
        "t.ly (rebrand.ly)" to "https://t.ly",
        "t.ly (bit.ly)" to "https://t.ly",
        "shrtlnk.dev" to "https://www.shrtlnk.dev",
        "shorturl.at" to "https://shorturl.at",
        "zws.im" to "https://zws.im",
        "spoo.me" to "https://spoo.me",
        "spoo.me (emoji)" to "https://spoo.me",
        "owo.vc" to "https://owo.vc",
        "owo.vc (zws)" to "https://owo.vc",
        "owo.vc (sketchy)" to "https://owo.vc",
        "owo.vc (gay)" to "https://owo.vc",
    )

private data class Links(val group: String, val privacyURL: String? = null, val termsURL: String? = null)

private val tly = Links("t.ly", "https://t.ly/privacy", "https://t.ly/terms")
private val owovc = Links("owo.vc (zws, sketchy, gay)")

private val retiredLinks =
    mapOf(
        "lstu.fr" to Links("lstu.fr"),
        "ulvis.net" to Links("ulvis.net", "https://ulvis.net/privacy.html", "https://ulvis.net/disclaimer.html"),
        "1s.is" to Links("1s.is"),
        "gg.gg" to Links("gg.gg"),
        "l4f.com" to Links("l4f.com"),
        "1pt.co" to Links("1pt.co"),
        "tny.im" to Links("tny.im", termsURL = "https://tny.im/rules.php"),
        "t.ly (twtr.to)" to tly,
        "t.ly (rebrand.ly)" to tly,
        "t.ly (bit.ly)" to tly,
        "shrtlnk.dev" to Links("shrtlnk.dev"),
        "shorturl.at" to
            Links("shorturl.at", "https://shorturl.at/privacy-policy.php", "https://shorturl.at/terms-of-service.php"),
        "owo.vc" to owovc,
        "owo.vc (zws)" to owovc,
        "owo.vc (sketchy)" to owovc,
        "owo.vc (gay)" to owovc,
    )

private val englishEnabled =
    listOf(
        "is.gd",
        "v.gd",
        "da.gd",
        "tinu.be",
        "go.shr.lc",
        "murl.com",
        "t.ly",
        "t.ly (ibit.ly)",
        "t.ly (jpeg.ly)",
        "zws.im",
        "spoo.me",
        "spoo.me (emoji)",
    )

private val germanEnabled =
    englishEnabled.take(3) + listOf("kurzelinks.de", "0cn.de", "t1p.de", "ogy.de") + englishEnabled.drop(3)

class StoredProviderNamesTest : ShouldSpec(
    {
        should("every stored name resolves to its provider and address") {
            baseURLs.size shouldBe 33
            baseURLs.forEach { (name, baseURL) ->
                withClue(name) {
                    val provider = ShortURLProviderCompanion.fromString(name)

                    provider.name shouldBe name
                    provider.baseURL shouldBe baseURL
                }
            }
        }

        should("every retired name keeps its group and links") {
            retiredLinks.size shouldBe 16
            retiredLinks.forEach { (name, links) ->
                withClue(name) {
                    val provider = ShortURLProviderCompanion.fromString(name)

                    Links(provider.group, provider.privacyURL, provider.termsURL) shouldBe links
                    provider.infoURL shouldBe provider.baseURL
                }
            }
        }

        should("no retired name and no switched off name is taken as the default provider") {
            (retiredLinks.keys + "tinyurl.com").forEach { name ->
                withClue(name) { ShortURLProviderCompanion.fromStringOrDefault(name) shouldBe VgdIsgd.Isgd }
            }
        }

        should("every stored name survives reading and writing a row") {
            baseURLs.keys.forEach { name ->
                withClue(name) {
                    val row =
                        URLDb(
                            shortURL = "https://short.example/abc",
                            longURL = "https://example.com",
                            shortURLProvider = name,
                            favorite = false,
                            title = "title",
                            description = "description",
                            added = ZonedDateTime.parse("2026-10-27T14:30:00+01:00[Europe/Berlin]"),
                        )

                    urlToDb(urlFromDb(row)) shouldBe row
                }
            }
        }

        should("the enabled providers stay the same for every language") {
            ShortURLProviderCompanion.providersFor(Locale.US).filter { it.enabled }.map { it.name } shouldBe englishEnabled
            ShortURLProviderCompanion.providersFor(Locale.GERMANY).filter { it.enabled }.map { it.name } shouldBe germanEnabled
        }

        should("an unknown name reads as the Unknown provider") {
            val provider = ShortURLProviderCompanion.fromString("gone.example")

            provider.name shouldBe "Unknown"
            provider.baseURL shouldBe "https://www.leonard-lemke.com/apps/oneurl"
        }
    },
)
