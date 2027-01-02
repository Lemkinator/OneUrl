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

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.net.toUri
import com.android.volley.Request
import de.lemke.oneurl.data.VolleyQueue
import de.lemke.oneurl.domain.urlEncodeAmpersand
import java.util.Locale
import de.lemke.commonutils.R as commonutilsR

/*
https://github.com/ShareX/ShareX/tree/develop/ShareX.UploadersLib/URLShorteners
https://github.com/738/awesome-url-shortener
https://github.com/public-apis/public-apis?tab=readme-ov-file#url-shorteners

https://cleanuri.com/docs //no alias, sometimes redirects to suspicious sites???
https://vurl.com/developers/ //no alias, shows hint before redirecting
https://turl.ca/api.php?url=https://example.com 500 (Internal Server Error)
https://reduced.to/ (These links will automatically be deleted after 30 minutes. Open a free account to keep them longer.)

offline:
https://nl.cm
https://2.gp
https://turl.ca

shutting down:
https://gotiny.cc/ (https://github.com/robvanbakel/gotiny-api)
https://chilp.it/
https://clicky.me/

requires api key:
https://kutt.it (also: Anonymous link creation has been disabled temporarily. Please log in.)
https://t2mio.com/
https://linksplit.io/
https://cutt.ly/
https://urlbae.com/

human verification:
https://ulvis.net/
https://shorturl.73.nu/
https://sor.bz/
 */

object ShortURLProviderCompanion {
    private val provider: List<ShorteningProvider> =
        listOf(
            VgdIsgd.Isgd,
            VgdIsgd.Vgd,
            Dagd,
            Kurzelinks.Kurzelinksde,
            Kurzelinks.Ocn,
            Kurzelinks.T1p,
            Kurzelinks.Ogy,
            Tinube,
            Tinyurl,
            Shareaholic,
            Murl,
            Tly.Default,
            Tly.Ibitly,
            Tly.Jpegly,
            Zwsim,
            Spoome.Default,
            Spoome.Emoji,
        )

    // Follows the locale at process start; a locale change applies on the next app restart only.
    @SuppressLint("ConstantLocale")
    val all = providersFor(Locale.getDefault())

    val enabled = all.filter { it.enabled }

    internal fun providersFor(locale: Locale): List<ShorteningProvider> =
        if (locale.language == "de") provider else provider.filter { it !is Kurzelinks }

    val default: ShorteningProvider = VgdIsgd.Isgd

    fun fromString(name: String): ShortURLProvider =
        provider.find { it.name == name } ?: retiredProviders.find { it.name == name } ?: unknownProvider

    fun fromStringOrDefault(name: String?): ShorteningProvider = enabled.find { it.name == name } ?: default
}

/**
 * The ampersand-only wire text of [TargetURL]: `&` becomes `%26`, every other character stays. Providers whose encoding is
 * unproven send this form.
 */
internal fun TargetURL.ampersandEncodedWire(): String = value.urlEncodeAmpersand()

/** [base] with each non-null parameter appended as a fully percent-encoded query parameter, in order. */
internal fun apiRequestURL(
    base: String,
    vararg params: Pair<String, String?>,
): String =
    base
        .toUri()
        .buildUpon()
        .apply { params.forEach { (key, value) -> if (value != null) appendQueryParameter(key, value) } }
        .build()
        .toString()

@Suppress("SameReturnValue")
sealed interface ShortURLProvider {
    val name: String
    val group: String
        get() = name
    val baseURL: String
    val infoURL: String
        get() = baseURL
    val privacyURL: String?
        get() = null
    val termsURL: String?
        get() = null
    val clickCountPeriod: ClickCountPeriod
        get() = ClickCountPeriod.AllTime

    fun getAnalyticsURL(alias: String): String? = null

    fun getURLClickCount(
        queue: VolleyQueue,
        url: URL,
        callback: (clicks: Int?) -> Unit,
    ) = callback(null)

    fun getInfoContents(context: Context): List<ProviderInfo> = emptyList()

    fun getInfoButtons(context: Context): List<ProviderInfo> =
        listOfNotNull(
            privacyURL?.let {
                ProviderInfo(
                    dev.oneuiproject.oneui.R.drawable.ic_oui_privacy,
                    context.getString(commonutilsR.string.commonutils_privacy_policy),
                    it,
                )
            },
            termsURL?.let {
                ProviderInfo(
                    dev.oneuiproject.oneui.R.drawable.ic_oui_memo_outline,
                    context.getString(commonutilsR.string.commonutils_tos),
                    it,
                )
            },
            ProviderInfo(
                dev.oneuiproject.oneui.R.drawable.ic_oui_info_outline,
                context.getString(commonutilsR.string.commonutils_more_information),
                infoURL,
            ),
        )
}

/** A service that can create new links. */
sealed interface ShorteningProvider : ShortURLProvider {
    val enabled: Boolean
        get() = true
    val apiURL: String
        get() = baseURL
    val aliasConfig: AliasConfig?
        get() = null

    /** The longest long URL the service accepts, or null when it names no limit. */
    val maxLongURLLength: Int?
        get() = null

    /** What sets the service apart, besides an own alias ([aliasConfig]) and a key ([KeyedProvider]). */
    val features: Set<ProviderFeature>
        get() = emptySet()

    fun getTipsCardTitleAndInfo(context: Context): Pair<String, String>? = null
}

/** A service that creates links for everyone. */
interface OpenProvider : ShorteningProvider {
    fun getCreateRequest(
        queue: VolleyQueue,
        longURL: TargetURL,
        alias: String,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ): Request<*>
}

/** A service that creates links only under the user's own API key. */
interface KeyedProvider : ShorteningProvider {
    val keyService: KeyService

    fun getCreateRequest(
        apiKey: ApiKey,
        longURL: TargetURL,
        alias: String,
        successCallback: (shortURL: String) -> Unit,
        errorCallback: (error: GenerateURLError) -> Unit,
    ): Request<*>
}

/** The service whose key this provider lacks when only [servicesWithKey] have one, or null when it can create links. */
fun ShorteningProvider.missingKey(servicesWithKey: Set<KeyService>): KeyService? =
    if (this is KeyedProvider && keyService !in servicesWithKey) keyService else null

enum class ProviderFeature {
    /** The browser shows a page of the service before the target. */
    PreviewPage,

    /** An alias holds emojis only. */
    EmojisOnly,

    /** The app or a web page of the service tells how often a link was opened. */
    Statistics,
}

class ProviderInfo(
    val icon: Int,
    val title: String,
    val linkOrDescription: String,
)

interface AliasConfig {
    val minAliasLength: Int
    val maxAliasLength: Int
    val allowedAliasCharacters: String

    fun isAliasValid(alias: String): Boolean

    fun aliasLength(alias: String): Int = alias.length
}
