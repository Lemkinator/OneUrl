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

import android.app.Activity
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.lemke.commonutils.idleMainLooper
import de.lemke.oneurl.domain.model.GenerateURLError
import de.lemke.oneurl.domain.model.KeyService
import io.kotest.assertions.withClue
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.shouldBe
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import androidx.appcompat.R as appcompatR
import de.lemke.commonutils.R as commonutilsR

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, sdk = [36])
class AddURLErrorDialogsTest {
    private fun themedActivity(): Activity =
        Robolectric
            .buildActivity(Activity::class.java)
            .setup()
            .get()
            .apply { setTheme(commonutilsR.style.CommonUtils_AppTheme) }

    private var providerChanges = 0
    private var retries = 0

    private fun dialogFor(
        context: Context,
        error: GenerateURLError.ServiceError,
    ): AlertDialog =
        AlertDialog
            .Builder(context)
            .apply {
                configureFor(AddUrlOutcome.Failed("is.gd", error), onChangeProvider = { providerChanges++ }, onTryAgain = { retries++ })
            }.create()
            .apply {
                show()
                idleMainLooper()
            }

    private class ThrowingStartActivityContext(base: Context) : ContextWrapper(base) {
        override fun startActivity(
            intent: Intent,
            options: Bundle?,
        ): Unit = throw ActivityNotFoundException("no settings app")
    }

    private fun AlertDialog.messageText(): String? = findViewById<TextView>(android.R.id.message)?.text?.toString()

    private fun AlertDialog.titleText(): String? = findViewById<TextView>(appcompatR.id.alertTitle)?.text?.toString()

    private fun AlertDialog.buttonText(button: Int): String = getButton(button).text.toString()

    private fun AlertDialog.click(button: Int) {
        getButton(button).performClick()
        idleMainLooper()
    }

    @Test
    fun `every failure names what happened and what to do next`() {
        val activity = themedActivity()
        val cases =
            mapOf(
                GenerateURLError.NoInternet to ("No internet connection" to "Your entries are kept."),
                GenerateURLError.Timeout("is.gd") to ("is.gd is not responding" to "$MAY_EXIST\n$TRY_AGAIN"),
                GenerateURLError.ServiceOffline to
                    ("Could not reach is.gd" to "$MAY_EXIST\nYour entries are kept. Check the connection, or use another provider."),
                GenerateURLError.ServiceTemporarilyUnavailable("https://is.gd") to ("is.gd is not available right now" to TRY_AGAIN),
                GenerateURLError.RateLimitExceeded to ("is.gd limit reached" to WAIT),
                GenerateURLError.InvalidURL to
                    ("is.gd does not accept this link" to "Your entries are kept. Check the link, or use another provider."),
                GenerateURLError.InvalidURLOrAlias to
                    (
                        "is.gd does not accept the link or the alias" to
                            "Your entries are kept. Try it without an alias, or use another provider."
                    ),
                GenerateURLError.BlacklistedURL() to
                    ("is.gd blocks this link" to "Your entries are kept. Another provider may accept the link."),
                GenerateURLError.KeyMissing(KeyService.Tly) to
                    (
                        NOT_SHORTENED to
                            "T.LY creates new links only with your own key. Set up a key, or use another provider.\n" +
                            "Your entries are kept."
                    ),
                GenerateURLError.KeyRejected(KeyService.Tly) to
                    (NOT_SHORTENED to "Your T.LY API key does not work. Check it or remove it.\nYour entries are kept."),
                GenerateURLError.Unknown() to (NOT_SHORTENED to TRY_AGAIN),
            )

        cases.forEach { (error, texts) ->
            withClue(error) {
                val dialog = dialogFor(activity, error)
                dialog.titleText() shouldBe texts.first
                dialog.messageText() shouldBe texts.second
            }
        }
    }

    @Test
    @Config(application = Application::class, sdk = [36], qualifiers = "+de")
    fun `a German failure speaks to nobody`() {
        val dialog = dialogFor(themedActivity(), GenerateURLError.Timeout("is.gd"))

        dialog.titleText() shouldBe "is.gd antwortet nicht"
        dialog.messageText() shouldBe "Der Kurzlink kann trotzdem entstanden sein. Ein neuer Versuch kann einen zweiten erstellen.\n" +
            "Eingaben bleiben erhalten. Noch einmal versuchen oder einen anderen Anbieter wählen."
        dialog.buttonText(AlertDialog.BUTTON_NEGATIVE) shouldBe "Anbieter wechseln"
        dialog.buttonText(AlertDialog.BUTTON_POSITIVE) shouldBe "Nochmal"
    }

    @Test
    fun `a failure offers another provider and another try`() {
        val activity = themedActivity()
        val dialog = dialogFor(activity, GenerateURLError.ServiceOffline)
        dialog.buttonText(AlertDialog.BUTTON_NEGATIVE) shouldBe "Change provider"
        dialog.buttonText(AlertDialog.BUTTON_POSITIVE) shouldBe "Try again"

        dialog.click(AlertDialog.BUTTON_NEGATIVE)
        providerChanges to retries shouldBe (1 to 0)

        dialogFor(activity, GenerateURLError.ServiceOffline).click(AlertDialog.BUTTON_POSITIVE)
        providerChanges to retries shouldBe (1 to 1)
    }

