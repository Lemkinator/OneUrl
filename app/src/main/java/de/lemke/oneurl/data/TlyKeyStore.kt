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

import android.util.Log
import de.lemke.oneurl.domain.model.TlyApiKey
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** What a [TlyKeyStore] knows about the key the user entered. */
sealed interface StoredTlyKey {
    data object None : StoredTlyKey

    data class Key(
        val apiKey: TlyApiKey,
    ) : StoredTlyKey

    /** The store failed, so a key may exist that cannot be read. */
    data object Unavailable : StoredTlyKey
}

/** Whether a [TlyKeyStore] write reached the store. */
sealed interface TlyKeyWrite {
    data object Saved : TlyKeyWrite

    data object Failed : TlyKeyWrite
}

/** Keeps the T.LY API key the user entered, if any. */
interface TlyKeyStore {
    suspend fun get(): StoredTlyKey

    /** Stores [apiKey], or removes the stored key when it is null. */
    suspend fun set(apiKey: TlyApiKey?): TlyKeyWrite
}

/** Encrypted string storage behind [DefaultTlyKeyStore]. */
interface SecretStore {
    suspend fun get(key: String): String?

    suspend fun put(
        key: String,
        value: String,
    )

    suspend fun delete(key: String)
}

/** A failing [SecretStore], such as a broken Android Keystore, reads as [StoredTlyKey.Unavailable] and drops writes. */
class DefaultTlyKeyStore @Inject constructor(
    private val secrets: SecretStore,
) : TlyKeyStore {
    override suspend fun get(): StoredTlyKey =
        attempt(StoredTlyKey.Unavailable) {
            secrets
                .get(KEY)
                ?.let(TlyApiKey::ofOrNull)
                ?.let(StoredTlyKey::Key) ?: StoredTlyKey.None
        }

    override suspend fun set(apiKey: TlyApiKey?): TlyKeyWrite =
        attempt(TlyKeyWrite.Failed) {
            if (apiKey == null) secrets.delete(KEY) else secrets.put(KEY, apiKey.token)
            TlyKeyWrite.Saved
        }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun <T> attempt(
        onFailure: T,
        block: suspend () -> T,
    ): T =
        try {
            block()
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            Log.e(TAG, "The T.LY key store failed", e)
            onFailure
        }

    private companion object {
        const val KEY = "tlyApiKey"
        const val TAG = "DefaultTlyKeyStore"
    }
}
