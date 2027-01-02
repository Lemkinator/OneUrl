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

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.core.widget.SeslScrollable
import androidx.fragment.app.commit
import dagger.hilt.android.AndroidEntryPoint
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.ActivityKeyBinding
import de.lemke.oneurl.domain.model.KeyService
import dev.oneuiproject.oneui.app.AbsFloatingScrollActivity
import dev.oneuiproject.oneui.layout.ToolbarLayout

/** The page that sets up the API key of one service. */
@AndroidEntryPoint
class KeyActivity : AbsFloatingScrollActivity() {
    private lateinit var binding: ActivityKeyBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val service = KeyService.entries.firstOrNull { it.name == intent.getStringExtra(KeyViewModel.KEY_SERVICE) }
        if (service == null) {
            Log.w(TAG, "Finishing: the intent carries no known service")
            finish()
            return
        }
        binding = ActivityKeyBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.setTitle(getString(R.string.set_up_service, service.title))
        if (savedInstanceState == null) supportFragmentManager.commit { add(R.id.key_content, KeyFragment.newInstance(service)) }
    }

    override fun getLayout(): ToolbarLayout = binding.root

    override fun getScrollingView(): SeslScrollable = binding.keyScroll

    override fun autoApplyBottomPadding(): Boolean = true

    companion object {
        private const val TAG = "KeyActivity"

        fun intent(
            context: Context,
            service: KeyService,
        ): Intent = Intent(context, KeyActivity::class.java).putExtra(KeyViewModel.KEY_SERVICE, service.name)
    }
}
