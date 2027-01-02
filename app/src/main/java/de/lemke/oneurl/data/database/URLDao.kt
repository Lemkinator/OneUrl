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

package de.lemke.oneurl.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** SQLite before Android 12 takes at most 999 variables in one statement. */
internal const val MAX_LOOKUP_KEYS = 500

@Dao
interface URLDao {
    /** Returns the new row id, or -1 when a row with the same short URL is stored; that row stays untouched. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(url: URLDb): Long

    @Query("SELECT * FROM url WHERE shortURL = :shortURL")
    suspend fun getURL(shortURL: String): URLDb?

    /** Rows of the provider whose long URL, with `%26` read as `&`, contains [tail]; every row of the provider for an empty [tail]. */
    @Query(
        "SELECT * FROM url WHERE shortURLProvider = :shortURLProvider " +
            "AND (:tail = '' OR instr(replace(longURL, '%26', '&'), :tail) > 0) ORDER BY rowid DESC",
    )
    suspend fun getByProviderContaining(
        shortURLProvider: String,
        tail: String,
    ): List<URLDb>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(urls: List<URLDb>)

    /** The rows of at most [MAX_LOOKUP_KEYS] [shortURLs], the older insert first. */
    @Query("SELECT * FROM url WHERE shortURL IN (:shortURLs) ORDER BY rowid")
    suspend fun getByShortURLs(shortURLs: List<String>): List<URLDb>

    @Query("SELECT * FROM url;")
    suspend fun getAll(): List<URLDb>

    @Query("SELECT * FROM url ORDER BY rowid")
    suspend fun getAllByInsert(): List<URLDb>

    @Query("SELECT * FROM url ORDER BY rowid DESC")
    fun observeAll(): Flow<List<URLDb>>

    @Update
    suspend fun update(url: URLDb)

    @Query("UPDATE url SET favorite = :favorite WHERE shortURL = :shortURL")
    suspend fun setFavorite(
        shortURL: String,
        favorite: Boolean,
    )

    @Update
    suspend fun updateMultiple(urls: List<URLDb>)

    @Query("DELETE FROM url WHERE shortURL = :shortURL")
    suspend fun delete(shortURL: String)

    /** Deletes the rows of [shortURLs] and returns them, the older insert first. */
    @Transaction
    suspend fun take(shortURLs: List<String>): List<URLDb> {
        val wanted = shortURLs.toSet()
        val rows =
            if (wanted.size <= MAX_LOOKUP_KEYS) {
                getByShortURLs(wanted.toList())
            } else {
                getAllByInsert().filter { it.shortURL in wanted }
            }
        return rows.onEach { delete(it.shortURL) }
    }

    @Transaction
    suspend fun insertAbsent(urls: List<URLDb>) = urls.forEach { insertIfAbsent(it) }

    @Query("DELETE FROM url;")
    suspend fun deleteAll()
}
