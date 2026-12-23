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

/** A service that only names saved links. Without its entry here, the next save overwrites the stored name with "Unknown". */
class RetiredProvider(
    override val name: String,
    override val baseURL: String,
    override val group: String = name,
    override val privacyURL: String? = null,
    override val termsURL: String? = null,
) : ShortURLProvider

private const val OWOVC_GROUP = "owo.vc (zws, sketchy, gay)"

private fun retiredTly(domain: String) =
    RetiredProvider(
        "t.ly ($domain)",
        "https://t.ly",
        group = "t.ly",
        privacyURL = "https://t.ly/privacy",
        termsURL = "https://t.ly/terms",
    )

internal val retiredProviders: List<RetiredProvider> =
    listOf(
        RetiredProvider("lstu.fr", "https://lstu.fr"),
        RetiredProvider(
            "ulvis.net",
            "https://ulvis.net",
            privacyURL = "https://ulvis.net/privacy.html",
            termsURL = "https://ulvis.net/disclaimer.html",
        ),
        RetiredProvider("1s.is", "https://1s.is"),
        RetiredProvider("gg.gg", "https://gg.gg"),
        RetiredProvider("l4f.com", "https://l4f.com"),
        RetiredProvider("1pt.co", "https://1pt.co"),
        RetiredProvider("tny.im", "https://tny.im", termsURL = "https://tny.im/rules.php"),
        retiredTly("twtr.to"),
        retiredTly("rebrand.ly"),
        retiredTly("bit.ly"),
        RetiredProvider("shrtlnk.dev", "https://www.shrtlnk.dev"),
        RetiredProvider(
            "shorturl.at",
            "https://shorturl.at",
            privacyURL = "https://shorturl.at/privacy-policy.php",
            termsURL = "https://shorturl.at/terms-of-service.php",
        ),
        RetiredProvider("owo.vc", "https://owo.vc", group = OWOVC_GROUP),
        RetiredProvider("owo.vc (zws)", "https://owo.vc", group = OWOVC_GROUP),
        RetiredProvider("owo.vc (sketchy)", "https://owo.vc", group = OWOVC_GROUP),
        RetiredProvider("owo.vc (gay)", "https://owo.vc", group = OWOVC_GROUP),
    )

internal val unknownProvider = RetiredProvider("Unknown", "https://www.leonard-lemke.com/apps/oneurl")
