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
import android.content.ContentProvider
import android.content.ContentValues
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
import android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
import android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_STATE
import android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
import android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
import android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.net.toUri
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.textfield.TextInputLayout
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.idleMainLooper
import de.lemke.oneurl.R
import de.lemke.oneurl.data.FakeNetworkMonitor
import de.lemke.oneurl.data.FakePageTitleFetcher
import de.lemke.oneurl.data.FakeShortURLClient
import de.lemke.oneurl.data.URLRepository
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.domain.model.Dagd
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.GenerateURLResult
import de.lemke.oneurl.domain.model.Shareaholic
import de.lemke.oneurl.domain.model.Spoome
import de.lemke.oneurl.domain.model.Tly
import de.lemke.oneurl.domain.model.VgdIsgd
import de.lemke.oneurl.domain.model.Zwsim
import de.lemke.oneurl.domain.testUrl
import de.lemke.oneurl.ui.ProviderActivity.Companion.KEY_MODE
import de.lemke.oneurl.ui.ShortURLQRCodeViewModel.Companion.KEY_SHORT_URL
import dev.oneuiproject.oneui.widget.SwitchItemView
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowClipboardManager
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

private const val NO_FULLSCREEN = IME_FLAG_NO_FULLSCREEN or IME_FLAG_NO_EXTRACT_UI
private const val TEXT_LINE_HEIGHT = 24

