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

import android.app.Activity.RESULT_CANCELED
import android.app.Activity.RESULT_FIRST_USER
import android.app.Activity.RESULT_OK
import android.content.ClipboardManager
import android.content.DialogInterface
import android.content.Intent
import android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.SystemClock
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.PopupMenu
import androidx.appcompat.widget.SeslSeekBar
import androidx.core.widget.NestedScrollView
import androidx.lifecycle.ViewModelProvider
import androidx.picker3.app.SeslColorPickerDialog
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.PausableDispatcher
import de.lemke.commonutils.RecordingDocumentsProvider
import de.lemke.commonutils.ShadowFileProvider
import de.lemke.commonutils.cacheFileOf
import de.lemke.commonutils.cacheWriteUriPattern
import de.lemke.commonutils.hasPngSignature
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.receivePickerResult
import de.lemke.commonutils.returnFromLaunchedScreen
import de.lemke.commonutils.ui.utils.BitmapExport
import de.lemke.commonutils.ui.utils.BitmapExporter
import de.lemke.commonutils.ui.utils.FakeInAppReview
import de.lemke.commonutils.ui.utils.singleLaunchActivity
import de.lemke.oneurl.R
import de.lemke.oneurl.data.UserSettings
import de.lemke.oneurl.di.BitmapExporterModule
import dev.oneuiproject.oneui.layout.ToolbarLayout
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldMatch
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36], shadows = [ShadowFileProvider::class])
@UninstallModules(BitmapExporterModule::class)
class GenerateQRCodeActivityTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    private val ioDispatcher = PausableDispatcher(Dispatchers.Main)

    @BindValue
    @JvmField
    val bitmapExporter: BitmapExporter = bitmapExporterOn(ioDispatcher)

    @Inject
    lateinit var userSettings: UserSettings

    @Inject
    lateinit var inAppReview: FakeInAppReview

    @Before
    fun setup() {
        hiltRule.inject()
        userSettings.qrURL = "https://example.com"
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `the options card leaves room for the preview on a small phone`() {
        withActivity { activity ->
            activity.showNavigationBar()
            val card = activity.findViewById<View>(R.id.optionsCard).boundsInWindow()
            val appBarBottom =
                activity
                    .findViewById<ToolbarLayout>(R.id.toolbar_layout)
                    .appBarLayout
                    .boundsInWindow()
                    .bottom
            card.height() shouldBeLessThanOrEqual 384
            card.top shouldBeGreaterThan appBarBottom
            card.bottom shouldBeLessThanOrEqual activity.window.decorView.height - NAVIGATION_BAR_HEIGHT
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp")
    fun `the preview scrolls clear of the options card`() {
        withActivity { activity ->
            activity.findViewById<NestedScrollView>(R.id.preview).run { scrollTo(0, getChildAt(0).height) }
            idleMainLooper()
            activity.findViewById<View>(R.id.qr_code).boundsInWindow().bottom shouldBeLessThanOrEqual
                activity.findViewById<View>(R.id.optionsCard).boundsInWindow().top
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp", shadows = [ShadowActiveInputMethod::class])
    fun `the text field stays between the app bar and the keyboard`() {
        withActivity { activity ->
            activity.showKeyboard()
            val field = activity.findViewById<View>(R.id.editTextURL).boundsInWindow()
            field.top shouldBeGreaterThan
                activity
                    .findViewById<ToolbarLayout>(R.id.toolbar_layout)
                    .appBarLayout
                    .boundsInWindow()
                    .bottom
            field.bottom shouldBeLessThanOrEqual activity.window.decorView.height - KEYBOARD_HEIGHT
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h1200dp")
    fun `the options card shows every option on a tall page`() {
        withActivity { activity ->
            val options = activity.findViewById<View>(R.id.options)
            options.height shouldBe activity.findViewById<View>(R.id.optionsContent).height
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `the options stand beside the preview in landscape and scroll clear of the navigation bar`() {
        withActivity { activity ->
            activity.showNavigationBar()
            val sidePanel = activity.findViewById<NestedScrollView>(R.id.sidePanel)
            sidePanel.boundsInWindow().left shouldBe activity.findViewById<View>(R.id.preview).boundsInWindow().right
            sidePanel.scrollTo(0, sidePanel.getChildAt(0).height)
            activity.findViewById<View>(R.id.color_button_foreground).boundsInWindow().bottom shouldBeLessThanOrEqual
                activity.window.decorView.height - NAVIGATION_BAR_HEIGHT
        }
    }

    @Test
    fun `the url field takes the focus with its text selected after the first layout`() {
        val controller = Robolectric.buildActivity(GenerateQRCodeActivity::class.java).create()
        try {
            val activity = controller.get()
            val focusInLayouts = mutableListOf<View?>()
            activity.findViewById<View>(R.id.toolbar_layout).addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                focusInLayouts += activity.window.decorView.findFocus()
            }
            controller
                .start()
                .postCreate(null)
                .resume()
                .visible()
            idleMainLooper()

            focusInLayouts.first().shouldBeNull()
            val urlField = activity.findViewById<EditText>(R.id.editTextURL)
            urlField.isFocused.shouldBeTrue()
            urlField.selectionStart shouldBe 0
            urlField.selectionEnd shouldBe 19
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "+de")
    fun `the size bar has a German description`() {
        withActivity { it.findViewById<View>(R.id.size_seekbar).contentDescription shouldBe "Größe" }
    }

    @Test
    fun `back press shows the in-app review or finishes`() {
        withActivity { activity ->
            activity.onBackPressedDispatcher.hasEnabledCallbacks() shouldBe true

            activity.onBackPressedDispatcher.onBackPressed()

            inAppReview.calls shouldBe listOf(FakeInAppReview.Call.ShowOrFinish(activity))
            activity.onBackPressedDispatcher.hasEnabledCallbacks() shouldBe false
        }
    }

    @Test
    fun `onOptionsItemSelected handles save-as-image and returns true`() {
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image)).shouldBeTrue()
        }
    }

    @Test
    fun `onOptionsItemSelected handles share and starts the chooser with the qr code uri`() {
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_share)).shouldBeTrue()
            idleMainLooper()

            val startedIntent = shadowOf(activity).nextStartedActivity
            startedIntent.action shouldBe Intent.ACTION_CHOOSER
            val shareIntent = startedIntent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
            val stream = shareIntent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
            stream.toString() shouldMatch activity.cacheWriteUriPattern("qrCodes", "share", "QRCode.png")
            activity.cacheFileOf(stream).length() shouldBeGreaterThan 0L
            val grantedFlags = shareIntent.flags and FLAG_GRANT_READ_URI_PERMISSION
            grantedFlags shouldBe FLAG_GRANT_READ_URI_PERMISSION
        }
    }

    @Test
    fun `share that no app can receive shows the share error toast once and returns to Idle`() {
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use { scenario ->
            idleMainLooper()
            shadowOf(ApplicationProvider.getApplicationContext<HiltTestApplication>()).checkActivities(true)
            scenario.onActivity { activity ->
                activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_share)).shouldBeTrue()
            }
            idleMainLooper()
            ShadowToast.shownToastCount() shouldBe 1
            ShadowToast.getTextOfLatestToast() shouldBe "Error: Sharing content is not supported on your device."

            scenario.returnFromLaunchedScreen()
            idleMainLooper()

            ShadowToast.shownToastCount() shouldBe 1
            scenario.onActivity { activity ->
                shadowOf(activity).nextStartedActivity shouldBe null
                File(activity.cacheDir, "share").walk().count { it.isFile } shouldBe 1
                ViewModelProvider(activity)[GenerateQRCodeViewModel::class.java].export.value shouldBe BitmapExport.Idle
            }
        }
    }

    @Test
    fun `double tap on share opens one chooser for one written file`() {
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_share)).shouldBeTrue()
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_share)).shouldBeTrue()
            idleMainLooper()

            val shadowActivity = shadowOf(activity)
            shadowActivity.nextStartedActivity.action shouldBe Intent.ACTION_CHOOSER
            shadowActivity.nextStartedActivity shouldBe null
            File(activity.cacheDir, "share").walk().count { it.isFile } shouldBe 1
        }
    }

    @Test
    fun `double tap on save-as-image launches one document picker`() {
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image)).shouldBeTrue()
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image)).shouldBeTrue()
            idleMainLooper()

            val shadowActivity = shadowOf(activity)
            shadowActivity.nextStartedActivityForResult.intent.shouldBePngPicker("example_com")
            shadowActivity.nextStartedActivityForResult shouldBe null
        }
    }

    @Test
    fun `save-as-image picker launch that the latch drops stays pending and opens the picker on the next resume`() {
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use { scenario ->
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.singleLaunchActivity(Intent(activity, HelpActivity::class.java)).shouldBeTrue()
                ViewModelProvider(activity)[GenerateQRCodeViewModel::class.java].onSave()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                val shadowActivity = shadowOf(activity)
                shadowActivity.nextStartedActivityForResult.intent.component
                    ?.className shouldBe HelpActivity::class.java.name
                shadowActivity.nextStartedActivityForResult shouldBe null
                ViewModelProvider(activity)[GenerateQRCodeViewModel::class.java]
                    .export.value shouldBe BitmapExport.OpenPicker("https://example.com")
            }

            scenario.returnFromLaunchedScreen()
            idleMainLooper()

            scenario.onActivity { activity ->
                shadowOf(activity).nextStartedActivityForResult.intent.shouldBePngPicker("example_com")
                ViewModelProvider(activity)[GenerateQRCodeViewModel::class.java].export.value shouldBe BitmapExport.Idle
            }
            ShadowToast.shownToastCount() shouldBe 0
        }
    }

    @Test
    fun `onOptionsItemSelected delegates unmapped items to super and returns false`() {
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(Menu.NONE)).shouldBeFalse()
        }
    }

    @Test
    fun `export result OK with a qr code saves the bitmap`() {
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image))
            idleMainLooper()
            // A fake content:// uri has no registered provider under Robolectric, so openOutputStream
            // throws and the write never happens; a real file:// uri is actually writable.
            val exportFile = File(activity.cacheDir, "export.png").also { it.createNewFile() }

            activity.receivePickerResult(RESULT_OK, Intent().apply { data = Uri.fromFile(exportFile) })
            idleMainLooper()

            ShadowToast.getTextOfLatestToast() shouldBe "Image saved"
            BitmapFactory.decodeFile(exportFile.path) shouldNotBe null
        }
    }

    @Test
    fun `export result OK without a destination uri shows the creating-file error toast`() {
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image))
            idleMainLooper()

            activity.receivePickerResult(RESULT_OK, Intent())
            idleMainLooper()

            ShadowToast.shownToastCount() shouldBe 1
            ShadowToast.getTextOfLatestToast() shouldBe "Error creating file"
        }
    }

    @Test
    fun `export result other than OK does not save`() {
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image))
            idleMainLooper()

            activity.receivePickerResult(RESULT_CANCELED, null)
            idleMainLooper()

            ShadowToast.getLatestToast() shouldBe null
        }
    }

    @Test
    fun `export result with an unknown code and a uri writes nothing and shows no toast`() {
        val document = createPickedDocument()
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image))
            idleMainLooper()

            activity.receivePickerResult(RESULT_FIRST_USER, Intent().setData(Uri.fromFile(document)))
            idleMainLooper()

            document.length() shouldBe 0L
            ShadowToast.shownToastCount() shouldBe 0
        }
    }

    @Test
    fun `export write that the document provider refuses deletes the document and shows the creating-file error toast`() {
        val provider = RecordingDocumentsProvider.create(ApplicationProvider.getApplicationContext()).apply { readOnly = true }
        withActivity { activity ->
            activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image))
            idleMainLooper()

            activity.receivePickerResult(RESULT_OK, Intent().setData(provider.uri))
            idleMainLooper()

            provider.file.exists().shouldBeFalse()
            provider.deleted shouldBe listOf(provider.uri)
            ShadowToast.shownToastCount() shouldBe 1
            ShadowToast.getTextOfLatestToast() shouldBe "Error creating file"
        }
    }

    @Test
    fun `export write that runs during a recreation finishes and toasts once in the recreated activity`() {
        val document = createPickedDocument()
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_save_as_image)).shouldBeTrue()
            }
            idleMainLooper()
            ioDispatcher.pause()
            scenario.onActivity { activity ->
                activity.receivePickerResult(RESULT_OK, Intent().setData(Uri.fromFile(document)))
            }
            idleMainLooper()
            document.length() shouldBe 0L

            scenario.recreate()
            ioDispatcher.resume()
            idleMainLooper()

            document.hasPngSignature().shouldBeTrue()
            ShadowToast.shownToastCount() shouldBe 1
            ShadowToast.getTextOfLatestToast() shouldBe "Image saved"
        }
    }

    @Test
    fun `export controls are disabled while a share writes and the size seekbar stays usable`() {
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use { scenario ->
            ioDispatcher.pause()
            scenario.onActivity { activity ->
                activity.onOptionsItemSelected(menuItem(R.id.menu_item_qr_share)).shouldBeTrue()
            }
            idleMainLooper()
            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.qr_code).isClickable.shouldBeFalse()
                activity.preparedExportMenuItemsEnabled() shouldBe listOf(false, false)

                activity.findViewById<SeslSeekBar>(R.id.size_seekbar).progress = 800

                ViewModelProvider(activity)[GenerateQRCodeViewModel::class.java]
                    .state.value.style.size shouldBe 800
            }

            ioDispatcher.resume()
            idleMainLooper()

            scenario.onActivity { activity ->
                activity.findViewById<View>(R.id.qr_code).isClickable.shouldBeTrue()
                activity.preparedExportMenuItemsEnabled() shouldBe listOf(true, true)
                shadowOf(activity).nextStartedActivity.action shouldBe Intent.ACTION_CHOOSER
            }
        }
    }

    @Test
    fun `clicking the qr code image copies it to the clipboard`() {
        withActivity { activity ->
            activity.findViewById<View>(R.id.qr_code).performClick()
            idleMainLooper()

            ShadowToast.getTextOfLatestToast() shouldBe "Copied to clipboard"
            val clip = activity.getSystemService(ClipboardManager::class.java).primaryClip!!
            val uri = clip.getItemAt(0).uri
            uri.toString() shouldMatch activity.cacheWriteUriPattern("qrCodes", "clipboard", "QRCode.png")
            clip.description.label shouldBe "QR Code"
            clip.description.getMimeType(0) shouldBe "image/png"
            activity.contentResolver.getType(uri) shouldBe "image/png"
        }
    }

    @Test
    fun `double tap on the qr code image copies one clip with one toast`() {
        withActivity { activity ->
            var clipChanges = 0
            activity.getSystemService(ClipboardManager::class.java).addPrimaryClipChangedListener { clipChanges++ }
            val qrCode = activity.findViewById<View>(R.id.qr_code)

            qrCode.performClick()
            qrCode.performClick()
            idleMainLooper()

            clipChanges shouldBe 1
            ShadowToast.shownToastCount() shouldBe 1
            ShadowToast.getTextOfLatestToast() shouldBe "Copied to clipboard"
        }
    }

    @Test
    fun `moving the size seekbar updates the size edittext`() {
        withActivity { activity ->
            val seekbar = activity.findViewById<SeslSeekBar>(R.id.size_seekbar)
            val sizeEditText = activity.findViewById<EditText>(R.id.size_edittext)

            seekbar.progress = 800

            sizeEditText.text.toString() shouldBe "800"
        }
    }

    @Test
    fun `dragging the size seekbar to its end gives the largest size`() {
        withActivity { activity ->
            val seekbar = activity.findViewById<SeslSeekBar>(R.id.size_seekbar)
            val start = SystemClock.uptimeMillis()

            fun touch(
                action: Int,
                x: Float,
            ) = seekbar.dispatchTouchEvent(MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, seekbar.height / 2f, 0))
            touch(MotionEvent.ACTION_DOWN, 0f)
            touch(MotionEvent.ACTION_MOVE, seekbar.width / 2f)
            touch(MotionEvent.ACTION_MOVE, seekbar.width.toFloat())
            touch(MotionEvent.ACTION_UP, seekbar.width.toFloat())

            activity.findViewById<EditText>(R.id.size_edittext).text.toString() shouldBe "1024"
        }
    }

    @Test
    fun `confirming a size above the maximum clamps the seekbar to the maximum`() {
        withActivity { activity ->
            val sizeEditText = activity.findViewById<EditText>(R.id.size_edittext)
            val seekbar = activity.findViewById<SeslSeekBar>(R.id.size_seekbar)

            sizeEditText.setText("9999")
            sizeEditText.onEditorAction(EditorInfo.IME_ACTION_DONE)

            seekbar.progress shouldBe 1024
        }
    }

    @Test
    fun `confirming a size below the minimum clamps the seekbar to the minimum`() {
        withActivity { activity ->
            val sizeEditText = activity.findViewById<EditText>(R.id.size_edittext)
            val seekbar = activity.findViewById<SeslSeekBar>(R.id.size_seekbar)

            sizeEditText.setText("10")
            sizeEditText.onEditorAction(EditorInfo.IME_ACTION_DONE)

            seekbar.progress shouldBe 512
        }
    }

    @Test
    fun `confirming non-numeric size text leaves the seekbar unchanged`() {
        withActivity { activity ->
            val sizeEditText = activity.findViewById<EditText>(R.id.size_edittext)
            val seekbar = activity.findViewById<SeslSeekBar>(R.id.size_seekbar)
            val before = seekbar.progress

            sizeEditText.setText("abcd")
            sizeEditText.onEditorAction(EditorInfo.IME_ACTION_DONE)

            seekbar.progress shouldBe before
        }
    }

    @Test
    fun `a later state emission does not re-run initControls`() {
        withActivity { activity ->
            val urlField = activity.findViewById<EditText>(R.id.editTextURL)
            urlField.setSelection(3)

            activity.findViewById<CompoundButton>(R.id.icon_checkbox).performClick()
            idleMainLooper()

            urlField.selectionStart shouldBe 3
            urlField.selectionEnd shouldBe 3
        }
    }

    @Test
    fun `toggling the frame checkbox persists roundedFrame`() {
        withActivity { activity ->
            val checkbox = activity.findViewById<CompoundButton>(R.id.frame_checkbox)
            val expected = !checkbox.isChecked

            checkbox.performClick()

            userSettings.qrFrame shouldBe expected
        }
    }

    @Test
    fun `toggling the icon checkbox persists icon`() {
        withActivity { activity ->
            val checkbox = activity.findViewById<CompoundButton>(R.id.icon_checkbox)
            val expected = !checkbox.isChecked

            checkbox.performClick()

            userSettings.qrIcon shouldBe expected
        }
    }

    @Test
    fun `toggling the tint border checkbox persists tintBorder`() {
        withActivity { activity ->
            val checkbox = activity.findViewById<CompoundButton>(R.id.tint_border_checkbox)
            val expected = !checkbox.isChecked

            checkbox.performClick()

            userSettings.qrTintBorder shouldBe expected
        }
    }

    @Test
    fun `toggling the tint anchor checkbox persists tintAnchor`() {
        withActivity { activity ->
            val checkbox = activity.findViewById<CompoundButton>(R.id.tint_anchor_checkbox)
            val expected = !checkbox.isChecked

            checkbox.performClick()

            userSettings.qrTintAnchor shouldBe expected
        }
    }

    @Test
    fun `confirming the background color picker persists the picked color`() {
        withActivity { activity ->
            activity.findViewById<View>(R.id.color_button_background).performClick()
            val dialog = ShadowDialog.getLatestDialog() as SeslColorPickerDialog
            dialog.isShowing shouldBe true

            dialog.setNewColor(0x336699)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            // AlertController dispatches the button's DialogInterface.OnClickListener through a
            // Handler message rather than calling it inline from performClick().
            idleMainLooper()

            userSettings.qrRecentBackgroundColors.first() shouldBe 0x336699
        }
    }

    @Test
    fun `confirming the foreground color picker persists the picked color`() {
        withActivity { activity ->
            activity.findViewById<View>(R.id.color_button_foreground).performClick()
            val dialog = ShadowDialog.getLatestDialog() as SeslColorPickerDialog
            dialog.isShowing shouldBe true

            dialog.setNewColor(0x998877)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            idleMainLooper()

            userSettings.qrRecentForegroundColors.first() shouldBe 0x998877
        }
    }

    @Test
    fun `double tap on a color button shows one color picker`() {
        withActivity { activity ->
            val backgroundButton = activity.findViewById<View>(R.id.color_button_background)

            backgroundButton.performClick()
            backgroundButton.performClick()

            ShadowDialog.getShownDialogs().size shouldBe 1
            ShadowDialog.getLatestDialog().isShowing.shouldBeTrue()
        }
    }

    @Test
    fun `color buttons show the default white background and black foreground swatches`() {
        withActivity { activity ->
            val backgroundButton = activity.findViewById<Button>(R.id.color_button_background)
            val foregroundButton = activity.findViewById<Button>(R.id.color_button_foreground)

            backgroundButton.isEnabled.shouldBeTrue()
            backgroundButton.backgroundTintList?.defaultColor shouldBe Color.WHITE
            backgroundButton.currentTextColor shouldBe Color.BLACK
            foregroundButton.isEnabled.shouldBeTrue()
            foregroundButton.backgroundTintList?.defaultColor shouldBe Color.BLACK
            foregroundButton.currentTextColor shouldBe Color.WHITE
        }
    }

    @Test
    fun `color buttons show the most recent stored colors as swatches`() {
        userSettings.qrRecentBackgroundColors = listOf(Color.BLACK, Color.RED)
        userSettings.qrRecentForegroundColors = listOf(Color.WHITE, Color.BLUE)

        withActivity { activity ->
            val backgroundButton = activity.findViewById<Button>(R.id.color_button_background)
            val foregroundButton = activity.findViewById<Button>(R.id.color_button_foreground)

            backgroundButton.backgroundTintList?.defaultColor shouldBe Color.BLACK
            backgroundButton.currentTextColor shouldBe Color.WHITE
            foregroundButton.backgroundTintList?.defaultColor shouldBe Color.WHITE
            foregroundButton.currentTextColor shouldBe Color.BLACK
        }
    }

    @Test
    fun `confirming the background color picker rebinds the background swatch`() {
        withActivity { activity ->
            val backgroundButton = activity.findViewById<Button>(R.id.color_button_background)
            backgroundButton.performClick()
            val dialog = ShadowDialog.getLatestDialog() as SeslColorPickerDialog

            dialog.setNewColor(0xFF336699.toInt())
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            idleMainLooper()

            backgroundButton.backgroundTintList?.defaultColor shouldBe 0xFF336699.toInt()
            backgroundButton.currentTextColor shouldBe Color.WHITE
        }
    }

    @Test
    fun `confirming the foreground color picker rebinds the foreground swatch`() {
        withActivity { activity ->
            val foregroundButton = activity.findViewById<Button>(R.id.color_button_foreground)
            foregroundButton.performClick()
            val dialog = ShadowDialog.getLatestDialog() as SeslColorPickerDialog

            dialog.setNewColor(0xFFEEEEEE.toInt())
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            idleMainLooper()

            foregroundButton.backgroundTintList?.defaultColor shouldBe 0xFFEEEEEE.toInt()
            foregroundButton.currentTextColor shouldBe Color.BLACK
        }
    }

    @Test
    fun `a translucent black swatch over the light window background gets black text`() {
        userSettings.qrRecentBackgroundColors = listOf(0x80000000.toInt())

        withActivity { activity ->
            val backgroundButton = activity.findViewById<Button>(R.id.color_button_background)

            backgroundButton.backgroundTintList?.defaultColor shouldBe 0x80000000.toInt()
            backgroundButton.currentTextColor shouldBe Color.BLACK
        }
    }

    private fun withActivity(block: (GenerateQRCodeActivity) -> Unit) {
        ActivityScenario.launch(GenerateQRCodeActivity::class.java).use { scenario -> scenario.onActivity(block) }
    }

    private fun GenerateQRCodeActivity.preparedExportMenuItemsEnabled(): List<Boolean> {
        val menu = PopupMenu(this, findViewById(R.id.qr_code)).menu
        menuInflater.inflate(R.menu.menu_qr, menu)
        onPrepareOptionsMenu(menu)
        return listOf(R.id.menu_item_qr_save_as_image, R.id.menu_item_qr_share).map { menu.findItem(it).isEnabled }
    }
}
