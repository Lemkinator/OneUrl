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

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import de.lemke.commonutils.ui.utils.onSingleLaunchClick
import de.lemke.oneurl.R
import de.lemke.oneurl.databinding.ListviewHeaderProviderBinding
import de.lemke.oneurl.databinding.ListviewItemProviderBinding
import de.lemke.oneurl.databinding.ViewProviderTagBinding
import de.lemke.oneurl.domain.model.ShorteningProvider

/** Shows the services in groups, each as one entry for a screen reader plus its info button. */
class ProviderAdapter(
    private val onClick: (ShorteningProvider) -> Unit,
    private val onInfoClick: (ShorteningProvider) -> Unit,
) : ListAdapter<ProviderEntry, ProviderAdapter.EntryViewHolder>(EntryDiffCallback) {
    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            is ProviderEntry.Header -> R.layout.listview_header_provider
            is ProviderEntry.Service -> R.layout.listview_item_provider
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): EntryViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            R.layout.listview_header_provider -> HeaderViewHolder(ListviewHeaderProviderBinding.inflate(inflater, parent, false))
            else -> ServiceViewHolder(ListviewItemProviderBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(
        holder: EntryViewHolder,
        position: Int,
    ) {
        when (val entry = getItem(position)) {
            is ProviderEntry.Header -> (holder as HeaderViewHolder).bind(entry)
            is ProviderEntry.Service -> (holder as ServiceViewHolder).bind(entry)
        }
    }

    sealed class EntryViewHolder(view: View) : RecyclerView.ViewHolder(view)

    class HeaderViewHolder(private val binding: ListviewHeaderProviderBinding) : EntryViewHolder(binding.root) {
        init {
            ViewCompat.setAccessibilityHeading(binding.root, true)
        }

        fun bind(header: ProviderEntry.Header) {
            binding.root.setText(header.group.title)
        }
    }

    inner class ServiceViewHolder(private val binding: ListviewItemProviderBinding) : EntryViewHolder(binding.root) {
        private val context = binding.root.context

        fun bind(service: ProviderEntry.Service) {
            val provider = service.provider
            binding.providerTitle.text = provider.name
            binding.providerRadio.isVisible = service.selected != null
            binding.providerRadio.isChecked = service.selected == true
            showTags(service.tags)
            binding.root.contentDescription =
                (listOf(provider.name) + service.tags.map { context.getString(it.spoken) }).joinToString(" ") { "$it." }
            ViewCompat.setStateDescription(binding.root, service.selected?.let { context.getString(stateOf(it)) })
            binding.providerInfo.contentDescription = context.getString(R.string.provider_info_for, provider.name)
            binding.providerInfo.onSingleLaunchClick { onInfoClick(provider) }
            binding.root.onSingleLaunchClick { onClick(provider) }
            binding.root.setOnLongClickListener {
                onInfoClick(provider)
                true
            }
        }

        private fun stateOf(selected: Boolean) = if (selected) R.string.provider_state_selected else R.string.provider_state_not_selected

        private fun showTags(tags: List<ProviderTag>) {
            binding.providerTags.removeAllViews()
            tags.forEach { tag ->
                val view: TextView = ViewProviderTagBinding.inflate(LayoutInflater.from(context), binding.providerTags, true).providerTag
                view.setText(tag.label)
                view.setTextColor(context.getColor(tag.textColor))
                view.backgroundTintList = ColorStateList.valueOf(context.getColor(tag.background))
            }
            binding.providerTags.isVisible = tags.isNotEmpty()
        }
    }

    private object EntryDiffCallback : DiffUtil.ItemCallback<ProviderEntry>() {
        override fun areItemsTheSame(
            oldItem: ProviderEntry,
            newItem: ProviderEntry,
        ): Boolean = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: ProviderEntry,
            newItem: ProviderEntry,
        ): Boolean = oldItem == newItem
    }
}
