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

package de.lemke.oneurl.data

import android.content.SharedPreferences
import de.lemke.commonutils.data.SettingsRepository
import de.lemke.commonutils.data.delegates
import de.lemke.commonutils.data.mapped
import de.lemke.oneurl.domain.model.CleaningFeature
import de.lemke.oneurl.domain.model.ShortURLProviderCompanion
import de.lemke.oneurl.domain.model.ShorteningProvider
import kotlin.reflect.KMutableProperty0
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** OneUrl-specific settings, layered on top of common-utils [SettingsRepository]. */
class UserSettings(
    preferences: SharedPreferences,
    scope: CoroutineScope,
) : SettingsRepository(preferences) {
    /** The URL-shortening service currently selected for new URLs. */
    var selectedShortURLProvider: ShorteningProvider by preferences.delegates
        .string(ShortURLProviderCompanion.default.name)
        .mapped(ShortURLProviderCompanion::fromStringOrDefault) { it.name }

    /** The most recently entered alias in the Add-URL screen. */
    var lastAlias: String by preferences.delegates.string("")

    /** The most recently entered long URL in the Add-URL screen. */
    var lastURL: String by preferences.delegates.string("")

    /** The most recently entered description in the Add-URL screen. */
    var lastDescription: String by preferences.delegates.string("")

    /** The most recently generated QR code URL. */
    var qrURL: String by preferences.delegates.string("")

    /** Recently used QR code background colors, most recent first. */
    var qrRecentBackgroundColors: List<Int> by preferences.delegates.recentColors(DEFAULT_QR_BACKGROUND_COLOR)

    /** Recently used QR code foreground colors, most recent first. */
    var qrRecentForegroundColors: List<Int> by preferences.delegates.recentColors(DEFAULT_QR_FOREGROUND_COLOR)

    /** The QR code export size in pixels. */
    var qrSize: Int by preferences.delegates.int(DEFAULT_QR_SIZE)

    /** Whether QR codes are exported with a rounded frame. */
    var qrFrame: Boolean by preferences.delegates.boolean(true)

    /** Whether QR codes are exported with the app icon overlay. */
    var qrIcon: Boolean by preferences.delegates.boolean(true)

    /** Whether the QR code's position-detection anchors are tinted with the foreground color. */
    var qrTintAnchor: Boolean by preferences.delegates.boolean(false)

    /** Whether the QR code's border is tinted with the foreground color. */
    var qrTintBorder: Boolean by preferences.delegates.boolean(false)

    /** Whether the shortened URL is copied to the clipboard automatically after creation. */
    var autoCopyOnCreate: Boolean by preferences.delegates.boolean(false)

    /** Whether only the link is shortened when the long URL holds a link with text around it. */
    var findLinkInText: Boolean by preferences.delegates.boolean(true)

    /** Whether a redirect link is replaced by its target. */
    var unwrapRedirects: Boolean by preferences.delegates.boolean(true)

    /** Whether tracking parameters are removed from the long URL. */
    var removeTracking: Boolean by preferences.delegates.boolean(true)

    /** Whether affiliate codes are removed from the long URL. */
    var removeAffiliateCodes: Boolean by preferences.delegates.boolean(false)

    /** The cleaning features that are switched on. */
    val cleaningFeatures: Set<CleaningFeature>
        get() = CleaningFeature.entries.filter { cleaningSwitch(it).get() }.toSet()

    /**
     * A [StateFlow] of the current [UserSettingsSnapshot]. See [settingsFlow] for the backing
     * OnSharedPreferenceChangeListener contract.
     */
    val flow: StateFlow<UserSettingsSnapshot> = settingsFlow(scope, ::snapshot)

    /** The stored switch of [feature]. */
    fun cleaningSwitch(feature: CleaningFeature): KMutableProperty0<Boolean> =
        when (feature) {
            CleaningFeature.FindLinkInText -> ::findLinkInText
            CleaningFeature.UnwrapRedirects -> ::unwrapRedirects
            CleaningFeature.RemoveTracking -> ::removeTracking
            CleaningFeature.RemoveAffiliateCodes -> ::removeAffiliateCodes
        }

    private fun snapshot() = UserSettingsSnapshot(selectedShortURLProvider = selectedShortURLProvider, cleaningFeatures = cleaningFeatures)

    companion object {
        const val DEFAULT_QR_BACKGROUND_COLOR = -1
        const val DEFAULT_QR_FOREGROUND_COLOR = -16777216
        const val DEFAULT_QR_SIZE = 512
    }
}

/**
 * Reactive snapshot of the settings other screens need to observe live.
 *
 * Deliberately narrow: every other [UserSettings] field is only ever read synchronously (at
 * ViewModel init or on submit) by the single screen that owns it. [selectedShortURLProvider] and
 * [cleaningFeatures] are the exceptions — [de.lemke.oneurl.ui.AddURLViewModel] must react to them changing
 * while the Add-URL screen is alive, because the user can change them from another screen in the
 * background: [de.lemke.oneurl.ui.ProviderActivity] or a second Add-URL screen.
 */
data class UserSettingsSnapshot(
    val selectedShortURLProvider: ShorteningProvider = ShortURLProviderCompanion.default,
    val cleaningFeatures: Set<CleaningFeature> = emptySet(),
)

/** Emits only when [UserSettingsSnapshot.selectedShortURLProvider] changes. */
val StateFlow<UserSettingsSnapshot>.selectedShortURLProvider: Flow<ShorteningProvider>
    get() = map { it.selectedShortURLProvider }.distinctUntilChanged()

/** Emits only when [UserSettingsSnapshot.cleaningFeatures] changes. */
val StateFlow<UserSettingsSnapshot>.cleaningFeatures: Flow<Set<CleaningFeature>>
    get() = map { it.cleaningFeatures }.distinctUntilChanged()
