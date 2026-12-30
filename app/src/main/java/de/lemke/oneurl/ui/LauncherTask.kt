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
import android.app.ActivityManager
import android.app.ActivityManager.AppTask
import android.app.TaskStackBuilder
import android.content.ComponentName
import android.content.Intent
import android.content.Intent.ACTION_MAIN
import android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK
import android.content.Intent.FLAG_ACTIVITY_NEW_DOCUMENT
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.content.Intent.FLAG_ACTIVITY_PREVIOUS_IS_TOP
import android.util.Log
import de.lemke.commonutils.ui.utils.singleLaunchActivities
import de.lemke.commonutils.ui.utils.singleLaunchActivity

private const val TAG = "LauncherTask"

/**
 * Opens [target] in the task of the app icon, above the screen that is open there, or in a new task with the list below it.
 * A task that a share created keeps the shared intent, and the app icon would stack a second list on [target] there.
 */
internal fun Activity.startInLauncherTask(target: Intent): Boolean =
    // Android looks for a task of this app by affinity then, and skips only document tasks, so it could find this one.
    if (intent.flags and FLAG_ACTIVITY_NEW_DOCUMENT != 0 && launcherTasks(open = true).isNotEmpty()) {
        singleLaunchActivity(target.addFlags(FLAG_ACTIVITY_NEW_TASK))
    } else {
        // FLAG_ACTIVITY_MULTIPLE_TASK keeps them since Android 12, so the recent apps would show the app twice.
        launcherTasks(open = false).forEach { task -> unlessClosed { task.finishAndRemoveTask() } }
        singleLaunchActivities(stackAboveList(target))
    }

private fun Activity.stackAboveList(target: Intent): Array<Intent> =
    TaskStackBuilder
        .create(this)
        // The task keeps this as its base intent, which the app icon brings back as it is.
        .addNextIntent(Intent.makeMainActivity(ComponentName(this, MainActivity::class.java)))
        .addNextIntent(target)
        .intents
        // The list is singleTop: without FLAG_ACTIVITY_PREVIOUS_IS_TOP, Android hands the intent to this activity and starts no list.
        .also { it.first().addFlags(FLAG_ACTIVITY_MULTIPLE_TASK or FLAG_ACTIVITY_PREVIOUS_IS_TOP) }

/** The tasks of the app icon with open screens, or the ones without any, which a restart of the device leaves in the recent apps. */
private fun Activity.launcherTasks(open: Boolean): List<AppTask> {
    val list = ComponentName(this, MainActivity::class.java)
    return getSystemService(ActivityManager::class.java).appTasks.filter { task ->
        val info = unlessClosed { task.taskInfo }?.takeIf { it.baseIntent.action == ACTION_MAIN && it.baseIntent.component == list }
        val isOpen = info?.let { it.numActivities > 0 }
        isOpen == open
    }
}

/** The result of [action] on a task, or null if the task closed on its own meanwhile. */
private inline fun <T> unlessClosed(action: () -> T): T? =
    try {
        action()
    } catch (e: IllegalArgumentException) {
        Log.w(TAG, "The task closed on its own meanwhile:", e)
        null
    }
