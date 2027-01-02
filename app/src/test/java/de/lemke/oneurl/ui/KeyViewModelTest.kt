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

import androidx.lifecycle.SavedStateHandle
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.FakeKeyCheckClient
import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.KeyCheck
import de.lemke.oneurl.domain.CheckAndSaveKeyUseCase
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.ShouldSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher

private const val OLD_KEY = "0123456789abcdef-old1"
private const val NEW_KEY = "0123456789abcdef-new2"

@OptIn(ExperimentalCoroutinesApi::class)
class KeyViewModelTest : ShouldSpec(
    {
        val now = Instant.parse("2026-12-30T12:00:00Z")
        lateinit var store: FakeApiKeyStore
        lateinit var client: FakeKeyCheckClient
        lateinit var networkMonitor: FakeNetworkMonitor

        fun newViewModel(handle: SavedStateHandle = SavedStateHandle(mapOf("keyService" to "Tly"))) =
            KeyViewModel(
                handle,
                store,
                CheckAndSaveKeyUseCase(networkMonitor, client, store, UnconfinedTestDispatcher()),
                Clock.fixed(now, ZoneOffset.UTC),
            )

        beforeEach {
            store = FakeApiKeyStore()
            client = FakeKeyCheckClient()
            networkMonitor = FakeNetworkMonitor()
        }

        should("init without a service fails") {
            shouldThrow<IllegalStateException> { newViewModel(SavedStateHandle()) }
                .message shouldBe "KeyFragment needs the keyService argument"
        }

        should("state is Loading until the stored key is read") {
            store.gate = CompletableDeferred()
            val viewModel = newViewModel()
            viewModel.state.value shouldBe KeyUiState.Loading

            viewModel.onKeyTyped("ignored")
            viewModel.onCheck()
            viewModel.state.value shouldBe KeyUiState.Loading

            store.gate?.complete(Unit)
            viewModel.state.value shouldBe KeyUiState.Editing()
        }

        should("a stored key shows its ending and no check time") {
            store.apiKey = ApiKey.ofOrNull(OLD_KEY)

            newViewModel().state.value shouldBe KeyUiState.Saved(ending = "old1", checkedAt = null)
        }

        should("an unreadable stored key asks for a new one") {
            store.failing = true

            newViewModel().state.value shouldBe KeyUiState.Editing(problem = KeyProblem.Unreadable)
        }

        should("onCheck saves an accepted key with the time of the check") {
            val viewModel = newViewModel()

            viewModel.onKeyTyped(NEW_KEY)
            viewModel.onCheck()

            viewModel.state.value shouldBe KeyUiState.Saved(ending = "new2", checkedAt = now)
            store.apiKey shouldBe ApiKey.ofOrNull(NEW_KEY)
        }

        should("onCheck checks once while a check runs and keeps the text") {
            client.gate = CompletableDeferred()
            val viewModel = newViewModel()
            viewModel.onKeyTyped(NEW_KEY)

            viewModel.onCheck()
            viewModel.onCheck()

            viewModel.state.value shouldBe KeyUiState.Editing(text = NEW_KEY, isChecking = true)
            client.checked.size shouldBe 1
        }

        should("onCheck shows why a key is not saved and keeps the text") {
            mapOf(
                KeyCheck.Unknown to KeyProblem.Unknown,
                KeyCheck.NoAccess to KeyProblem.NoAccess,
                KeyCheck.NoAnswer to KeyProblem.NoAnswer,
            ).forEach { (check, problem) ->
                withClue(check) {
                    client.result = check
                    val viewModel = newViewModel()
                    viewModel.onKeyTyped(NEW_KEY)

                    viewModel.onCheck()

                    viewModel.state.value shouldBe KeyUiState.Editing(text = NEW_KEY, problem = problem)
                    store.apiKey shouldBe null
                }
            }
        }

        should("onCheck without a connection or a working store shows the reason") {
            val viewModel = newViewModel()
            viewModel.onKeyTyped(NEW_KEY)
            networkMonitor.online = false
            viewModel.onCheck()
            viewModel.state.value shouldBe KeyUiState.Editing(text = NEW_KEY, problem = KeyProblem.NoConnection)

            networkMonitor.online = true
            store.failing = true
            viewModel.onCheck()
            viewModel.state.value shouldBe KeyUiState.Editing(text = NEW_KEY, problem = KeyProblem.NotSaved)
        }

        should("onCheck with an empty field asks for a key and sends nothing") {
            val viewModel = newViewModel()

            viewModel.onCheck()

            viewModel.state.value shouldBe KeyUiState.Editing(problem = KeyProblem.Empty)
            client.checked shouldBe emptyList()
        }

        should("typing clears the reason, the same text keeps it") {
            val viewModel = newViewModel()
            viewModel.onCheck()

            viewModel.onKeyTyped("")
            viewModel.state.value shouldBe KeyUiState.Editing(problem = KeyProblem.Empty)

            viewModel.onKeyTyped("a")
            viewModel.state.value shouldBe KeyUiState.Editing(text = "a")
        }

        should("onPaste takes the key without white space") {
            val viewModel = newViewModel()

            viewModel.onPaste(" abc\n123\t")

            viewModel.state.value shouldBe KeyUiState.Editing(text = "abc123")
        }

        should("onPaste with nothing to paste shows the reason") {
            val viewModel = newViewModel()

            viewModel.onPaste(" \n")

            viewModel.state.value shouldBe KeyUiState.Editing(problem = KeyProblem.EmptyClipboard)
        }

        should("onReplace keeps the old key until the new one works") {
            store.apiKey = ApiKey.ofOrNull(OLD_KEY)
            val viewModel = newViewModel()

            viewModel.onReplace()
            viewModel.state.value shouldBe KeyUiState.Editing(savedKey = KeyUiState.Saved(ending = "old1", checkedAt = null))

            client.result = KeyCheck.Unknown
            viewModel.onKeyTyped(NEW_KEY)
            viewModel.onCheck()
            store.apiKey shouldBe ApiKey.ofOrNull(OLD_KEY)

            client.result = KeyCheck.Accepted
            viewModel.onCheck()
            store.apiKey shouldBe ApiKey.ofOrNull(NEW_KEY)
            viewModel.state.value shouldBe KeyUiState.Saved(ending = "new2", checkedAt = now)
        }

        should("onCancelReplace returns to the saved key and drops the typed one") {
            store.apiKey = ApiKey.ofOrNull(OLD_KEY)
            val viewModel = newViewModel()
            client.result = KeyCheck.Unknown
            viewModel.onReplace()
            viewModel.onKeyTyped(NEW_KEY)
            viewModel.onCheck()

            viewModel.onCancelReplace()

            viewModel.state.value shouldBe KeyUiState.Saved(ending = "old1", checkedAt = null)
            store.apiKey shouldBe ApiKey.ofOrNull(OLD_KEY)
        }

        should("onCancelReplace without a saved key and onReplace without one change nothing") {
            val viewModel = newViewModel()
            viewModel.onKeyTyped(NEW_KEY)

            viewModel.onCancelReplace()
            viewModel.onReplace()

            viewModel.state.value shouldBe KeyUiState.Editing(text = NEW_KEY)
        }

        should("onCancelReplace on a saved key changes nothing") {
            store.apiKey = ApiKey.ofOrNull(OLD_KEY)
            val viewModel = newViewModel()

            viewModel.onCancelReplace()

            viewModel.state.value shouldBe KeyUiState.Saved(ending = "old1", checkedAt = null)
        }

        should("onReplace with the stored key shows it as checked") {
            store.apiKey = ApiKey.ofOrNull(OLD_KEY)
            val viewModel = newViewModel()

            viewModel.onReplace()
            viewModel.onKeyTyped(OLD_KEY)
            viewModel.onCheck()

            viewModel.state.value shouldBe KeyUiState.Saved(ending = "old1", checkedAt = now)
        }

        should("a key saved elsewhere shows no check time") {
            val viewModel = newViewModel()
            viewModel.onKeyTyped(NEW_KEY)
            viewModel.onCheck()

            store.set(KeyService.Tly, ApiKey.ofOrNull(OLD_KEY))

            viewModel.state.value shouldBe KeyUiState.Saved(ending = "old1", checkedAt = null)
        }

        should("onRemove removes the key and offers the empty field") {
            store.apiKey = ApiKey.ofOrNull(OLD_KEY)
            val viewModel = newViewModel()

            viewModel.onRemove()

            store.apiKey shouldBe null
            viewModel.state.value shouldBe KeyUiState.Editing()
        }

        should("onRemove keeps the key and says so when the store fails") {
            store.apiKey = ApiKey.ofOrNull(OLD_KEY)
            val viewModel = newViewModel()
            store.failing = true

            viewModel.onRemove()

            viewModel.state.value shouldBe KeyUiState.Saved(ending = "old1", checkedAt = null, removeFailed = true)
        }

        should("onRemove while a key is typed changes nothing when the store fails") {
            val viewModel = newViewModel()
            store.failing = true

            viewModel.onRemove()

            viewModel.state.value shouldBe KeyUiState.Editing()
        }

        should("toString of the state hides the typed key") {
            KeyUiState.Editing(text = NEW_KEY).toString() shouldNotContain NEW_KEY
        }
    },
)