private val SWITCHES =
    listOf(R.id.findLinkInTextSwitch, R.id.unwrapRedirectsSwitch, R.id.removeTrackingSwitch, R.id.removeAffiliateCodesSwitch)

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class AddURLActivityTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var userSettings: UserSettings

    @Inject
    lateinit var urlRepository: URLRepository

    @Inject
    lateinit var networkMonitor: FakeNetworkMonitor

    @Inject
    lateinit var pageTitleFetcher: FakePageTitleFetcher

    @Inject
    lateinit var shortURLClient: FakeShortURLClient

    @Inject
    lateinit var listMessages: ListMessages

    @Before
    fun setup() {
        hiltRule.inject()
        userSettings.selectedShortURLProvider = VgdIsgd.Vgd
        pageTitleFetcher.titles["https://example.com"] = "title"
        shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Success("https://short.url/abc")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `the last switch stays above the add button and the navigation bar`() {
        withAddURLActivity { activity, _, _, _ ->
            activity.showNavigationBar()
            activity.findViewById<NestedScrollView>(R.id.form).run { scrollTo(0, getChildAt(0).height) }
            idleMainLooper()
            val button = activity.findViewById<View>(R.id.addUrlFooterButton).boundsInWindow()
            activity.findViewById<View>(R.id.removeAffiliateCodesSwitch).boundsInWindow().bottom shouldBeLessThanOrEqual button.top
            button.bottom shouldBeLessThanOrEqual activity.window.decorView.height - NAVIGATION_BAR_HEIGHT
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", shadows = [ShadowActiveInputMethod::class])
    fun `the add button and the focused field stay above the keyboard`() {
        withAddURLActivity { activity, urlField, _, _ ->
            activity.showKeyboard()
            val button = activity.findViewById<View>(R.id.addUrlFooterButton).boundsInWindow()
            button.bottom shouldBeLessThanOrEqual activity.window.decorView.height - KEYBOARD_HEIGHT
            urlField.hasFocus() shouldBe true
            urlField.boundsInWindow().bottom shouldBeLessThanOrEqual button.top
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land", shadows = [ShadowActiveInputMethod::class])
    fun `every field stays above the add button when it gets the focus in landscape`() {
        withAddURLActivity { activity, _, _, _ ->
            activity.showKeyboard()
            listOf(R.id.textInputLayoutAlias, R.id.textInputLayoutDescription, R.id.textInputLayoutURL).forEach { id ->
                val layout = activity.findViewById<TextInputLayout>(id)
                layout.editText!!.requestFocus()
                idleMainLooper()

                layout.shouldBeReadable(activity)
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land", shadows = [ShadowActiveInputMethod::class])
    fun `the focused field stays on the page when the keyboard opens in landscape`() {
        withAddURLActivity { activity, _, _, _ ->
            activity.showKeyboard()

            activity.findViewById<TextInputLayout>(R.id.textInputLayoutURL).shouldBeReadable(activity)
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `the page starts at its top and shows the whole url field when the form is laid out before the floating bars`() {
        userSettings.lastURL = "https://example.com"
        val controller = Robolectric.buildActivity(AddURLActivity::class.java).create()
        try {
            val activity = controller.get()
            val form = activity.findViewById<NestedScrollView>(R.id.form)
            form.layOutBeforeFloatingBars()
            controller
                .start()
                .postCreate(null)
                .resume()
                .visible()
            idleMainLooper()

            form.scrollY shouldBe 0
            val urlField = activity.findViewById<EditText>(R.id.editTextURL)
            urlField.boundsInWindow().top shouldBeGreaterThanOrEqual
                activity
                    .getLayout()
                    .appBarLayout
                    .boundsInWindow()
                    .bottom
            urlField.boundsInWindow().bottom shouldBeLessThanOrEqual
                activity.findViewById<View>(R.id.addUrlFooterButton).boundsInWindow().top
            urlField.isFocused.shouldBeTrue()
            urlField.selectionStart shouldBe 0
            urlField.selectionEnd shouldBe 19
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `a recreated page keeps the focus in the alias field`() {
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { it.findViewById<EditText>(R.id.editTextAlias).requestFocus().shouldBeTrue() }

            scenario.recreate()
            idleMainLooper()

            scenario.onActivity { it.findViewById<EditText>(R.id.editTextAlias).isFocused.shouldBeTrue() }
        }
    }

    @Test
    fun `a recreated page without a focus puts it in the url field`() {
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity {
                it.findViewById<EditText>(R.id.editTextURL).clearFocus()
                it.window.decorView
                    .findFocus()
                    .shouldBeNull()
            }

            scenario.recreate()
            idleMainLooper()

            scenario.onActivity { it.findViewById<EditText>(R.id.editTextURL).isFocused.shouldBeTrue() }
        }
    }

    @Test
    fun `a short alias shows its rule below the field and sends nothing`() {
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("ab-")
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutAlias) shouldBe "At least 5 characters, only a–z, A–Z, 0–9 and _"
            activity.errorBelow(R.id.textInputLayoutURL).shouldBeNull()
            aliasField.isFocused.shouldBeTrue()
            shortURLClient.created shouldBe emptyList()
        }
    }

    @Test
    fun `a long alias shows the limit below the field`() {
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("a".repeat(31))
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutAlias) shouldBe "At most 30 characters"
        }
    }

    @Test
    fun `an emoji alias of 15 emoji goes out`() {
        userSettings.selectedShortURLProvider = Spoome.Emoji
        shortURLClient.results[Spoome.Emoji] = GenerateURLResult.Success("https://spoo.me/short")
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("😀".repeat(15))
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutAlias).shouldBeNull()
            shortURLClient.created.single().alias shouldBe "😀".repeat(15)
        }
    }

    @Test
    fun `an emoji alias of 16 emoji shows the limit`() {
        userSettings.selectedShortURLProvider = Spoome.Emoji
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("😀".repeat(16))
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutAlias) shouldBe "At most 15 characters"
        }
    }

    @Test
    fun `an alias with other characters names the allowed ones`() {
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("not valid!")
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutAlias) shouldBe "Only a–z, A–Z, 0–9 and _"
        }
    }

    @Test
    fun `a text alias for an emoji provider names emojis`() {
        userSettings.selectedShortURLProvider = Spoome.Emoji
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("abc")
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutAlias) shouldBe "Only Emojis"
        }
    }

    @Test
    fun `a valid, a blank and an unsupported alias show no error`() {
        withAddURLActivity { activity, urlField, aliasField, submit ->
            shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Failure(GenerateURLError.RateLimitExceeded)
            shortURLClient.results[Shareaholic] = GenerateURLResult.Failure(GenerateURLError.RateLimitExceeded)
            urlField.setText("https://example.com")
            listOf("valid_alias", "", "  ").forEach { alias ->
                aliasField.setText(alias)
                submit()
                idleMainLooper()
                activity.errorBelow(R.id.textInputLayoutAlias).shouldBeNull()
            }

            userSettings.selectedShortURLProvider = Shareaholic
            aliasField.setText("not valid!")
            submit()
            idleMainLooper()
            activity.errorBelow(R.id.textInputLayoutAlias).shouldBeNull()
            shortURLClient.created.size shouldBe 4
        }
    }

    @Test
    fun `a new text takes the error away and leaves no gap`() {
        withAddURLActivity { activity, urlField, aliasField, submit ->
            val layout = activity.findViewById<View>(R.id.textInputLayoutAlias)
            urlField.setText("https://example.com")
            aliasField.setText("ab")
            aliasField.requestFocus()
            idleMainLooper()
            val height = layout.height
            submit()
            idleMainLooper()
            layout.height shouldBeGreaterThan height

            aliasField.setText("abc")
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutAlias).shouldBeNull()
            layout.height shouldBe height
        }
    }

    @Test
    fun `another provider takes the alias error away`() {
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("ab")
            submit()
            idleMainLooper()

            userSettings.selectedShortURLProvider = Dagd
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutAlias).shouldBeNull()
        }
    }

    @Test
    fun `a text without a link shows the reason below the field and sends nothing`() {
        withAddURLActivity { activity, urlField, aliasField, submit ->
            aliasField.requestFocus()
            urlField.setText("hallo welt")
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutURL) shouldBe "This is not a link. Example: example.com/page"
            urlField.isFocused.shouldBeTrue()
            shortURLClient.created shouldBe emptyList()
            ShadowDialog.getShownDialogs() shouldBe emptyList()
        }
    }

    @Test
    fun `an empty field asks for a link`() {
        withAddURLActivity { activity, urlField, _, submit ->
            urlField.setText(" ")
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutURL) shouldBe "Enter a link."
        }
    }

    @Test
    @Config(qualifiers = "de")
    fun `the reasons are German on a German device`() {
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("hallo welt")
            aliasField.setText("ab-")
            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutURL) shouldBe "Das ist kein Link. Beispiel: example.com/seite"
            activity.errorBelow(R.id.textInputLayoutAlias) shouldBe "Mindestens 5 Zeichen, nur a–z, A–Z, 0–9 und _"
        }
    }

    @Test
    fun `the reason survives a recreation`() {
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.editTextURL).setText("hallo welt")
                activity.findViewById<View>(R.id.addUrlFooterButton).performClick()
            }
            idleMainLooper()

            scenario.recreate()
            idleMainLooper()

            scenario.onActivity { it.errorBelow(R.id.textInputLayoutURL) shouldBe "This is not a link. Example: example.com/page" }
        }
    }

    @Test
    fun `initial state populates fields from user settings and focuses the url field`() {
        userSettings.lastURL = "https://saved.example.com"
        userSettings.lastAlias = "saved-alias"
        userSettings.lastDescription = "saved description"

        withAddURLActivity { activity, urlField, aliasField, _ ->
            urlField.text.toString() shouldBe "https://saved.example.com"
            aliasField.text.toString() shouldBe "saved-alias"
            activity.findViewById<EditText>(R.id.editTextDescription).text.toString() shouldBe "saved description"
            urlField.isFocused.shouldBeTrue()
        }
    }

    @Test
    fun `paste puts the copied text into the empty link field and leaves`() {
        withAddURLActivity { activity, urlField, _, _ ->
            val pasteButton = activity.findViewById<Button>(R.id.pasteButton)
            pasteButton.isVisible.shouldBeTrue()
            pasteButton.text.toString() shouldBe "Paste"
            activity.setClip(ClipData.newPlainText("link", "https://example.com/a?utm_source=x"))

            pasteButton.performClick()
            idleMainLooper()

            urlField.text.toString() shouldBe "https://example.com/a?utm_source=x"
            urlField.selectionStart shouldBe 34
            pasteButton.isVisible.shouldBeFalse()
            activity.findViewById<View>(R.id.cleanedLink).isVisible.shouldBeTrue()

            urlField.setText("")
            idleMainLooper()
            pasteButton.isVisible.shouldBeTrue()
        }
    }

    @Test
    fun `paste takes a link that was copied as an address`() {
        withAddURLActivity { activity, urlField, _, _ ->
            activity.setClip(ClipData.newRawUri("link", "https://example.com/a".toUri()))

            activity.findViewById<View>(R.id.pasteButton).performClick()

            urlField.text.toString() shouldBe "https://example.com/a"
        }
    }

    @Test
    fun `paste tells when there is no text to paste`() {
        withAddURLActivity { activity, urlField, _, _ ->
            val pasteButton = activity.findViewById<View>(R.id.pasteButton)
            pasteButton.performClick()
            ShadowToast.getTextOfLatestToast() shouldBe "The clipboard holds no text"

            ShadowToast.reset()
            activity.setClip(ClipData.newPlainText("blank", " "))
            pasteButton.performClick()
            ShadowToast.getTextOfLatestToast() shouldBe "The clipboard holds no text"
            urlField.text.toString() shouldBe ""
        }
    }

    @Test
    fun `paste survives a copied file whose app fails`() {
        Robolectric.buildContentProvider(BrokenProvider::class.java).create("broken.provider")
        withAddURLActivity { activity, _, _, _ ->
            activity.setClip(ClipData.newRawUri("file", "content://broken.provider/file".toUri()))

            activity.findViewById<View>(R.id.pasteButton).performClick()

            ShadowToast.getTextOfLatestToast() shouldBe "The clipboard holds no text"
        }
    }

    @Test
    @Config(shadows = [ShadowLockedClipboard::class])
    fun `paste survives a clipboard that refuses the access`() {
        withAddURLActivity { activity, urlField, _, _ ->
            activity.findViewById<View>(R.id.pasteButton).performClick()

            ShadowToast.getTextOfLatestToast() shouldBe "The clipboard holds no text"
            urlField.text.toString() shouldBe ""
        }
    }

    @Test
    fun `a shared link keeps the keyboard closed`() {
        val intent =
            Intent(ApplicationProvider.getApplicationContext(), AddURLActivity::class.java).putExtra("url", "https://shared.example.com")
        ActivityScenario.launch<AddURLActivity>(intent).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.editTextURL).run {
                    text.toString() shouldBe "https://shared.example.com"
                    isFocused.shouldBeFalse()
                }
                activity.window.attributes.softInputMode and SOFT_INPUT_MASK_STATE shouldBe SOFT_INPUT_STATE_HIDDEN
                activity.window.attributes.softInputMode and SOFT_INPUT_MASK_ADJUST shouldBe SOFT_INPUT_ADJUST_RESIZE
            }
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `the keyboard leaves the page visible in landscape`() {
        withAddURLActivity { activity, _, _, _ ->
            listOf(R.id.editTextURL, R.id.editTextAlias, R.id.editTextDescription).forEach { id ->
                activity.findViewById<EditText>(id).imeOptions and NO_FULLSCREEN shouldBe NO_FULLSCREEN
            }
        }
    }

    @Test
    fun `a later state emission does not re-run initViews`() {
        withAddURLActivity { _, _, aliasField, _ ->
            aliasField.setText("user-typed-alias")

            userSettings.selectedShortURLProvider = Shareaholic
            idleMainLooper()

            aliasField.text.toString() shouldBe "user-typed-alias"
        }
    }

    @Test
    fun `provider info button lists the shown feature titles`() {
        withAddURLActivity { activity, _, _, _ ->
            activity.findViewById<View>(R.id.providerIconLayout).contentDescription shouldBe
                "Provider info for v.gd: Hint before redirecting, Custom alias, Analytics"
            activity.findViewById<View>(R.id.providerIcon1).importantForAccessibility shouldBe View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
    }

    @Test
    fun `provider info button lists the preview page hint for da-gd`() {
        userSettings.selectedShortURLProvider = Dagd
        withAddURLActivity { activity, _, _, _ ->
            activity.findViewById<View>(R.id.providerIconLayout).contentDescription shouldBe
                "Provider info for da.gd: Hint before redirecting, Custom alias, Analytics"
        }
    }

    @Test
    fun `provider info button names only the provider when it has no features`() {
        userSettings.selectedShortURLProvider = Shareaholic
        withAddURLActivity { activity, _, _, _ ->
            activity.findViewById<View>(R.id.providerIconLayout).contentDescription shouldBe "Provider info for go.shr.lc"
        }
    }

    @Test
    fun `a selected service without its key leads to its key page`() {
        userSettings.selectedShortURLProvider = Tly.Default
        withAddURLActivity { activity, _, _, _ ->
            activity.findViewById<View>(R.id.missingKey).isVisible.shouldBeTrue()
            val setUp = activity.findViewById<View>(R.id.missingKeySetUp)
            setUp.contentDescription shouldBe "Set up T.LY"

            setUp.performClick()

            val started = shadowOf(activity).nextStartedActivity
            started.component?.className shouldBe KeyActivity::class.java.name
            started.getStringExtra("keyService") shouldBe "Tly"
        }
    }

    @Test
    fun `a service that needs no key shows no key hint`() {
        withAddURLActivity { activity, _, _, _ ->
            activity.findViewById<View>(R.id.missingKey).isVisible.shouldBeFalse()
        }
    }

    @Test
    fun `clicking provider selection opens ProviderActivity for selection`() {
        withAddURLActivity { activity, _, _, _ ->
            activity.findViewById<View>(R.id.providerSelection).performClick()

            val started = shadowOf(activity).nextStartedActivityForResult
            started.intent.component?.className shouldBe ProviderActivity::class.java.name
            started.intent.getStringExtra(KEY_MODE) shouldBe "Select"
            started.options shouldBe null
        }
    }

    @Test
    fun `a resting page has no enabled back callback`() {
        withAddURLActivity { activity, _, _, _ ->
            idleMainLooper()
            activity.onBackPressedDispatcher.hasEnabledCallbacks() shouldBe false
        }
    }

    @Test
    fun `double tap on provider selection opens one ProviderActivity`() {
        withAddURLActivity { activity, _, _, _ ->
            val providerSelection = activity.findViewById<View>(R.id.providerSelection)

            providerSelection.performClick()
            providerSelection.performClick()

            val shadowActivity = shadowOf(activity)
            shadowActivity.nextStartedActivity.component?.className shouldBe ProviderActivity::class.java.name
            shadowActivity.nextStartedActivity shouldBe null
        }
    }

    @Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "w320dp")
    @Test
    fun `initFooterButton uses match_parent width on a compact screen`() {
        withAddURLActivity { activity, _, _, _ ->
            activity.findViewById<View>(R.id.addUrlFooterButton).layoutParams.width shouldBe MATCH_PARENT
        }
    }

    @Config(application = HiltTestApplication::class, sdk = [36], qualifiers = "w480dp")
    @Test
    fun `initFooterButton keeps the default width on a regular screen`() {
        withAddURLActivity { activity, _, _, _ ->
            activity.findViewById<View>(R.id.addUrlFooterButton).layoutParams.width shouldNotBe MATCH_PARENT
        }
    }

    @Test
    fun `renderLoadingState shows progress and disables inputs while the short url is being generated`() {
        val pending = CompletableDeferred<Unit>()
        shortURLClient.gate = pending
        shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Failure(GenerateURLError.RateLimitExceeded)

        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("")
            submit()
            idleMainLooper()

            activity.findViewById<View>(R.id.addUrlFooterProgress).isVisible.shouldBeTrue()
            activity.findViewById<View>(R.id.addUrlFooterButton).isVisible.shouldBeFalse()
            activity.findViewById<TextView>(R.id.addUrlFooterProgressText).text.toString() shouldBe "Creating short link…"
            urlField.isEnabled.shouldBeFalse()
            aliasField.isEnabled.shouldBeFalse()
            activity.findViewById<View>(R.id.providerSelection).isEnabled.shouldBeFalse()

            pending.complete(Unit)
            idleMainLooper()

            activity.findViewById<View>(R.id.addUrlFooterButton).isVisible.shouldBeTrue()
            activity.findViewById<View>(R.id.addUrlFooterProgress).isVisible.shouldBeFalse()
            urlField.isEnabled.shouldBeTrue()
        }
    }

    @Test
    fun `submit with a blank alias and an existing match shows AlreadyShortened dialog that navigates to URLActivity`() {
        val existing = testUrl(shortURL = "https://vgd.io/existing", provider = VgdIsgd.Vgd)
        runBlocking { urlRepository.addURL(existing) }

        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("")
            submit()
            idleMainLooper()

            val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
            dialog shouldNotBe null
            dialog!!
                .findViewById<TextView>(androidx.appcompat.R.id.alertTitle)
                ?.text
                .toString() shouldBe "Link already shortened"
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            // AlertController dispatches the button's DialogInterface.OnClickListener through a
            // Handler message rather than calling it inline from performClick().
            idleMainLooper()

            val started = shadowOf(activity).nextStartedActivityForResult
            started.intent.component?.className shouldBe URLActivity::class.java.name
            started.intent.getStringExtra(KEY_SHORT_URL) shouldBe "https://vgd.io/existing"
            started.options shouldBe null
        }
    }

    @Test
    fun `submit shows an error dialog wired through configureFor on generateURL failure`() {
        networkMonitor.online = false

        withAddURLActivity { _, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("")
            submit()
            idleMainLooper()

            val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
            dialog shouldNotBe null
            dialog!!
                .findViewById<TextView>(androidx.appcompat.R.id.alertTitle)
                ?.text
                .toString() shouldBe "No internet connection"
        }
    }

    @Test
    fun `try again sends the kept entries once more`() {
        userSettings.selectedShortURLProvider = VgdIsgd.Vgd
        shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Failure(GenerateURLError.Timeout("v.gd"))

        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("my_alias")
            submit()
            idleMainLooper()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.text.toString() shouldBe "v.gd is not responding"
            shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Success("https://v.gd/my_alias")

            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            idleMainLooper()

            val create = FakeShortURLClient.Create(VgdIsgd.Vgd, "https://example.com", "my_alias")
            shortURLClient.created shouldBe listOf(create, create)
            activity.isFinishing.shouldBeTrue()
        }
    }

    @Test
    fun `change provider opens the list of providers and keeps the entries`() {
        userSettings.selectedShortURLProvider = VgdIsgd.Vgd
        shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Failure(GenerateURLError.ServiceOffline)

        withAddURLActivity { activity, urlField, _, submit ->
            urlField.setText("https://example.com")
            submit()
            idleMainLooper()

            (ShadowDialog.getLatestDialog() as AlertDialog).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
            idleMainLooper()

            shadowOf(activity)
                .nextStartedActivityForResult.intent.component
                ?.className shouldBe ProviderActivity::class.java.name
            urlField.text.toString() shouldBe "https://example.com"
        }
    }

    @Test
    fun `a taken alias is told under its field, which gets the focus`() {
        userSettings.selectedShortURLProvider = VgdIsgd.Vgd
        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("my_alias")
            mapOf(
                GenerateURLError.AliasAlreadyExists to "Already taken. Try another one, or leave it empty.",
                GenerateURLError.InvalidAlias to "v.gd does not accept this alias. Try another one.",
            ).forEach { (error, text) ->
                urlField.requestFocus()
                shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Failure(error)

                submit()
                idleMainLooper()

                activity.errorBelow(R.id.textInputLayoutAlias) shouldBe text
                aliasField.isFocused.shouldBeTrue()
            }
            ShadowDialog.getLatestDialog().shouldBeNull()
        }
    }

    @Test
    fun `a link over the limit of the provider is told under its field`() {
        userSettings.selectedShortURLProvider = Zwsim
        withAddURLActivity { activity, urlField, _, submit ->
            urlField.setText("https://example.com/" + "a".repeat(481))

            submit()
            idleMainLooper()

            activity.errorBelow(R.id.textInputLayoutURL) shouldBe "This link is too long. zws.im accepts up to 500 characters."
            urlField.isFocused.shouldBeTrue()
            shortURLClient.created shouldBe emptyList()
        }
    }

    @Test
    fun `a second error while the error dialog shows adds no second dialog`() {
        networkMonitor.online = false

        withAddURLActivity { _, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("")
            submit()
            idleMainLooper()
            submit()
            idleMainLooper()

            ShadowDialog.getShownDialogs().size shouldBe 1
            ShadowDialog.getLatestDialog().isShowing.shouldBeTrue()
        }
    }

    @Test
    fun `submit with autoCopyOnCreate copies the short url and finishes`() {
        userSettings.autoCopyOnCreate = true

        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("")
            submit()
            idleMainLooper()

            val clipboard = activity.getSystemService(ClipboardManager::class.java)
            clipboard.primaryClip
                ?.getItemAt(0)
                ?.text
                .toString() shouldBe "https://short.url/abc"
            activity.isFinishing.shouldBeTrue()
        }
    }

    @Test
    fun `submit without autoCopyOnCreate finishes and leaves the copying to the list`() {
        userSettings.autoCopyOnCreate = false

        withAddURLActivity { activity, urlField, aliasField, submit ->
            urlField.setText("https://example.com")
            aliasField.setText("")
            submit()
            idleMainLooper()

            ShadowToast.getTextOfLatestToast() shouldBe null
            listMessages.message.value shouldBe ListMessage.LinkCreated("https://short.url/abc", "title")
            activity.isFinishing.shouldBeTrue()
        }
    }

    @Test
    fun `an error that arrives while the activity is paused shows its dialog once after the resume and not again after recreation`() {
        val pending = CompletableDeferred<Unit>()
        shortURLClient.gate = pending
        shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Failure(GenerateURLError.RateLimitExceeded)

        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.editTextURL).setText("https://example.com")
                activity.findViewById<View>(R.id.addUrlFooterButton).performClick()
            }
            scenario.moveToState(Lifecycle.State.STARTED)
            pending.complete(Unit)
            idleMainLooper()
            ShadowDialog.getShownDialogs().size shouldBe 0

            scenario.moveToState(Lifecycle.State.RESUMED)
            idleMainLooper()
            ShadowDialog.getShownDialogs().size shouldBe 1

            scenario.recreate()
            idleMainLooper()
            ShadowDialog.getShownDialogs().size shouldBe 1
        }
    }

    @Test
    fun `recreating the activity during a submit keeps the typed texts and the loading screen and sends one request`() {
        val pending = CompletableDeferred<Unit>()
        shortURLClient.gate = pending
        shortURLClient.results[VgdIsgd.Vgd] = GenerateURLResult.Failure(GenerateURLError.RateLimitExceeded)

        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.editTextURL).setText("https://example.com")
                activity.findViewById<EditText>(R.id.editTextAlias).setText("typed_alias")
                activity.findViewById<View>(R.id.addUrlFooterButton).performClick()
            }
            idleMainLooper()

            scenario.recreate()
            idleMainLooper()

            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.editTextURL).text.toString() shouldBe "https://example.com"
                activity.findViewById<EditText>(R.id.editTextAlias).text.toString() shouldBe "typed_alias"
                activity.findViewById<View>(R.id.addUrlFooterProgress).isVisible.shouldBeTrue()
                activity.findViewById<View>(R.id.addUrlFooterButton).isVisible.shouldBeFalse()
                activity.findViewById<TextView>(R.id.addUrlFooterProgressText).text.toString() shouldBe "Creating short link…"
            }

            pending.complete(Unit)
            idleMainLooper()

            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.editTextURL).text.toString() shouldBe "https://example.com"
                activity.findViewById<EditText>(R.id.editTextAlias).text.toString() shouldBe "typed_alias"
                activity.findViewById<View>(R.id.addUrlFooterButton).isVisible.shouldBeTrue()
            }
            shortURLClient.created shouldBe listOf(FakeShortURLClient.Create(VgdIsgd.Vgd, "https://example.com", "typed_alias"))
            ShadowDialog.getShownDialogs().size shouldBe 1
        }
    }

    @Test
    fun `a text with a tracked link shows the cleaned link and keeps the field`() {
        withAddURLActivity { activity, urlField, _, _ ->
            urlField.setText("Look at this https://example.com/a?utm_source=x")
            idleMainLooper()

            activity.findViewById<View>(R.id.cleanedLink).isVisible.shouldBeTrue()
            val output = activity.output()
            output.text.toString() shouldBe "Look at this https://example.com/a?utm_source=x"
            output.struckTexts() shouldBe listOf("Look at this ", "?utm_source=x")
            output.spanTexts<ForegroundColorSpan>() shouldBe listOf("Look at this ", "?utm_source=x")
            output.spans<ForegroundColorSpan>().map { it.foregroundColor } shouldBe List(2) { 0xFF6B6B70.toInt() }
            output.contentDescription shouldBe "Cleaned link: https://example.com/a\nRemoved: text around the link, utm_source"
            urlField.text.toString() shouldBe "Look at this https://example.com/a?utm_source=x"
        }
    }

    @Test
    fun `the row stays away for a clean link and leaves with the text`() {
        withAddURLActivity { activity, urlField, _, _ ->
            val row = activity.findViewById<View>(R.id.cleanedLink)
            urlField.setText("https://example.com/a")
            idleMainLooper()
            row.isVisible.shouldBeFalse()

            urlField.setText("https://example.com/a?fbclid=Q")
            idleMainLooper()
            row.isVisible.shouldBeTrue()

            urlField.setText("")
            idleMainLooper()
            row.isVisible.shouldBeFalse()
        }
    }

    @Test
    fun `a part removed twice shows once`() {
        withAddURLActivity { activity, urlField, _, _ ->
            urlField.setText(
                "https://www.google.com/url?q=https%3A%2F%2Fwww.google.com%2Furl%3Fq%3Dhttps%253A%252F%252Fexample.com",
            )
            idleMainLooper()

            activity.output().contentDescription shouldBe "Cleaned link: https://example.com\nRemoved: redirect via www.google.com"
        }
    }

    @Test
    @Config(qualifiers = "de")
    fun `the row is German on a German device`() {
        withAddURLActivity { activity, urlField, _, _ ->
            urlField.setText("https://www.google.com/url?q=https%3A%2F%2Fexample.com%2Fa")
            idleMainLooper()

            activity.output().text.toString() shouldBe "https://www.google.com/url?q=https://example.com/a"
            activity.output().contentDescription shouldBe
                "Bereinigter Link: https://example.com/a\nEntfernt: Weiterleitung über www.google.com"
            activity.row(R.id.removeTrackingSwitch).title shouldBe "Tracking entfernen"
        }
    }

    @Test
    fun `the switches show the stored choice with their title and summary`() {
        userSettings.unwrapRedirects = false

        withAddURLActivity { activity, _, _, _ ->
            val rows = SWITCHES.map { activity.row(it) }

            rows.map { it.isChecked } shouldBe listOf(true, false, true, false)
            rows.map { it.title } shouldBe
                listOf("Find link in text", "Skip redirects", "Remove tracking", "Remove affiliate codes")
            rows[2].textViews() shouldBe listOf("Remove tracking", "Remove parts that track you, e.g. utm_source or fbclid")
        }
    }

    @Test
    fun `a tap on a row switches it, saves it and cleans the text again without touching the field`() {
        withAddURLActivity { activity, urlField, _, _ ->
            val row = activity.row(R.id.removeTrackingSwitch)
            val output = activity.findViewById<View>(R.id.cleanedLink)
            urlField.setText("https://example.com/a?utm_source=x")
            idleMainLooper()
            output.isVisible.shouldBeTrue()

            row.performClick()
            idleMainLooper()

            row.isChecked.shouldBeFalse()
            userSettings.removeTracking.shouldBeFalse()
            output.isVisible.shouldBeFalse()

            row.performClick()
            idleMainLooper()

            userSettings.removeTracking.shouldBeTrue()
            output.isVisible.shouldBeTrue()
            activity.output().contentDescription shouldBe "Cleaned link: https://example.com/a\nRemoved: utm_source"
            urlField.text.toString() shouldBe "https://example.com/a?utm_source=x"
        }
    }

    @Test
    fun `a switch turned off survives a recreation`() {
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.editTextURL).setText("https://example.com/a?utm_source=x")
                activity.row(R.id.removeTrackingSwitch).performClick()
            }
            idleMainLooper()

            scenario.recreate()
            idleMainLooper()

            scenario.onActivity { activity ->
                activity.textOf(R.id.editTextURL) shouldBe "https://example.com/a?utm_source=x"
                activity.row(R.id.removeTrackingSwitch).isChecked.shouldBeFalse()
                activity.findViewById<View>(R.id.cleanedLink).isVisible.shouldBeFalse()
            }
        }
    }

    @Test
    fun `the output survives a recreation`() {
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.findViewById<EditText>(R.id.editTextURL).setText("Look at this https://example.com/a?utm_source=x")
            }
            idleMainLooper()

            scenario.recreate()
            idleMainLooper()

            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.cleanedLink).isVisible.shouldBeTrue()
                val output = activity.output()
                output.text.toString() shouldBe "Look at this https://example.com/a?utm_source=x"
                output.struckTexts() shouldBe listOf("Look at this ", "?utm_source=x")
                output.contentDescription shouldBe "Cleaned link: https://example.com/a\nRemoved: text around the link, utm_source"
            }
        }
    }

    @Test
    fun `a row holds one item for a screen reader and for touch`() {
        withAddURLActivity { activity, _, _, _ ->
            SWITCHES.forEach { id ->
                val switch = (activity.row(id) as ViewGroup).descendants.filterIsInstance<SwitchCompat>().single()
                switch.isClickable.shouldBeFalse()
                switch.isFocusable.shouldBeFalse()
            }
        }
    }

    @Test
    fun `the switches are disabled while the short url is being generated`() {
        val pending = CompletableDeferred<Unit>()
        shortURLClient.gate = pending

        withAddURLActivity { activity, urlField, _, submit ->
            val rows = SWITCHES.map { activity.row(it) }
            urlField.setText("https://example.com/a?utm_source=x")
            idleMainLooper()
            rows.map { it.isEnabled } shouldBe listOf(true, true, true, true)

            submit()
            idleMainLooper()
            rows.map { it.isEnabled } shouldBe listOf(false, false, false, false)

            pending.complete(Unit)
            idleMainLooper()
        }
    }

    @Test
    fun `the output has the text size of the field`() {
        withAddURLActivity { activity, urlField, _, _ ->
            urlField.setText("https://example.com/a?fbclid=Q")
            idleMainLooper()

            activity.output().textSize shouldBe urlField.textSize
        }
    }

    @Test
    fun `the output has the text size of the field at a large font scale`() {
        RuntimeEnvironment.setFontScale(2f)

        withAddURLActivity { activity, urlField, _, _ ->
            urlField.setText("https://example.com/a?fbclid=Q")
            idleMainLooper()

            activity.output().textSize shouldBe urlField.textSize
        }
    }

    @Test
    fun `the output stands directly below the url field`() {
        withAddURLActivity { activity, urlField, _, _ ->
            val card = activity.findViewById<ViewGroup>(R.id.urlInputLayout)
            val fieldLayout = card.getChildAt(card.indexOfChild(activity.output()) - 1) as ViewGroup

            fieldLayout.descendants.contains(urlField).shouldBeTrue()
        }
    }

    @Test
    fun `the output is not set again while the link loads`() {
        val pending = CompletableDeferred<Unit>()
        shortURLClient.gate = pending

        withAddURLActivity { activity, urlField, _, submit ->
            var changes = 0
            urlField.setText("https://example.com/a?utm_source=x")
            idleMainLooper()
            activity.output().addTextChangedListener { changes++ }

            submit()
            idleMainLooper()

            activity.findViewById<View>(R.id.addUrlFooterProgress).isVisible.shouldBeTrue()
            changes shouldBe 0
            pending.complete(Unit)
            idleMainLooper()
        }
    }

    @Test
    fun `a switch that changes only what is crossed out updates the output`() {
        withAddURLActivity { activity, urlField, _, _ ->
            val link = "https://www.amazon.de/dp/B0?tag=blog-21&fbclid=Q"
            urlField.setText(link)
            idleMainLooper()
            activity.output().struckTexts() shouldBe listOf("&fbclid=Q")

            activity.row(R.id.removeAffiliateCodesSwitch).performClick()
            idleMainLooper()

            activity.output().struckTexts() shouldBe listOf("?tag=blog-21", "&fbclid=Q")
            activity.output().text.toString() shouldBe link
        }
    }

    @Test
    fun `with the cleaning switches off there is no row and the typed link goes out`() {
        userSettings.findLinkInText = false
        userSettings.unwrapRedirects = false
        userSettings.removeTracking = false

        withAddURLActivity { activity, urlField, _, submit ->
            urlField.setText("https://example.com/a?utm_source=x")
            idleMainLooper()
            activity.findViewById<View>(R.id.cleanedLink).isVisible.shouldBeFalse()

            submit()
            idleMainLooper()
            shortURLClient.created.single().longURL shouldBe "https://example.com/a?utm_source=x"
        }
    }

    /** The bars leave less room than one field, so its text line is what has to stay free. */
    private fun TextInputLayout.shouldBeReadable(activity: AddURLActivity) {
        boundsInWindow().bottom shouldBeLessThanOrEqual activity.findViewById<View>(R.id.addUrlFooterContainer).boundsInWindow().top
        editText!!.boundsInWindow().bottom shouldBeGreaterThanOrEqual
            activity.findViewById<View>(R.id.form).boundsInWindow().top + TEXT_LINE_HEIGHT
    }

    private fun AddURLActivity.setClip(clip: ClipData) = getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)

    private fun AddURLActivity.errorBelow(id: Int): String? = findViewById<TextInputLayout>(id).error?.toString()

    private fun AddURLActivity.row(id: Int): SwitchItemView = findViewById(id)

    private fun AddURLActivity.output(): TextView = findViewById(R.id.cleanedLink)

    private fun TextView.struckTexts(): List<String> = spanTexts<StrikethroughSpan>()

    private inline fun <reified T : Any> TextView.spans(): List<T> {
        val spanned = text as Spanned
        return spanned.getSpans(0, spanned.length, T::class.java).sortedBy(spanned::getSpanStart)
    }

    private inline fun <reified T : Any> TextView.spanTexts(): List<String> {
        val spanned = text as Spanned
        return spans<T>().map { spanned.substring(spanned.getSpanStart(it), spanned.getSpanEnd(it)) }
    }

    private fun View.textViews(): List<String> =
        (this as ViewGroup)
            .descendants
            .filter { it is TextView && it !is SwitchCompat && it.isVisible }
            .map { (it as TextView).text.toString() }
            .toList()

    private fun AddURLActivity.textOf(id: Int): String = findViewById<TextView>(id).text.toString()

    private fun withAddURLActivity(
        block: (activity: AddURLActivity, urlField: EditText, aliasField: EditText, submit: () -> Unit) -> Unit,
    ) {
        ActivityScenario.launch(AddURLActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val urlField = activity.findViewById<EditText>(R.id.editTextURL)
                val aliasField = activity.findViewById<EditText>(R.id.editTextAlias)
                val footerButton = activity.findViewById<View>(R.id.addUrlFooterButton)
                block(activity, urlField, aliasField) { footerButton.performClick() }
            }
        }
    }
}

@Implements(ClipboardManager::class)
class ShadowLockedClipboard : ShadowClipboardManager() {
    @Implementation
    override fun getPrimaryClip(): ClipData = throw SecurityException("locked")
}

/** Fails on every access, as the provider of a broken app does. */
class BrokenProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri): String = error("broken")

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ) = error("broken")

    override fun insert(
        uri: Uri,
        values: ContentValues?,
    ) = error("broken")

    override fun delete(
        uri: Uri,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = error("broken")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = error("broken")

    override fun openTypedAssetFile(
        uri: Uri,
        mimeTypeFilter: String,
        opts: Bundle?,
    ) = error("broken")
}
