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
package me.dougals.forage.domain.repository

import kotlinx.coroutines.flow.Flow
import me.dougals.forage.domain.model.ArticleFilter
import me.dougals.forage.domain.model.FilterMatch

/** The user's [ArticleFilter]s. Kept on the device only; a filter limited to a feed goes when the feed does. */
interface ArticleFilterRepository {
    /** Oldest first. */
    fun observeFilters(): Flow<List<ArticleFilter>>
    /** Stores [text] trimmed; blank text is ignored. A null [feedId] means every feed. */
    suspend fun addFilter(text: String, match: FilterMatch, feedId: Long?)
    suspend fun removeFilter(id: Long)
}
