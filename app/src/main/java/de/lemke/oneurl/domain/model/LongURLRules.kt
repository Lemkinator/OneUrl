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

import de.lemke.oneurl.domain.model.HostPattern.CountryDomains
import de.lemke.oneurl.domain.model.HostPattern.Domain
import de.lemke.oneurl.domain.model.HostPattern.Every

internal val REDIRECT_RULES =
    listOf(
        RedirectRule(listOf(CountryDomains("google")), "/url", listOf("url", "q")),
        RedirectRule(listOf(Domain("youtube.com")), "/redirect", listOf("q")),
        RedirectRule(listOf(Domain("steamcommunity.com")), "/linkfilter", listOf("u")),
        RedirectRule(listOf(Domain("linkedin.com")), "/safety/go", listOf("url")),
        RedirectRule(listOf(Domain("l.facebook.com"), Domain("lm.facebook.com"), Domain("l.messenger.com")), "/l.php", listOf("u")),
    )

internal val TRACKING_RULES =
    listOf(
        ParameterRule(
            hosts = listOf(Every),
            names =
                setOf(
                    "gclid",
                    "gbraid",
                    "wbraid",
                    "_gl",
                    "srsltid",
                    "fbclid",
                    "msclkid",
                    "ttclid",
                    "twclid",
                    "li_fat_id",
                    "yclid",
                    "ScCid",
                    "epik",
                    "rdt_cid",
                    "mc_cid",
                    "mc_eid",
                    "_hsenc",
                    "_hsmi",
                    "hsCtaTracking",
                ),
            prefixes = setOf("utm_"),
        ),
        ParameterRule(listOf(Domain("youtube.com"), Domain("youtu.be"), Domain("open.spotify.com")), setOf("si")),
    )

internal val AFFILIATE_RULES =
    listOf(
        ParameterRule(listOf(CountryDomains("amazon")), setOf("tag", "ascsubtag", "linkCode", "linkId")),
        ParameterRule(listOf(CountryDomains("ebay")), setOf("mkevt", "mkcid", "mkrid", "campid", "toolid", "customid")),
    )
