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

import android.os.Bundle
import androidx.core.widget.SeslScrollable
import dagger.hilt.android.AndroidEntryPoint
import de.lemke.commonutils.ui.utils.onSingleLaunchClick
import de.lemke.commonutils.ui.utils.sendEmail
import de.lemke.commonutils.ui.utils.singleLaunchActivity
import de.lemke.oneurl.BuildConfig
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.ActivityHelpBinding
import dev.oneuiproject.oneui.app.AbsFloatingScrollActivity
import dev.oneuiproject.oneui.layout.ToolbarLayout

@AndroidEntryPoint
class HelpActivity : AbsFloatingScrollActivity() {
    private lateinit var binding: ActivityHelpBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityHelpBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.providerInfoButton.onSingleLaunchClick { singleLaunchActivity(ProviderActivity.intent(this, ProviderScreenMode.Info)) }
        binding.contactMeButton.onSingleLaunchClick {
            sendEmail(getString(R.string.commonutils_email), BuildConfig.APP_NAME, getString(R.string.help_email_text))
        }
    }

    override fun getLayout(): ToolbarLayout = binding.toolbarLayout

    override fun getScrollingView(): SeslScrollable = binding.helpContent

    override fun autoApplyBottomPadding(): Boolean = true
}
