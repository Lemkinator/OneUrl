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

sealed interface GenerateURLError {
    /** The provider does not take what the user typed into one field. */
    sealed interface InputError : GenerateURLError

    /** No short URL came back for a reason that no single field can show. */
    sealed interface ServiceError : GenerateURLError

    data class Unknown(val statusCode: Int? = null) : ServiceError

    data class Custom(val statusCode: Int, val customMessage: String) : ServiceError

    data class ServiceTemporarilyUnavailable(val providerBaseURL: String) : ServiceError

    data class BlacklistedURL(
        val message: String? = null,
        val urlhausLink: String? = null,
        val virustotalLink: String? = null,
    ) : ServiceError

    data object NoInternet : ServiceError

    data object RateLimitExceeded : ServiceError

    data object AliasAlreadyExists : InputError

    data object InvalidURL : ServiceError

    data class URLTooLong(val providerName: String, val maxLength: Int) : InputError

    data class Timeout(val providerName: String) : ServiceError

    data object InvalidAlias : InputError

    data object InvalidURLOrAlias : ServiceError

    data object ServiceOffline : ServiceError

    /** No API key is stored for the service, so nothing was sent to it. */
    data class KeyMissing(val service: KeyService) : ServiceError

    /** The service does not accept the stored API key, or the key cannot be read. */
    data class KeyRejected(val service: KeyService) : ServiceError
}

/** HTTP status codes returned by URL-shortener provider APIs, used to map responses to a [GenerateURLError]. */
object HttpStatusCode {
    const val OK = 200
    const val ALREADY_REPORTED = 208
    const val BAD_REQUEST = 400
    const val UNAUTHORIZED = 401
    const val PAYMENT_REQUIRED = 402
    const val FORBIDDEN = 403
    const val NOT_FOUND = 404
    const val CONFLICT = 409
    const val LOCKED = 423
    const val UNPROCESSABLE_ENTITY = 422
    const val TOO_MANY_REQUESTS = 429

    // Nonstandard (nginx): connection closed with no response.
    const val NO_RESPONSE = 444
    const val INTERNAL_SERVER_ERROR = 500
    const val SERVICE_UNAVAILABLE = 503
}
