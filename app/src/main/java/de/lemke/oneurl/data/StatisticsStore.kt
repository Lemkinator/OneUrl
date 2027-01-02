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

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import de.lemke.commonutils.di.IoDispatcher
import de.lemke.oneurl.domain.model.ClickCountPeriod
import de.lemke.oneurl.domain.model.DailyClicks
import de.lemke.oneurl.domain.model.LinkStatistics
import de.lemke.oneurl.domain.model.NamedCount
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Keeps the last statistics of each link. The system and the user can empty it at any time, so a missing entry is normal. */
interface StatisticsStore {
    suspend fun read(shortURL: String): LinkStatistics?

    suspend fun write(
        shortURL: String,
        statistics: LinkStatistics,
    )

    suspend fun delete(shortURL: String)
}

/** One file per link in the cache folder, which is part of no backup. */
class FileStatisticsStore @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : StatisticsStore {
    private val json = Json { ignoreUnknownKeys = true }
    private val folder get() = File(context.cacheDir, "statistics")

    override suspend fun read(shortURL: String): LinkStatistics? =
        withContext(ioDispatcher) {
            val file = fileOf(shortURL)
            try {
                if (file.exists()) json.decodeFromString<StoredStatistics>(file.readText()).toDomain() else null
            } catch (e: IOException) {
                unusable(e)
            } catch (e: IllegalArgumentException) {
                unusable(e)
            } catch (e: DateTimeException) {
                unusable(e)
            }
        }

    override suspend fun write(
        shortURL: String,
        statistics: LinkStatistics,
    ) {
        withContext(ioDispatcher) {
            val file = fileOf(shortURL)
            try {
                folder.mkdirs()
                file.writeText(json.encodeToString(statistics.toStored()))
            } catch (e: IOException) {
                unusable(e)
            }
        }
    }

    override suspend fun delete(shortURL: String) {
        withContext(ioDispatcher) { fileOf(shortURL).delete() }
    }

    private fun fileOf(shortURL: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(shortURL.toByteArray()).toHexString()
        return File(folder, "$hash.json")
    }

    private fun unusable(e: Exception): LinkStatistics? {
        Log.e("StatisticsStore", "error: ${e.javaClass.simpleName}")
        return null
    }
}

@Serializable
private data class StoredStatistics(
    val fetchedAt: String,
    val total: Long,
    val dailyClicks: StoredDays?,
    val lastVisit: String?,
    val visitors: Int?,
    val countries: List<StoredCount>,
    val referrers: List<StoredCount>,
    val devices: List<StoredCount>,
    val breakdownPeriod: ClickCountPeriod,
)

@Serializable
private data class StoredDays(
    val lastDay: String,
    val clicks: Map<String, Int>,
)

@Serializable
private data class StoredCount(
    val name: String,
    val count: Int,
)

private fun LinkStatistics.toStored() =
    StoredStatistics(
        fetchedAt = fetchedAt.toString(),
        total = total,
        dailyClicks = dailyClicks?.run { StoredDays(lastDay.toString(), clicks.mapKeys { (day, _) -> day.toString() }) },
        lastVisit = lastVisit?.toString(),
        visitors = visitors,
        countries = countries.toStored(),
        referrers = referrers.toStored(),
        devices = devices.toStored(),
        breakdownPeriod = breakdownPeriod,
    )

private fun StoredStatistics.toDomain() =
    LinkStatistics(
        fetchedAt = Instant.parse(fetchedAt),
        total = total,
        dailyClicks = dailyClicks?.run { DailyClicks(LocalDate.parse(lastDay), clicks.mapKeys { (day, _) -> LocalDate.parse(day) }) },
        lastVisit = lastVisit?.let(Instant::parse),
        visitors = visitors,
        countries = countries.toDomain(),
        referrers = referrers.toDomain(),
        devices = devices.toDomain(),
        breakdownPeriod = breakdownPeriod,
    )

private fun List<NamedCount>.toStored() = map { StoredCount(it.name, it.count) }

private fun List<StoredCount>.toDomain() = map { NamedCount(it.name, it.count) }
