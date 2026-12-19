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

import app.cash.turbine.test
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import me.dougals.forage.domain.model.ArticleFilter
import me.dougals.forage.domain.model.FilterMatch
import me.dougals.forage.domain.repository.ArticleFilterRepository
import me.dougals.forage.domain.repository.FeedRepository
import me.dougals.forage.testutil.MainDispatcherExtension
import me.dougals.forage.testutil.awaitUntil
import me.dougals.forage.testutil.feed
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class FiltersViewModelTest {
    @JvmField @RegisterExtension val main = MainDispatcherExtension()

    private val filters = mockk<ArticleFilterRepository>(relaxed = true)
    private val feeds = mockk<FeedRepository>(relaxed = true).also {
        every { it.observeFeeds() } returns flowOf(listOf(feed(2, "TechRadar Gaming"), feed(3, "LWN")))
    }

    @Test fun rowsNameTheFeedAFilterIsLimitedTo() = runTest {
        every { filters.observeFilters() } returns flowOf(listOf(
            ArticleFilter(1, "How to watch", FilterMatch.STARTS_WITH, null),
            ArticleFilter(2, "deal", FilterMatch.CONTAINS, 2),
            ArticleFilter(3, "gone", FilterMatch.CONTAINS, 99),
        ))
        FiltersViewModel(filters, feeds).state.test {
            val s = awaitUntil { it.filters.isNotEmpty() }
            assertEquals(listOf(null, "TechRadar Gaming", null), s.filters.map { it.feedTitle })
            assertEquals(listOf("LWN", "TechRadar Gaming"), s.feeds.map { it.title })
        }
    }

    @Test fun addAndRemoveGoToTheRepositoryButBlankTextIsIgnored() = runTest {
        every { filters.observeFilters() } returns flowOf(emptyList())
        val vm = FiltersViewModel(filters, feeds)
        vm.add("  ", FilterMatch.CONTAINS, null)
        vm.add("How to watch", FilterMatch.STARTS_WITH, 2)
        vm.remove(5)
        coVerify(exactly = 1) { filters.addFilter(any(), any(), any()) }
        coVerify { filters.addFilter("How to watch", FilterMatch.STARTS_WITH, 2) }
        coVerify { filters.removeFilter(5) }
    }
}
