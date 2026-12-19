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

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import me.dougals.forage.data.local.DbTestBase
import me.dougals.forage.domain.model.ArticleFilter
import me.dougals.forage.domain.model.FilterMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RoomArticleFilterRepositoryTest : DbTestBase() {
    private val repo by lazy { RoomArticleFilterRepository(db) }

    @Test fun addedFiltersAreObservedTrimmedAndRemovable() = runTest {
        val feedId = newFeed()
        repo.addFilter("  How to watch ", FilterMatch.STARTS_WITH, null)
        repo.addFilter("deal", FilterMatch.CONTAINS, feedId)

        val filters = repo.observeFilters().first()
        assertEquals(
            listOf(
                ArticleFilter(filters[0].id, "How to watch", FilterMatch.STARTS_WITH, null),
                ArticleFilter(filters[1].id, "deal", FilterMatch.CONTAINS, feedId),
            ),
            filters,
        )

        repo.removeFilter(filters[0].id)
        assertEquals(listOf("deal"), repo.observeFilters().first().map { it.text })
    }

    @Test fun blankTextIsNotStored() = runTest {
        repo.addFilter("   ", FilterMatch.CONTAINS, null)
        assertTrue(repo.observeFilters().first().isEmpty())
    }

    @Test fun removingAFeedRemovesItsFilters() = runTest {
        val feedId = newFeed()
        repo.addFilter("deal", FilterMatch.CONTAINS, feedId)
        repo.addFilter("How to watch", FilterMatch.STARTS_WITH, null)
        db.feedDao().delete(feedId)
        assertEquals(listOf("How to watch"), repo.observeFilters().first().map { it.text })
    }
}
