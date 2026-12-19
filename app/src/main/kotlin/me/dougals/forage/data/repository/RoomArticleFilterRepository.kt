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
package me.dougals.forage.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import me.dougals.forage.data.local.ArticleFilterEntity
import me.dougals.forage.data.local.ForageDatabase
import me.dougals.forage.data.mapper.toDomain
import me.dougals.forage.domain.model.ArticleFilter
import me.dougals.forage.domain.model.FilterMatch
import me.dougals.forage.domain.repository.ArticleFilterRepository

/** Filters live in Room in both modes: Nextcloud News has no equivalent, so they are never synced. */
class RoomArticleFilterRepository(private val db: ForageDatabase) : ArticleFilterRepository {
    override fun observeFilters(): Flow<List<ArticleFilter>> =
        db.articleFilterDao().observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun addFilter(text: String, match: FilterMatch, feedId: Long?) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        db.articleFilterDao().insert(ArticleFilterEntity(text = trimmed, matchType = match, feedId = feedId))
    }

    override suspend fun removeFilter(id: Long) = db.articleFilterDao().delete(id)
}

/** The stored filters, for the refresh paths that apply them. */
internal suspend fun ForageDatabase.articleFilters(): List<ArticleFilter> = articleFilterDao().getAll().map { it.toDomain() }
