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

import com.android.volley.DefaultRetryPolicy
import com.android.volley.Request

/**
 * Forwards to [delegate] and sends each request once: Volley repeats a request after a timeout, a 401 and a 403 by default, so a
 * create request can make a second link, a refused key is asked about twice and a statistics request counts twice against the limits of
 * the service.
 */
internal class SingleAttemptQueue(
    private val delegate: VolleyQueue,
) : VolleyQueue {
    override fun add(request: Request<*>) {
        request.retryPolicy = DefaultRetryPolicy(TIMEOUT_MILLIS, 0, DefaultRetryPolicy.DEFAULT_BACKOFF_MULT)
        delegate.add(request)
    }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000
    }
}
