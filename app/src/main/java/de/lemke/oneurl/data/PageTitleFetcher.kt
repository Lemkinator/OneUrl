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
import com.android.volley.toolbox.StringRequest
import de.lemke.oneurl.domain.model.TargetURL
import javax.inject.Inject
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

interface PageTitleFetcher {
    /** Loads [url] and returns the text of its title tag, or null when the page has none or cannot be loaded. */
    suspend fun title(url: TargetURL): String?
}

class DefaultPageTitleFetcher @Inject constructor(
    private val queue: VolleyQueue,
) : PageTitleFetcher {
    override suspend fun title(url: TargetURL): String? =
        suspendCancellableCoroutine { cont ->
            val req =
                StringRequest(
                    url.value,
                    { response ->
                        if (!cont.isActive) return@StringRequest
                        val title =
                            Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                                .find(response)
                                ?.let { it.groupValues[1].trim() }
                        cont.resume(title)
                    },
                    { error ->
                        if (!cont.isActive) return@StringRequest
                        Log.d(
                            "DefaultPageTitleFetcher",
                            "title request failed: ${error.javaClass.simpleName}, status: ${error.networkResponse?.statusCode}",
                        )
                        cont.resume(null)
                    },
                )
            queue.add(req)
            cont.invokeOnCancellation { req.cancel() }
        }
}
