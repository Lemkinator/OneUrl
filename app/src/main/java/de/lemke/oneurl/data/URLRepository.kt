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

import de.lemke.oneurl.data.database.URLDao
import de.lemke.oneurl.data.database.URLDb
import de.lemke.oneurl.data.database.urlFromDb
import de.lemke.oneurl.data.database.urlToDb
import de.lemke.oneurl.domain.model.AddURLResult
import de.lemke.oneurl.domain.model.ShortURLProvider
import de.lemke.oneurl.domain.model.TargetURL
import de.lemke.oneurl.domain.model.URL
import java.time.chrono.ChronoZonedDateTime
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Stores the shortened URLs; lists return the URL with the latest `added` instant first, the newer insert first among equals. */
interface URLRepository {
    fun observeURLs(): Flow<List<URL>>

    suspend fun getURL(shortURL: String): URL?

    /** The URLs of [provider] whose long URL is [longURL] or spells it the same way (see [TargetURL.canonical]), newest added first. */
    suspend fun findByLongURL(
        provider: ShortURLProvider,
        longURL: TargetURL,
    ): List<URL>

    /** Stores [url] unless its short URL is stored; then changes nothing. */
    suspend fun addURL(url: URL): AddURLResult

    /** Replaces the stored URL with the short URL of [url] in place; stores nothing for an unknown short URL. */
    suspend fun updateURL(url: URL)

    suspend fun updateURLs(urls: List<URL>)

    /** Changes only the star of the stored URL; nothing for an unknown short URL. */
    suspend fun setFavorite(
        shortURL: String,
        favorite: Boolean,
    )

    suspend fun deleteURL(url: URL): DeletedURLs = deleteURLs(listOf(url))

    suspend fun deleteURLs(urls: List<URL>): DeletedURLs

    /** Puts [deleted] back as it was stored; a short URL stored again since then keeps its newer entry. */
    suspend fun restoreURLs(deleted: DeletedURLs)
}

/** What a deletion removed, as it was stored: a [URL] drops the name of a provider this version does not know. */
@ConsistentCopyVisibility
data class DeletedURLs internal constructor(
    internal val rows: List<URLDb>,
) {
    val count: Int get() = rows.size
}

class DefaultURLRepository @Inject constructor(
    private val urlDao: URLDao,
) : URLRepository {
    override fun observeURLs(): Flow<List<URL>> = urlDao.observeAll().map { rows -> rows.map(::urlFromDb).newestAddedFirst() }

    override suspend fun getURL(shortURL: String): URL? = urlDao.getURL(shortURL)?.let(::urlFromDb)

    override suspend fun findByLongURL(
        provider: ShortURLProvider,
        longURL: TargetURL,
    ): List<URL> {
        val canonical = longURL.canonical
        return urlDao
            .getByProviderContaining(provider.name, canonical.tail)
            .map(::urlFromDb)
            .filter { it.target?.canonical == canonical }
            .newestAddedFirst()
    }

    override suspend fun addURL(url: URL): AddURLResult =
        if (urlDao.insertIfAbsent(urlToDb(url)) == ROW_EXISTS) AddURLResult.AlreadyStored else AddURLResult.Added

    override suspend fun updateURL(url: URL) = urlDao.update(urlToDb(url))

    override suspend fun updateURLs(urls: List<URL>) = urlDao.updateMultiple(urls.map(::urlToDb))

    override suspend fun setFavorite(
        shortURL: String,
        favorite: Boolean,
    ) = urlDao.setFavorite(shortURL, favorite)

    override suspend fun deleteURLs(urls: List<URL>): DeletedURLs = DeletedURLs(urlDao.take(urls.map { it.shortURL }))

    override suspend fun restoreURLs(deleted: DeletedURLs) = urlDao.insertAbsent(deleted.rows)
}

private const val ROW_EXISTS = -1L

internal val newestAddedFirstOrder: Comparator<URL> = compareByDescending(ChronoZonedDateTime.timeLineOrder()) { it.added }

internal fun List<URL>.newestAddedFirst(): List<URL> = sortedWith(newestAddedFirstOrder)
