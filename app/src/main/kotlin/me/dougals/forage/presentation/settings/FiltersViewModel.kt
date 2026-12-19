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
package me.dougals.forage.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.dougals.forage.domain.model.ArticleFilter
import me.dougals.forage.domain.model.Feed
import me.dougals.forage.domain.model.FilterMatch
import me.dougals.forage.domain.repository.ArticleFilterRepository
import me.dougals.forage.domain.repository.FeedRepository
import javax.inject.Inject

/** A filter with the title of the feed it is limited to; [feedTitle] is null for one that applies to every feed. */
data class FilterRow(val filter: ArticleFilter, val feedTitle: String?)

/** [feeds] are the choices for limiting a new filter, by title. */
data class FiltersUiState(val filters: List<FilterRow> = emptyList(), val feeds: List<Feed> = emptyList())

@HiltViewModel
class FiltersViewModel @Inject constructor(
    private val filters: ArticleFilterRepository,
    feeds: FeedRepository,
) : ViewModel() {
    val state: StateFlow<FiltersUiState> = combine(filters.observeFilters(), feeds.observeFeeds()) { list, all ->
        val titles = all.associate { it.id to it.title }
        FiltersUiState(list.map { FilterRow(it, it.feedId?.let(titles::get)) }, all.sortedBy { it.title.lowercase() })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FiltersUiState())

    fun add(text: String, match: FilterMatch, feedId: Long?) {
        if (text.isBlank()) return
        viewModelScope.launch { filters.addFilter(text.trim(), match, feedId) }
    }

    fun remove(id: Long) { viewModelScope.launch { filters.removeFilter(id) } }
}
