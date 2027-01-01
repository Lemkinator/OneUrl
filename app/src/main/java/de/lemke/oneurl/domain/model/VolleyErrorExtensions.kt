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

import com.android.volley.TimeoutError
import com.android.volley.VolleyError

// Volley hands an error response at least an empty data array, never null; no response reads as an empty body.
internal val VolleyError.responseBody: String
    get() = networkResponse?.run { data.toString(Charsets.UTF_8) }.orEmpty()

/** What a request to the service at [baseURL] failed with when no response arrived. */
internal fun VolleyError.errorWithoutResponse(baseURL: String): GenerateURLError =
    if (this is TimeoutError) GenerateURLError.ServiceTemporarilyUnavailable(baseURL) else GenerateURLError.Unknown()
