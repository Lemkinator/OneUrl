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

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.text.SpannableString
import android.text.Spanned
import android.text.style.UnderlineSpan
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
import android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeApiKeyStore
import de.lemke.oneurl.data.FakeKeyCheckClient
import de.lemke.oneurl.data.KeyCheck
import de.lemke.oneurl.di.ClockModule
import de.lemke.oneurl.domain.model.ApiKey
import de.lemke.oneurl.domain.model.KeyService
import dev.oneuiproject.oneui.layout.ToolbarLayout
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldStartWith
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

private const val STORED_KEY = "0123456789ab3f9a"

@HiltAndroidTest
@UninstallModules(ClockModule::class)
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class KeyActivityTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @BindValue
    val clock: Clock =
        Clock.fixed(
            LocalDateTime.parse("2026-12-30T12:00").atZone(ZoneId.systemDefault()).toInstant(),
            ZoneId.systemDefault(),
        )

    @Inject
    lateinit var apiKeys: FakeApiKeyStore

    @Inject
    lateinit var keyCheckClient: FakeKeyCheckClient

    @Before
    fun setup() {
        hiltRule.inject()
    }

    @Test
    fun `the page explains why and how in numbered steps`() {
        withKeyPage { activity ->
            (activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ToolbarLayout).expandedTitle.toString() shouldBe
                "Set up T.LY"
            activity.text(R.id.keyGuideTitle) shouldBe "T.LY needs a key"
            activity.text(R.id.keyGuideReason) shouldStartWith "A key connects OneURL to your T.LY account."
            val steps = activity.findViewById<ViewGroup>(R.id.keySteps).children.toList()
            steps.map { it.findViewById<TextView>(R.id.keyStepNumber).text.toString() } shouldBe steps.indices.map { "${it + 1}" }
            steps
                .last()
                .findViewById<TextView>(R.id.keyStepText)
                .text
                .toString() shouldBe
                "Copy the key right away: T.LY shows it only once"
            steps.all(ViewCompat::isScreenReaderFocusable).shouldBeTrue()
        }
    }

    @Test
    fun `the keyboard leaves the page visible in landscape`() {
        withKeyPage { activity ->
            val flags = IME_FLAG_NO_FULLSCREEN or IME_FLAG_NO_EXTRACT_UI
            activity.keyInput().imeOptions and flags shouldBe flags
        }
    }

    @Test
    fun `the button opens the key page of the service once`() {
        withKeyPage { activity ->
            val button = activity.findViewById<TextView>(R.id.openKeyPage)
            button.performClick()
            button.performClick()

            shadowOf(activity).nextStartedActivity.data.toString() shouldBe "https://t.ly/settings#/api"
            shadowOf(activity).nextStartedActivity shouldBe null
        }
    }

    @Test
    fun `a pasted key is checked and saved`() {
        copyToClipboard("$STORED_KEY\n")
        withKeyPage { activity ->
            activity.isShown(R.id.pasteKey).shouldBeTrue()

            activity.click(R.id.pasteKey)
            activity.keyInput().text.toString() shouldBe STORED_KEY
            activity.keyInput().selectionEnd shouldBe STORED_KEY.length
            activity.isShown(R.id.pasteKey).shouldBeFalse()

            activity.click(R.id.checkKey)
            apiKeys.apiKey shouldBe ApiKey.ofOrNull(STORED_KEY)
            activity.isShown(R.id.keyEditor).shouldBeFalse()
            activity.isShown(R.id.checkKey).shouldBeFalse()
            activity.text(R.id.savedKeyText) shouldEndWith "• 3f9a"
            activity.text(R.id.savedKeyState) shouldStartWith "Works · checked at 12:00"
        }
    }

    @Test
    fun `an empty clipboard shows its reason below the field`() {
        withKeyPage { activity ->
            activity.click(R.id.pasteKey)

            activity.keyError() shouldBe "There is no text in the clipboard."
            activity.offersFirstCheck()
        }
    }

    @Test
    fun `an empty field shows its reason and offers the first check`() {
        withKeyPage { activity ->
            activity.click(R.id.checkKey)

            activity.keyError() shouldBe "Enter or paste a key."
            activity.offersFirstCheck()
        }
    }

    @Test
    fun `an unreadable stored key shows its reason and offers the first check`() {
        apiKeys.failing = true
        withKeyPage { activity ->
            activity.keyError() shouldBe "The saved key can\u2019t be read. Enter it again."
            activity.offersFirstCheck()
        }
    }

    @Test
    fun `the title asks for a key only while none is stored`() {
        withKeyPage { activity ->
            activity.text(R.id.keyGuideTitle) shouldBe "T.LY needs a key"

            activity.keyInput().setText(STORED_KEY)
            activity.click(R.id.checkKey)
            activity.text(R.id.keyGuideTitle) shouldBe "Key for T.LY"

            activity.click(R.id.replaceKey)
            activity.text(R.id.keyGuideTitle) shouldBe "Key for T.LY"
        }
    }

    @Test
    @Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "de")
    fun `the title of a stored key is neutral in German`() {
        apiKeys.apiKey = ApiKey.ofOrNull(STORED_KEY)
        withKeyPage { activity -> activity.text(R.id.keyGuideTitle) shouldBe "Schl\u00fcssel f\u00fcr T.LY" }
    }

    @Test
    fun `a refused key keeps the text, shows the reason and can be checked again`() {
        keyCheckClient.result = KeyCheck.Unknown
        withKeyPage { activity ->
            activity.isShown(R.id.keyHint).shouldBeTrue()
            activity.text(R.id.keyHint) shouldBe "Stays on this device. Not in the export."
            activity.keyInput().setText("abc123")
            activity.click(R.id.checkKey)

            activity.keyError() shouldBe "T.LY does not know this key. Copy all of it, or create a new one."
            activity.keyInput().text.toString() shouldBe "abc123"
            activity.isShown(R.id.keyHint).shouldBeFalse()
            activity.isShown(R.id.checkKey).shouldBeFalse()
            activity.isShown(R.id.checkKeyAgain).shouldBeTrue()

            keyCheckClient.result = KeyCheck.Accepted
            activity.click(R.id.checkKeyAgain)
            apiKeys.apiKey shouldBe ApiKey.ofOrNull("abc123")
        }
    }

    @Test
    fun `a running check locks the field and names itself on the button`() {
        keyCheckClient.gate = CompletableDeferred()
        withKeyPage { activity ->
            activity.keyInput().setText("abc123")
            activity.keyInput().onEditorAction(EditorInfo.IME_ACTION_NEXT)
            activity.keyInput().isEnabled.shouldBeTrue()
            activity.keyInput().onEditorAction(EditorInfo.IME_ACTION_DONE)
            idleMainLooper()

            activity.keyInput().isEnabled.shouldBeFalse()
            activity.text(R.id.checkKey) shouldBe "Checking…"
            activity.findViewById<View>(R.id.checkKey).isEnabled.shouldBeFalse()
        }
    }

    @Test
    fun `a stored key shows its ending, never the key, and can be replaced`() {
        apiKeys.apiKey = ApiKey.ofOrNull(STORED_KEY)
        withKeyPage { activity ->
            activity.text(R.id.savedKeyText) shouldBe "•••••••••••• 3f9a"
            activity.findViewById<View>(R.id.savedKeyText).contentDescription shouldBe "Saved key, ends with 3f9a"
            activity.text(R.id.savedKeyState) shouldBe "Saved"

            activity.click(R.id.replaceKey)

            activity.keyInput().text.toString() shouldBe ""
            activity.text(R.id.keyHint) shouldBe "The saved key stays until the new one works."
        }
    }

    @Test
    fun `replacing can be cancelled while no check runs`() {
        apiKeys.apiKey = ApiKey.ofOrNull(STORED_KEY)
        withKeyPage { activity ->
            activity.click(R.id.replaceKey)
            activity.text(R.id.cancelReplace) shouldBe "Cancel"
            activity.click(R.id.cancelReplace)

            activity.isShown(R.id.savedKey).shouldBeTrue()
            activity.isShown(R.id.keyEditor).shouldBeFalse()
            apiKeys.apiKey shouldBe ApiKey.ofOrNull(STORED_KEY)

            activity.click(R.id.replaceKey)
            activity.keyInput().setText("abc123")
            keyCheckClient.gate = CompletableDeferred()
            activity.click(R.id.checkKey)
            activity.findViewById<View>(R.id.cancelReplace).isEnabled.shouldBeFalse()
        }
    }

    @Test
    fun `a first key has nothing to cancel`() {
        withKeyPage { activity -> activity.isShown(R.id.cancelReplace).shouldBeFalse() }
    }

    @Test
    fun `screenshots are blocked only while the key field shows`() {
        withKeyPage { activity ->
            activity.blocksScreenshots().shouldBeTrue()

            activity.keyInput().setText(STORED_KEY)
            activity.click(R.id.checkKey)
            activity.blocksScreenshots().shouldBeFalse()
            activity.keyInput().text.toString() shouldBe ""

            activity.click(R.id.replaceKey)
            activity.blocksScreenshots().shouldBeTrue()

            activity.keyInput().setText("abc123")
            activity.click(R.id.cancelReplace)
            activity.blocksScreenshots().shouldBeFalse()
            activity.keyInput().text.toString() shouldBe ""
        }
    }

    @Test
    fun `a short stored key shows no part of itself`() {
        apiKeys.apiKey = ApiKey.ofOrNull("abc123")
        withKeyPage { activity ->
            activity.text(R.id.savedKeyText) shouldBe "••••••••••••"
            activity.findViewById<View>(R.id.savedKeyText).contentDescription shouldBe "Saved key"
        }
    }

    @Test
    fun `removing asks first`() {
        apiKeys.apiKey = ApiKey.ofOrNull(STORED_KEY)
        withKeyPage { activity ->
            activity.click(R.id.removeKey)
            apiKeys.apiKey shouldBe ApiKey.ofOrNull(STORED_KEY)

            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            idleMainLooper()

            apiKeys.apiKey shouldBe null
            activity.isShown(R.id.keyEditor).shouldBeTrue()
        }
    }

    @Test
    fun `a key that cannot be removed stays and says so`() {
        apiKeys.apiKey = ApiKey.ofOrNull(STORED_KEY)
        withKeyPage { activity ->
            activity.isShown(R.id.keyNotRemoved).shouldBeFalse()
            activity.click(R.id.removeKey)
            apiKeys.failing = true
            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            idleMainLooper()

            activity.isShown(R.id.keyNotRemoved).shouldBeTrue()
            activity.isShown(R.id.savedKey).shouldBeTrue()
        }
    }

    @Test
    fun `the card stays hidden until the stored key is read`() {
        apiKeys.gate = CompletableDeferred()
        withKeyPage { activity ->
            activity.isShown(R.id.keyCard).shouldBeFalse()
            activity.isShown(R.id.checkKey).shouldBeFalse()
        }
    }

    @Test
    fun `a recreation keeps one page with the typed key`() {
        ActivityScenario.launch<KeyActivity>(keyPageIntent()).use { scenario ->
            idleMainLooper()
            scenario.onActivity { it.keyInput().setText("abc123") }
            scenario.recreate()
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.supportFragmentManager.fragments.count { it is KeyFragment } shouldBe 1
                activity.keyInput().text.toString() shouldBe "abc123"
            }
        }
    }

    @Test
    fun `an intent without a known service finishes the page`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(Intent(context, KeyActivity::class.java), keyPageIntent().putExtra("keyService", "Gone")).forEach { intent ->
            ActivityScenario.launch<KeyActivity>(intent).use { it.state shouldBe Lifecycle.State.DESTROYED }
        }
    }

    @Test
    fun `inserted text keeps its spans while whitespace is dropped`() {
        withKeyPage { activity ->
            val underline = UnderlineSpan()
            val inserted = SpannableString("ab\ncd").apply { setSpan(underline, 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }

            val text = checkNotNull(activity.keyInput().text)
            text.insert(0, inserted)

            text.toString() shouldBe "abcd"
            text.getSpanStart(underline) shouldBe 0
            text.getSpanEnd(underline) shouldBe 4
        }
    }

    @Test
    fun `inserted text keeps its composing range while whitespace is dropped`() {
        withKeyPage { activity ->
            val inserted = SpannableString("ab\ncd")
            BaseInputConnection.setComposingSpans(inserted)

            val text = checkNotNull(activity.keyInput().text)
            text.insert(0, inserted)

            text.toString() shouldBe "abcd"
            BaseInputConnection.getComposingSpanStart(text) shouldBe 0
            BaseInputConnection.getComposingSpanEnd(text) shouldBe 4
        }
    }

    @Test
    fun `text inserted into a typed key drops its line break and keeps the cursor`() {
        withKeyPage { activity ->
            val input = activity.keyInput()
            input.setText("abcd")
            input.setSelection(2)

            checkNotNull(input.text).insert(2, "x\n")
            idleMainLooper()

            input.text.toString() shouldBe "abxcd"
            input.selectionStart shouldBe 3
            input.selectionEnd shouldBe 3
        }
    }

    @Test
    fun `clearing the typed key offers paste again`() {
        withKeyPage { activity ->
            activity.keyInput().setText("abc123")
            activity.isShown(R.id.pasteKey).shouldBeFalse()

            activity.keyInput().setText("")

            activity.keyInput().text.toString() shouldBe ""
            activity.isShown(R.id.pasteKey).shouldBeTrue()
        }
    }

    private fun clipboard(): ClipboardManager =
        ApplicationProvider.getApplicationContext<Context>().getSystemService(ClipboardManager::class.java)

    private fun copyToClipboard(text: String) = clipboard().setPrimaryClip(ClipData.newPlainText("key", text))

    private fun keyPageIntent(): Intent = KeyActivity.intent(ApplicationProvider.getApplicationContext(), KeyService.Tly)

    private fun withKeyPage(block: (KeyActivity) -> Unit) {
        ActivityScenario.launch<KeyActivity>(keyPageIntent()).use { scenario ->
            idleMainLooper()
            scenario.onActivity(block)
        }
    }

    private fun KeyActivity.text(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun KeyActivity.isShown(id: Int): Boolean = findViewById<View>(id).isVisible

    private fun KeyActivity.keyInput(): TextInputEditText = findViewById(R.id.keyInput)

    private fun KeyActivity.offersFirstCheck() {
        isShown(R.id.checkKey).shouldBeTrue()
        isShown(R.id.checkKeyAgain).shouldBeFalse()
    }

    private fun KeyActivity.keyError(): String? = findViewById<TextInputLayout>(R.id.keyInputLayout).error?.toString()

    private fun KeyActivity.click(id: Int) {
        findViewById<View>(id).performClick()
        idleMainLooper()
    }
}
