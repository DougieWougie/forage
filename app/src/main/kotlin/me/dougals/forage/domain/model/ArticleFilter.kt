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

/** How an [ArticleFilter]'s text is compared with an article title. Both ignore case. */
enum class FilterMatch { STARTS_WITH, CONTAINS }

/**
 * A rule that marks new articles read as they arrive, for titles the user never wants to see (such as TechRadar's
 * "How to watch ..." posts). Applies to every feed when [feedId] is null.
 */
data class ArticleFilter(val id: Long = 0, val text: String, val match: FilterMatch, val feedId: Long? = null) {
    fun matches(feedId: Long, title: String): Boolean {
        if (this.feedId != null && this.feedId != feedId) return false
        val needle = text.trim()
        if (needle.isEmpty()) return false
        val haystack = title.trimStart()
        return when (match) {
            FilterMatch.STARTS_WITH -> haystack.startsWith(needle, ignoreCase = true)
            FilterMatch.CONTAINS -> haystack.contains(needle, ignoreCase = true)
        }
    }
}

/** True when any filter matches the title of an article in [feedId]. */
fun List<ArticleFilter>.mutes(feedId: Long, title: String): Boolean = any { it.matches(feedId, title) }
