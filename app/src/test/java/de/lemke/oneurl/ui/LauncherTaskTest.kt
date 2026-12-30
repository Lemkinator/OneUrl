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

import android.app.ActivityManager
import android.app.ActivityManager.AppTask
import android.app.ActivityManager.RecentTaskInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.Intent.ACTION_MAIN
import android.content.Intent.ACTION_SEND
import android.content.Intent.ACTION_VIEW
import android.content.Intent.EXTRA_STREAM
import android.content.Intent.EXTRA_TEXT
import android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK
import android.content.Intent.FLAG_ACTIVITY_NEW_DOCUMENT
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.lemke.commonutils.HiltTestRule
import de.lemke.commonutils.bypassOobe
import de.lemke.commonutils.data.SettingsRepository
import de.lemke.commonutils.idleMainLooper
import de.lemke.commonutils.ui.activity.CommonUtilsSettingsActivity
import de.lemke.commonutils.ui.utils.singleLaunchActivities
import de.lemke.commonutils.ui.utils.tappedFile
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import javax.inject.Inject
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAppTask

@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [36])
class LauncherTaskTest {
    @get:Rule(order = 0)
    val hiltRule = HiltTestRule(this)

    @Inject
    lateinit var settings: SettingsRepository

    private val context = ApplicationProvider.getApplicationContext<HiltTestApplication>()
    private val file = Uri.parse("content://de.lemke.oneurl.test/backup")

    @Before
    fun setup() {
        hiltRule.inject()
        settings.bypassOobe()
    }

    private fun sharedLink() =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_SEND)
            .setType("text/plain")
            .addFlags(FLAG_ACTIVITY_NEW_DOCUMENT)
            .putExtra(EXTRA_TEXT, "https://example.com/shared")

    private fun sharedBackup() =
        Intent(context, MainActivity::class.java)
            .setAction(ACTION_SEND)
            .setType("application/octet-stream")
            .addFlags(FLAG_ACTIVITY_NEW_DOCUMENT)
            .putExtra(EXTRA_STREAM, file)

    private fun tappedBackup() =
        Intent(context, MainActivity::class.java).setAction(ACTION_VIEW).setDataAndType(file, "application/octet-stream")

    private fun taskInfo(
        baseAction: String,
        activities: Int,
        screen: String = MainActivity::class.java.name,
    ) = RecentTaskInfo().apply {
        baseIntent = Intent(baseAction).setClassName(context, screen)
        numActivities = activities
    }

    private fun appTask(info: RecentTaskInfo): AppTask = ShadowAppTask.newInstance().also { shadowOf(it).setTaskInfo(info) }

    private fun setAppTasks(vararg tasks: AppTask) =
        shadowOf(context.getSystemService(ActivityManager::class.java)).setAppTasks(tasks.toList())

    private fun open(
        intent: Intent,
        block: (MainActivity) -> Unit,
    ) {
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        try {
            idleMainLooper()
            block(controller.get())
        } finally {
            controller.destroy()
        }
    }

    /** The screen on top of the new task; the shadow hands out the last start first. */
    private fun MainActivity.startedAboveNewList(): Intent {
        val target = shadowOf(this).nextStartedActivity.shouldNotBeNull()
        val list = shadowOf(this).nextStartedActivity.shouldNotBeNull()
        list.component shouldBe ComponentName(context, MainActivity::class.java)
        list.action shouldBe ACTION_MAIN
        list.categories shouldBe setOf(Intent.CATEGORY_LAUNCHER)
        (list.flags and FLAG_ACTIVITY_MULTIPLE_TASK != 0).shouldBeTrue()
        shadowOf(this).nextStartedActivity shouldBe null
        isFinishing.shouldBeTrue()
        return target
    }

    @Test
    fun `a shared link opens in a new task that the app icon brings back`() =
        open(sharedLink()) { activity ->
            val target = activity.startedAboveNewList()
            target.component shouldBe ComponentName(context, AddURLActivity::class.java)
            target.getStringExtra("url") shouldBe "https://example.com/shared"
        }

    /** Android hands a singleTop activity's intent to the same activity on top, unless that one is finishing. Robolectric does not. */
    @Test
    fun `the sharing list is finishing before the list of the new task starts`() {
        val finishing = mutableListOf<Boolean>()
        mockkStatic(Context::singleLaunchActivities)
        try {
            every { any<Context>().singleLaunchActivities(any()) } answers {
                finishing += firstArg<MainActivity>().isFinishing
                callOriginal()
            }
            open(sharedLink()) { activity -> activity.startedAboveNewList() }
        } finally {
            unmockkStatic(Context::singleLaunchActivities)
        }
        finishing shouldBe listOf(true)
    }

    @Test
    fun `a shared backup opens in a new task that the app icon brings back`() =
        open(sharedBackup()) { activity ->
            val target = activity.startedAboveNewList()
            target.component shouldBe ComponentName(context, CommonUtilsSettingsActivity::class.java)
            target.tappedFile shouldBe file
        }

    @Test
    fun `a backup that a tap opened in a task of its own moves to a new task`() =
        open(tappedBackup()) { activity -> activity.startedAboveNewList().tappedFile shouldBe file }

    @Test
    fun `a shared link opens above the open screen of the app and keeps that screen`() {
        val open = appTask(taskInfo(ACTION_MAIN, activities = 1))
        setAppTasks(appTask(taskInfo(ACTION_SEND, activities = 1)), open)

        open(sharedLink()) { activity ->
            val target = shadowOf(activity).nextStartedActivity.shouldNotBeNull()
            target.component shouldBe ComponentName(context, AddURLActivity::class.java)
            (target.flags and FLAG_ACTIVITY_NEW_TASK != 0).shouldBeTrue()
            shadowOf(activity).nextStartedActivity shouldBe null
            activity.isFinishing.shouldBeTrue()
            shadowOf(open).isFinishedAndRemoved.shouldBeFalse()
        }
    }

    @Test
    fun `a shared link opens in a new task if no other task has an open screen of the app icon`() {
        val gone = mockk<AppTask> { every { taskInfo } throws IllegalArgumentException("Unable to find task ID 5") }
        setAppTasks(gone, ShadowAppTask.newInstance(), appTask(taskInfo(ACTION_SEND, activities = 1)))

        open(sharedLink()) { activity -> activity.startedAboveNewList() }
    }

    @Test
    fun `an open task of another launcher icon is not the task of the app icon`() {
        val leaks = appTask(taskInfo(ACTION_MAIN, activities = 1, screen = LEAKS))
        val oldLeaks = appTask(taskInfo(ACTION_MAIN, activities = 0, screen = LEAKS))
        setAppTasks(leaks, oldLeaks)

        open(sharedLink()) { activity ->
            activity.startedAboveNewList()
            listOf(leaks, oldLeaks).map { shadowOf(it).isFinishedAndRemoved } shouldBe listOf(false, false)
        }
    }

    @Test
    fun `a new task replaces the empty ones that a restart of the device left in the recent apps`() {
        val emptyInfo = taskInfo(ACTION_MAIN, activities = 0)
        val closing =
            mockk<AppTask> {
                every { taskInfo } returns emptyInfo
                every { finishAndRemoveTask() } throws IllegalArgumentException("Unable to find task ID 6")
            }
        val empty = appTask(emptyInfo)
        setAppTasks(closing, empty)

        open(sharedLink()) { activity ->
            activity.startedAboveNewList()
            shadowOf(empty).isFinishedAndRemoved.shouldBeTrue()
        }
    }

    private companion object {
        const val LEAKS = "leakcanary.internal.activity.LeakLauncherActivity"
    }
}
