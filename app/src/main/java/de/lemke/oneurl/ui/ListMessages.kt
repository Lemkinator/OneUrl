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

package de.lemke.oneurl.ui

import de.lemke.oneurl.data.DeletedURLs
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Carries what just happened to the list of links, which shows it also when another page reports it and closes. */
@Singleton
class ListMessages @Inject constructor() {
    val message: StateFlow<ListMessage>
        field = MutableStateFlow<ListMessage>(ListMessage.None)

    fun post(content: ListMessage.Content) {
        message.value = content
    }

    fun onHandled(content: ListMessage.Content) {
        message.compareAndSet(content, ListMessage.None)
    }
}

sealed interface ListMessage {
    sealed interface Content : ListMessage

    data object None : ListMessage

    data class LinkCreated(val shortURL: String, val title: String) : Content

    data class LinksDeleted(val deleted: DeletedURLs) : Content
}
