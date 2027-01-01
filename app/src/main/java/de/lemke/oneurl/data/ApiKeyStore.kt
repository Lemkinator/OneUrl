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
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** What an [ApiKeyStore] knows about the key the user entered. */
sealed interface StoredKey {
    data object None : StoredKey

    data class Key(
        val apiKey: ApiKey,
    ) : StoredKey

    /** The store failed, so a key may exist that cannot be read. */
    data object Unavailable : StoredKey
}

/** Whether an [ApiKeyStore] write reached the store. */
sealed interface KeyWrite {
    data object Saved : KeyWrite

    data object Failed : KeyWrite
}

/** Keeps the API keys the user entered, at most one per [KeyService]. */
interface ApiKeyStore {
    suspend fun get(service: KeyService): StoredKey

    /** Stores [apiKey], or removes the stored key when it is null. */
    suspend fun set(
        service: KeyService,
        apiKey: ApiKey?,
    ): KeyWrite

    /** The stored key now and after each change. */
    fun observe(service: KeyService): Flow<StoredKey>
}

/** Encrypted string storage behind [DefaultApiKeyStore]. */
interface SecretStore {
    suspend fun get(key: String): String?

    suspend fun put(
        key: String,
        value: String,
    )

    suspend fun delete(key: String)
}

/** A failing [SecretStore], such as a broken Android Keystore, reads as [StoredKey.Unavailable] and drops writes. */
@Singleton
class DefaultApiKeyStore @Inject constructor(
    private val secrets: SecretStore,
) : ApiKeyStore {
    private val writes = MutableStateFlow(0)

    override suspend fun get(service: KeyService): StoredKey =
        attempt(StoredKey.Unavailable) {
            secrets
                .get(storageKeyOf(service))
                ?.let(ApiKey::ofOrNull)
                ?.let(StoredKey::Key) ?: StoredKey.None
        }

    override suspend fun set(
        service: KeyService,
        apiKey: ApiKey?,
    ): KeyWrite =
        attempt(KeyWrite.Failed) {
            if (apiKey == null) secrets.delete(storageKeyOf(service)) else secrets.put(storageKeyOf(service), apiKey.token)
            writes.update { it + 1 }
            KeyWrite.Saved
        }

    override fun observe(service: KeyService): Flow<StoredKey> = writes.map { get(service) }.distinctUntilChanged()

    private fun storageKeyOf(service: KeyService): String =
        when (service) {
            KeyService.Tly -> "tlyApiKey"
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
            Log.e(TAG, "The API key store failed", e)
            onFailure
        }

    private companion object {
        const val TAG = "DefaultApiKeyStore"
    }
}
