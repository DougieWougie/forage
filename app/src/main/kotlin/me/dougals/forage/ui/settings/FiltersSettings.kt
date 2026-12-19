/*
 * Forage - an RSS reader for Android
 * Copyright (C) 2026 Dougie Richardson
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of
 * the GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version. It is distributed WITHOUT ANY WARRANTY;
 * see the LICENSE file for details.
 */
package me.dougals.forage.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.dougals.forage.R
import me.dougals.forage.domain.model.Feed
import me.dougals.forage.domain.model.FilterMatch
import me.dougals.forage.presentation.settings.FilterRow
import me.dougals.forage.presentation.settings.FiltersViewModel

/** The Filters section of Settings: the filters, each removable, and a button to add one. */
@Composable
internal fun FiltersSettings(vm: FiltersViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    Column {
        Text(
            stringResource(R.string.filters_body),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.filters.isEmpty()) {
            Text(stringResource(R.string.filters_empty), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
        }
        state.filters.forEach { row -> FilterRowItem(row, onRemove = { vm.remove(row.filter.id) }) }
        OutlinedButton({ adding = true }, Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.filter_add)) }
    }
    if (adding) {
        AddFilterDialog(
            feeds = state.feeds,
            onDismiss = { adding = false },
            onAdd = { text, match, feedId -> adding = false; vm.add(text, match, feedId) },
        )
    }
}

@Composable
private fun FilterRowItem(row: FilterRow, onRemove: () -> Unit) {
    val summary = when (row.filter.match) {
        FilterMatch.STARTS_WITH -> stringResource(R.string.filter_summary_starts, row.filter.text)
        FilterMatch.CONTAINS -> stringResource(R.string.filter_summary_contains, row.filter.text)
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(summary, style = MaterialTheme.typography.titleSmall)
            Text(
                row.feedTitle ?: stringResource(R.string.filter_all_feeds),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onRemove) { Icon(Icons.Filled.Close, stringResource(R.string.cd_remove_filter, summary)) }
    }
}

@Composable
private fun AddFilterDialog(feeds: List<Feed>, onDismiss: () -> Unit, onAdd: (String, FilterMatch, Long?) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var match by rememberSaveable { mutableStateOf(FilterMatch.STARTS_WITH) }
    var feedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val allFeeds = stringResource(R.string.filter_all_feeds)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(match == FilterMatch.STARTS_WITH, { match = FilterMatch.STARTS_WITH }, label = { Text(stringResource(R.string.filter_starts_with)) })
                    FilterChip(match == FilterMatch.CONTAINS, { match = FilterMatch.CONTAINS }, label = { Text(stringResource(R.string.filter_contains)) })
                }
                OutlinedTextField(text, { text = it }, singleLine = true, label = { Text(stringResource(R.string.filter_field_text)) })
                Box {
                    OutlinedButton({ picking = true }) {
                        Text(feeds.firstOrNull { it.id == feedId }?.title ?: allFeeds, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Filled.ArrowDropDown, null)
                    }
                    DropdownMenu(picking, { picking = false }) {
                        DropdownMenuItem({ Text(allFeeds) }, { feedId = null; picking = false })
                        feeds.forEach { f -> DropdownMenuItem({ Text(f.title) }, { feedId = f.id; picking = false }) }
                    }
                }
            }
        },
        confirmButton = { TextButton({ onAdd(text, match, feedId) }, enabled = text.isNotBlank()) { Text(stringResource(R.string.action_add)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
