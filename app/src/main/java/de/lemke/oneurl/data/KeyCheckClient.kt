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
import com.android.volley.Request
import com.android.volley.VolleyError
import com.android.volley.toolbox.JsonObjectRequest
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.HttpStatusCode
import de.lemke.oneurl.domain.model.KeyService
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** What a service says about an API key. */
enum class KeyCheck {
    Accepted,
    Unknown,

    /** The service knows the key, but the account has no API access. */
    NoAccess,

    /** No answer that tells anything about the key. */
    NoAnswer,
}

interface KeyCheckClient {
    /** Asks [service] about [apiKey] without creating anything. */
    suspend fun check(
        service: KeyService,
        apiKey: ApiKey,
    ): KeyCheck
}

class DefaultKeyCheckClient @Inject constructor(
    private val queue: VolleyQueue,
) : KeyCheckClient {
    override suspend fun check(
        service: KeyService,
        apiKey: ApiKey,
    ): KeyCheck =
        suspendCancellableCoroutine { continuation ->
            val request = KeyCheckRequest(service, apiKey) { continuation.resume(it) }
            continuation.invokeOnCancellation { request.cancel() }
            SingleAttemptQueue(queue).add(request)
        }
}

private class KeyCheckRequest(
    service: KeyService,
    private val apiKey: ApiKey,
    onResult: (KeyCheck) -> Unit,
) : JsonObjectRequest(
        Request.Method.GET,
        service.checkURL,
        null,
        { onResult(KeyCheck.Accepted) },
        { error -> onResult(error.toKeyCheck(service)) },
    ) {
    // Without the accept header an unknown key can be answered with the login page instead of a 401.
    override fun getHeaders() = mapOf("accept" to "application/json", "authorization" to "Bearer ${apiKey.token}")
}

private fun VolleyError.toKeyCheck(service: KeyService): KeyCheck {
    val statusCode = networkResponse?.statusCode
    Log.e("KeyCheck", "${service.title}: ${javaClass.simpleName}, status: $statusCode")
    return when (statusCode) {
        HttpStatusCode.UNAUTHORIZED -> KeyCheck.Unknown
        HttpStatusCode.PAYMENT_REQUIRED, HttpStatusCode.FORBIDDEN -> KeyCheck.NoAccess
        else -> KeyCheck.NoAnswer
    }
}
