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

import de.lemke.oneurl.data.database.urlFromDb
import de.lemke.oneurl.data.database.urlToDb
import de.lemke.oneurl.domain.model.AddURLResult
import de.lemke.oneurl.domain.model.ShortURLProvider
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.URL
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Keeps [urls] in memory, latest `added` first and the newer insert first among equals, with the keep-on-add and update-in-place rules of [DefaultURLRepository].
 * Like Room, [observeURLs] emits after every write that touches a row, even when the rows stay equal.
 */
internal class FakeURLRepository(
    urls: List<URL> = emptyList(),
) : URLRepository {
    private var lastSequence = 0L
    private val sequences = HashMap<String, Long>()
    private val rows =
        MutableSharedFlow<List<URL>>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST).apply {
            urls.asReversed().forEach { sequences[it.shortURL] = ++lastSequence }
            tryEmit(urls.byAddedAndInsert())
        }
    val urls: List<URL> get() = rows.replayCache.single()

    private fun List<URL>.byAddedAndInsert() = sortedWith(newestAddedFirstOrder.thenByDescending { sequences.getValue(it.shortURL) })

    override fun observeURLs(): Flow<List<URL>> = rows

    override suspend fun getURL(shortURL: String): URL? = urls.find { it.shortURL == shortURL }

    override suspend fun findByLongURL(
        provider: ShortURLProvider,
        longURL: TargetURL,
    ): List<URL> = urls.filter { it.shortURLProvider.name == provider.name && it.target?.canonical == longURL.canonical }

    override suspend fun addURL(url: URL): AddURLResult {
        if (urls.any { it.shortURL == url.shortURL }) return AddURLResult.AlreadyStored
        sequences[url.shortURL] = ++lastSequence
        rows.emit((urls + url).byAddedAndInsert())
        return AddURLResult.Added
    }

    override suspend fun updateURL(url: URL) = updateURLs(listOf(url))

    override suspend fun updateURLs(urls: List<URL>) {
        val updates = urls.associateBy { it.shortURL }
        val stored = this.urls
        if (stored.any { it.shortURL in updates }) rows.emit(stored.map { updates[it.shortURL] ?: it }.byAddedAndInsert())
    }

    override suspend fun setFavorite(
        shortURL: String,
        favorite: Boolean,
    ) = updateURLs(urls.filter { it.shortURL == shortURL }.map { it.copy(favorite = favorite) })

    override suspend fun deleteURLs(urls: List<URL>): DeletedURLs {
        val shortURLs = urls.mapTo(HashSet()) { it.shortURL }
        val (deleted, kept) = this.urls.partition { it.shortURL in shortURLs }
        val byInsert = deleted.sortedBy { sequences.getValue(it.shortURL) }
        if (deleted.isNotEmpty()) {
            shortURLs.forEach(sequences::remove)
            rows.emit(kept)
        }
        return DeletedURLs(byInsert.map(::urlToDb))
    }

    override suspend fun restoreURLs(deleted: DeletedURLs) = deleted.rows.forEach { addURL(urlFromDb(it)) }
}
