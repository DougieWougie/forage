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
package me.dougals.forage.domain.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ArticleFilterTest {
    @Test fun startsWithIgnoresCaseAndLeadingSpace() {
        val f = ArticleFilter(text = "How to watch", match = FilterMatch.STARTS_WITH)
        assertTrue(f.matches(feedId = 1, title = "  how TO watch the F1 live"))
        assertFalse(f.matches(feedId = 1, title = "Here is how to watch the F1"))
    }

    @Test fun containsMatchesAnywhereInTheTitle() {
        val f = ArticleFilter(text = "deal", match = FilterMatch.CONTAINS)
        assertTrue(f.matches(1, "Best DEALS this week"))
        assertFalse(f.matches(1, "Kernel 7.3 released"))
    }

    @Test fun aFeedFilterOnlyAppliesToThatFeed() {
        val f = ArticleFilter(text = "How to watch", match = FilterMatch.STARTS_WITH, feedId = 7)
        assertTrue(f.matches(7, "How to watch X"))
        assertFalse(f.matches(8, "How to watch X"))
    }

    @Test fun surroundingSpaceInTheTextIsIgnoredAndBlankTextMatchesNothing() {
        assertTrue(ArticleFilter(text = "  watch ", match = FilterMatch.CONTAINS).matches(1, "How to watch X"))
        assertFalse(ArticleFilter(text = "   ", match = FilterMatch.CONTAINS).matches(1, "anything"))
        assertFalse(ArticleFilter(text = "", match = FilterMatch.STARTS_WITH).matches(1, "anything"))
    }

    @Test fun aListMutesATitleWhenAnyFilterMatches() {
        val filters = listOf(
            ArticleFilter(text = "How to watch", match = FilterMatch.STARTS_WITH),
            ArticleFilter(text = "sponsored", match = FilterMatch.CONTAINS, feedId = 2),
        )
        assertTrue(filters.mutes(1, "How to watch X"))
        assertTrue(filters.mutes(2, "A sponsored post"))
        assertFalse(filters.mutes(1, "A sponsored post"))
        assertFalse(emptyList<ArticleFilter>().mutes(1, "How to watch X"))
    }
}