    @Test
    fun `a key error offers the key page instead of another try`() {
        val activity = themedActivity()

        listOf(
            GenerateURLError.KeyMissing(KeyService.Tly) to "Set up",
            GenerateURLError.KeyRejected(KeyService.Tly) to "Manage API key",
        ).forEach { (error, label) ->
            val dialog = dialogFor(activity, error)
            dialog.buttonText(AlertDialog.BUTTON_POSITIVE) shouldBe label
            dialog.buttonText(AlertDialog.BUTTON_NEGATIVE) shouldBe "Change provider"

            dialog.click(AlertDialog.BUTTON_POSITIVE)

            val started = shadowOf(activity).nextStartedActivity
            started.component?.className shouldBe KeyActivity::class.java.name
            started.getStringExtra("keyService") shouldBe "Tly"
        }

        dialogFor(activity, GenerateURLError.KeyMissing(KeyService.Tly)).click(AlertDialog.BUTTON_NEGATIVE)
        providerChanges to retries shouldBe (1 to 0)
    }

    @Test
    fun `a missing connection offers the wireless settings and another try`() {
        val activity = themedActivity()

        dialogFor(activity, GenerateURLError.NoInternet).click(AlertDialog.BUTTON_NEGATIVE)
        shadowOf(activity).nextStartedActivity.action shouldBe Settings.ACTION_WIRELESS_SETTINGS

        dialogFor(activity, GenerateURLError.NoInternet).click(AlertDialog.BUTTON_POSITIVE)
        providerChanges to retries shouldBe (0 to 1)
    }

    @Test
    fun `a missing connection toasts an error when the wireless settings cannot be opened`() {
        val context = ThrowingStartActivityContext(themedActivity())

        dialogFor(context, GenerateURLError.NoInternet).click(AlertDialog.BUTTON_NEGATIVE)

        ShadowToast.getTextOfLatestToast() shouldBe "Error"
    }

    @Test
    fun `a link reported to URLhaus shows the report and its page`() {
        val activity = themedActivity()
        val dialog = dialogFor(activity, GenerateURLError.BlacklistedURL("the report", urlhausLink = "https://urlhaus.example/1"))

        dialog.titleText() shouldBe "Link reported as dangerous"
        dialog.messageText() shouldBe "the report"
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isVisible.shouldBeFalse()
        dialog.buttonText(AlertDialog.BUTTON_POSITIVE) shouldBe "URLhaus"

        dialog.click(AlertDialog.BUTTON_POSITIVE)
        shadowOf(activity).nextStartedActivity.data.toString() shouldBe "https://urlhaus.example/1"
    }

    @Test
    fun `a reported link with a VirusTotal page opens it`() {
        val activity = themedActivity()
        val dialog = dialogFor(activity, GenerateURLError.BlacklistedURL("the report", virustotalLink = "https://virustotal.example/1"))
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isVisible.shouldBeFalse()
        dialog.buttonText(AlertDialog.BUTTON_NEGATIVE) shouldBe "VirusTotal"

        dialog.click(AlertDialog.BUTTON_NEGATIVE)
        shadowOf(activity).nextStartedActivity.data.toString() shouldBe "https://virustotal.example/1"
    }

    @Test
    fun `an unknown answer is told by its HTTP status`() {
        val activity = themedActivity()
        val cases =
            mapOf(
                100 to (NOT_SHORTENED to TRY_AGAIN),
                200 to (NOT_SHORTENED to TRY_AGAIN),
                400 to (NOT_SHORTENED to TRY_AGAIN),
                403 to (NOT_SHORTENED to TRY_AGAIN),
                404 to ("is.gd is not available right now" to TRY_AGAIN),
                429 to ("is.gd limit reached" to WAIT),
                500 to ("is.gd is not available right now" to TRY_AGAIN),
                599 to ("is.gd is not available right now" to TRY_AGAIN),
            )

        cases.forEach { (statusCode, texts) ->
            withClue("HTTP $statusCode") {
                val dialog = dialogFor(activity, GenerateURLError.Unknown(statusCode))
                dialog.titleText() shouldBe texts.first
                dialog.messageText() shouldBe "${texts.second}\n(HTTP $statusCode)"
            }
        }
    }

    @Test
    fun `a code outside 100 to 599 is no HTTP status`() {
        val activity = themedActivity()

        listOf(99, 600, 1100).forEach { code ->
            dialogFor(activity, GenerateURLError.Unknown(code)).messageText() shouldBe "$TRY_AGAIN\n(Code $code)"
        }
    }

    @Test
    fun `a short plain reply is shown as the words of the provider`() {
        val activity = themedActivity()
        val longest = "a".repeat(150)

        listOf("Alias contains spaces." to "Alias contains spaces.", "Invalid URL.\n" to "Invalid URL.", longest to longest)
            .forEach { (reply, shown) ->
                val dialog = dialogFor(activity, GenerateURLError.Custom(statusCode = 400, customMessage = reply))
                dialog.titleText() shouldBe NOT_SHORTENED
                dialog.messageText() shouldBe "Reply from is.gd: $shown\n$TRY_AGAIN\n(HTTP 400)"
            }
    }

    @Test
    fun `a reply that is long, blank, markup or several lines is left out`() {
        val activity = themedActivity()
        val replies =
            listOf(
                "",
                " ",
                "a".repeat(151),
                "<html><body>Not Found</body></html>",
                """{"error":"invalid_url"}""",
                """["slow down"]""",
                "Line one\nLine two",
                "Line one\rLine two",
                "Line one\u2028Line two",
                "Line one\u2029Line two",
                "Line one\u0085Line two",
            )

        replies.forEach { reply ->
            withClue(reply) {
                dialogFor(activity, GenerateURLError.Custom(statusCode = 400, customMessage = reply)).messageText() shouldBe
                    "$TRY_AGAIN\n(HTTP 400)"
            }
        }
    }

    private companion object {
        const val NOT_SHORTENED = "is.gd did not shorten the link"
        const val MAY_EXIST = "The short link may exist anyway. Trying again can create a second one."
        const val TRY_AGAIN = "Your entries are kept. Try again, or use another provider."
        const val WAIT = "Too many links in a short time. Your entries are kept. Wait a few minutes, or use another provider."
    }
}
