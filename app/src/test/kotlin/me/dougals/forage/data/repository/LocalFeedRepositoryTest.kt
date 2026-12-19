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

import kotlinx.coroutines.ExperimentalCoroutinesApi
import me.dougals.forage.domain.model.Headline
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import me.dougals.forage.data.local.DbTestBase
import me.dougals.forage.data.remote.CacheValidators
import me.dougals.forage.data.remote.ParsedFeed
import me.dougals.forage.data.remote.ParsedItem
import me.dougals.forage.testutil.FakeFeedSource
import me.dougals.forage.testutil.RecordingSchedulers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class LocalFeedRepositoryTest : DbTestBase() {
    private val source = FakeFeedSource()
    private val schedulers = RecordingSchedulers()
    private val repo by lazy { LocalFeedRepository(db, source, schedulers) }

    private fun parsed(title: String, vararg guids: String) = ParsedFeed(
        title, "https://site/",
        guids.mapIndexed { i, g ->
            ParsedItem(g, "T-$g", "https://site/$g", "Ann", "sum", "<p>$g</p>", publishedAt = 1000L + i)
        },
    )

    @Test fun addFeedFetchesStoresFeedAndArticles() = runTest {
        source.feeds["https://a/feed"] = parsed("Feed A", "1", "2")
        val feed = repo.addFeed("https://a/feed").getOrThrow()
        assertEquals("Feed A", feed.title)
        assertEquals("https://site/", feed.siteUrl)
        assertEquals(2, feed.unreadCount)
        assertEquals(2, repo.observeUnread().first().size)
    }

    @Test fun markOlderReadAndUndoCoverMoreArticlesThanOneSqlStatementTakes() = runTest {
        val feedId = db.feedDao().insert(me.dougals.forage.data.local.FeedEntity(url = "https://a/feed", title = "A"))
        val count = 1_200
        db.articleDao().insertIgnore((1..count).map { articleEntity(feedId, "g$it", publishedAt = it.toLong()) })
        val newest = db.articleDao().getByFeedAndGuid(feedId, "g$count")!!.id

        val marked = repo.markOlderRead(newest)

        assertEquals(count - 1, marked.size)
        assertEquals(listOf(newest), repo.observeUnread().first().map { it.id })

        repo.setReadBatch(marked, false)
        assertEquals(count, repo.observeUnread().first().size)
    }

    @Test fun searchTrimsTheQueryAndIsEmptyWhenBlank() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1", "2")
        repo.addFeed("https://a/feed")
        assertEquals(listOf("T-2"), repo.search("  t-2 ").first().map { it.title })
        assertEquals(emptyList<Long>(), repo.search("   ").first().map { it.id })
    }

    @Test fun searchTakesWildcardCharactersLiterally() = runTest {
        val feedId = db.feedDao().insert(me.dougals.forage.data.local.FeedEntity(url = "https://a/feed", title = "A"))
        db.articleDao().insertIgnore(listOf(
            articleEntity(feedId, "a").copy(title = "50% off"),
            articleEntity(feedId, "b").copy(title = "snake_case"),
            articleEntity(feedId, "c").copy(title = "500 offers"),
            articleEntity(feedId, "d").copy(title = "snakeXcase"),
            articleEntity(feedId, "e").copy(title = "back\\slash"),
        ))
        assertEquals(listOf("50% off"), repo.search("0% o").first().map { it.title })
        assertEquals(listOf("snake_case"), repo.search("ke_c").first().map { it.title })
        assertEquals(listOf("back\\slash"), repo.search("k\\s").first().map { it.title })
        assertEquals(emptyList<String>(), repo.search("%").first().map { it.title }.filter { it == "500 offers" })
    }

    @Test fun addFeedFileUnderFolder() = runTest {
        source.feeds["https://a/feed"] = parsed("A")
        val folder = repo.createFolder("Tech").getOrThrow()
        val feed = repo.addFeed("https://a/feed", folder.id).getOrThrow()
        assertEquals(folder.id, feed.folderId)
    }

    @Test fun addFeedFetchFailureStoresNothing() = runTest {
        source.failing += "https://a/feed"
        assertTrue(repo.addFeed("https://a/feed").isFailure)
        assertEquals(0, db.feedDao().getAll().size)
    }

    @Test fun addingSameUrlTwiceFails() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        repo.addFeed("https://a/feed").getOrThrow()
        assertTrue(repo.addFeed("https://a/feed").isFailure)
        assertEquals(1, db.feedDao().getAll().size)
    }

    @Test fun refreshBackfillsThumbnailsOnArticlesStoredWithoutOneAndKeepsExistingOnes() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1", "2")
        repo.addFeed("https://a/feed").getOrThrow()
        db.articleDao().fillImageUrl(1, "2", "https://site/kept.jpg")

        val withImages = parsed("A", "1", "2")
        source.feeds["https://a/feed"] = withImages.copy(
            items = withImages.items.map { it.copy(imageUrl = "https://site/new-${it.guid}.jpg") },
        )
        repo.refresh().getOrThrow()

        val byGuid = db.articleDao().getAll().associate { it.guid to it.imageUrl }
        assertEquals("https://site/new-1.jpg", byGuid["1"])
        assertEquals("https://site/kept.jpg", byGuid["2"])
    }

    @Test fun refreshAddsOnlyNewItemsAndKeepsReadState() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        repo.addFeed("https://a/feed").getOrThrow()
        repo.setRead(repo.observeUnread().first().single().id, true)

        source.feeds["https://a/feed"] = parsed("A", "1", "2")
        val feedId = repo.observeFeeds().first().single().id
        assertEquals(me.dougals.forage.domain.model.SyncReport(newArticles = 1, newByFeed = mapOf(feedId to 1), newHeadlines = mapOf(feedId to listOf(Headline("T-2", 1001L)))), repo.refresh().getOrThrow())

        assertEquals(listOf("2"), repo.observeUnread().first().map { it.guid })
        assertEquals(2, db.articleDao().getAll().size)
    }

    @Test fun refreshReportsTheNewestThreeNewHeadlinesNewestFirst() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "0")
        repo.addFeed("https://a/feed").getOrThrow()
        source.feeds["https://a/feed"] = parsed("A", "0", "1", "2", "3", "4")
        val report = repo.refresh().getOrThrow()
        val feedId = repo.observeFeeds().first().single().id
        assertEquals(4, report.newByFeed.getValue(feedId))
        assertEquals(listOf("T-4", "T-3", "T-2"), report.newHeadlines.getValue(feedId).map { it.title })
    }

    @Test fun oneFailingFeedDoesNotBlockOthersButIsReported() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        source.feeds["https://b/feed"] = parsed("B", "1")
        repo.addFeed("https://a/feed").getOrThrow()
        repo.addFeed("https://b/feed").getOrThrow()
        source.feeds["https://b/feed"] = parsed("B", "1", "2")
        source.failing += "https://a/feed"
        val outcome = repo.refresh()
        assertTrue(outcome.isFailure)
        assertEquals(3, db.articleDao().getAll().size)

        // What the healthy feed brought in rides along with the failure, so a digest can still announce it.
        val partial = outcome.exceptionOrNull() as me.dougals.forage.domain.model.PartialRefreshException
        val bId = db.feedDao().getByUrl("https://b/feed")!!.id
        assertEquals(me.dougals.forage.domain.model.SyncReport(newArticles = 1, newByFeed = mapOf(bId to 1), newHeadlines = mapOf(bId to listOf(Headline("T-2", 1001L)))), partial.report)
        assertEquals("down: https://a/feed", partial.message)
    }

    @Test fun aRefreshWhereEveryFeedFailsIsAPlainFailure() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        repo.addFeed("https://a/feed").getOrThrow()
        source.failing += "https://a/feed"
        assertTrue(repo.refresh().exceptionOrNull() is java.io.IOException)
    }

    @Test fun refreshReportsProgressPerFeedAndClearsWhenDone() = runTest {
        val progress = me.dougals.forage.domain.model.RefreshProgress()
        val tracked = LocalFeedRepository(db, source, schedulers, progress = progress)
        source.feeds["https://a/feed"] = parsed("A", "1")
        source.feeds["https://b/feed"] = parsed("B", "1")
        tracked.addFeed("https://a/feed").getOrThrow()
        tracked.addFeed("https://b/feed").getOrThrow()

        val seen = mutableListOf<me.dougals.forage.domain.model.FeedProgress?>()
        val job = launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) { progress.state.collect { seen += it } }
        tracked.refresh().getOrThrow()
        job.cancel()

        assertEquals(
            listOf(
                null,
                me.dougals.forage.domain.model.FeedProgress(0, 2),
                me.dougals.forage.domain.model.FeedProgress(1, 2),
                null,
            ),
            seen,
        )
    }

    @Test fun savingSchedulesArchiveAndUnsavingDropsIt() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        repo.addFeed("https://a/feed").getOrThrow()
        val id = repo.observeUnread().first().single().id
        repo.setSaved(id, true)
        assertEquals(listOf(id), schedulers.archived)
        assertEquals(listOf(id), repo.observeSaved().first().map { it.id })
        db.articleDao().saveOfflineHtml(id, "<p/>")
        repo.setSaved(id, false)
        assertNull(db.articleDao().getById(id)!!.offlineHtml)
        assertEquals(0, repo.observeSaved().first().size)
    }

    @Test fun offlineUsageAndClearingFollowTheStoredCopies() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1", "2")
        repo.addFeed("https://a/feed").getOrThrow()
        val (a, b) = repo.observeUnread().first().map { it.id }
        repo.setSaved(a, true)
        db.articleDao().saveOfflineHtml(a, "1234")
        db.articleDao().saveOfflineHtml(b, "56")
        assertEquals(me.dougals.forage.domain.model.OfflineUsage(2, 6), repo.observeOfflineUsage().first())
        repo.clearOfflineCopies(includeSaved = false)
        assertEquals(me.dougals.forage.domain.model.OfflineUsage(1, 4), repo.observeOfflineUsage().first())
        repo.clearOfflineCopies(includeSaved = true)
        assertEquals(me.dougals.forage.domain.model.OfflineUsage(), repo.observeOfflineUsage().first())
        assertEquals(listOf(a), repo.observeSaved().first().map { it.id })
    }

    @Test fun localModeNeverQueuesSyncChangesOrSchedulesFlush() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        repo.addFeed("https://a/feed").getOrThrow()
        val id = repo.observeUnread().first().single().id
        repo.setRead(id, true)
        repo.setSaved(id, true)
        assertEquals(0, db.pendingChangeDao().getAll().size)
        assertEquals(0, schedulers.flushes)
    }

    @Test fun deletingFolderKeepsItsFeeds() = runTest {
        source.feeds["https://a/feed"] = parsed("A")
        val folder = repo.createFolder("Tech").getOrThrow()
        val feed = repo.addFeed("https://a/feed", folder.id).getOrThrow()
        repo.deleteFolder(folder.id)
        assertNull(db.feedDao().getById(feed.id)!!.folderId)
        assertNotNull(db.feedDao().getById(feed.id))
    }

    @Test fun moveFeedFilesItUnderAnotherFolderOrNone() = runTest {
        source.feeds["https://a/feed"] = parsed("A")
        val tech = repo.createFolder("Tech").getOrThrow()
        val feed = repo.addFeed("https://a/feed").getOrThrow()
        assertTrue(repo.moveFeed(feed.id, tech.id).isSuccess)
        assertEquals(tech.id, db.feedDao().getById(feed.id)!!.folderId)
        assertTrue(repo.moveFeed(feed.id, null).isSuccess)
        assertNull(db.feedDao().getById(feed.id)!!.folderId)
    }

    @Test fun movingAMissingFeedFails() = runTest {
        assertTrue(repo.moveFeed(999, null).isFailure)
    }

    @Test fun removeFeedDeletesItsArticles() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        val feed = repo.addFeed("https://a/feed").getOrThrow()
        repo.removeFeed(feed.id)
        assertEquals(0, db.articleDao().getAll().size)
    }

    @Test fun newArticlesAreStoredWithAPlainTextSnippet() = runTest {
        source.feeds["https://a/feed"] = ParsedFeed(
            "A", null, listOf(ParsedItem("1", "T", "https://site/1", null, "<p>Hello <b>there</b></p>", "<p>full</p>", publishedAt = 5)),
        )
        repo.addFeed("https://a/feed")
        assertEquals("Hello there", db.articleDao().getAll().single().snippet)
    }

    private suspend fun subscribe(count: Int): List<String> {
        val urls = (1..count).map { "https://f$it/feed" }
        urls.forEachIndexed { i, u ->
            source.feeds[u] = parsed("F$i", "1")
            db.feedDao().insert(me.dougals.forage.data.local.FeedEntity(url = u, title = "F$i"))
        }
        return urls
    }

    @Test fun feedsAreFetchedInParallelButNeverMoreThanSixAtOnce() = runTest {
        subscribe(15)
        source.delayMs = 50
        repo.refresh().getOrThrow()
        assertTrue("peak was ${source.peak}", source.peak in 2..6)
        assertEquals(6, source.peak)
        assertEquals(15, db.articleDao().getAll().size)
    }

    @Test fun aFailingFeedStillLeavesTheOthersRefreshedAndTheFirstFailureInFeedOrderIsReported() = runTest {
        val urls = subscribe(8)
        source.delayMs = 20
        source.failing += urls[5]
        source.failing += urls[2]
        val outcome = repo.refresh()
        assertEquals(6, db.articleDao().getAll().size)
        assertEquals("down: ${urls[2]}", outcome.exceptionOrNull()!!.message)
    }

    @Test fun validatorsAreStoredAndSentOnTheNextRefreshAndA304MeansNothingNew() = runTest {
        val (url) = subscribe(1)
        source.etags[url] = "\"v1\""
        source.lastModifieds[url] = "Mon, 01 Jan 2024 00:00:00 GMT"

        assertEquals(1, repo.refresh().getOrThrow().newArticles)
        assertEquals(CacheValidators(), source.sent.last().second)
        val stored = db.feedDao().getByUrl(url)!!
        assertEquals("\"v1\"", stored.etag)
        assertEquals("Mon, 01 Jan 2024 00:00:00 GMT", stored.lastModified)

        val second = repo.refresh().getOrThrow()
        assertEquals(CacheValidators("\"v1\"", "Mon, 01 Jan 2024 00:00:00 GMT"), source.sent.last().second)
        assertEquals(me.dougals.forage.domain.model.SyncReport(), second)
        assertEquals(1, db.articleDao().getAll().size)
    }

    @Test fun aChangedFeedReplacesTheStoredValidatorsAndBringsInNewArticles() = runTest {
        val (url) = subscribe(1)
        source.etags[url] = "\"v1\""
        repo.refresh().getOrThrow()
        source.etags[url] = "\"v2\""
        source.feeds[url] = parsed("F0", "1", "2")
        assertEquals(1, repo.refresh().getOrThrow().newArticles)
        assertEquals("\"v2\"", db.feedDao().getByUrl(url)!!.etag)
    }

    @Test fun aFeedWithoutValidatorsClearsOldOnesAndIsFetchedInFull() = runTest {
        val (url) = subscribe(1)
        source.etags[url] = "\"v1\""
        repo.refresh().getOrThrow()
        source.etags.remove(url)
        repo.refresh().getOrThrow()
        assertEquals(null, db.feedDao().getByUrl(url)!!.etag)
    }

    @Test fun validatorsAreNotRememberedForAFetchThatFailed() = runTest {
        val (url) = subscribe(1)
        source.etags[url] = "\"v1\""
        repo.refresh().getOrThrow()
        source.etags[url] = "\"v2\""
        source.failing += url
        repo.refresh()
        assertEquals("\"v1\"", db.feedDao().getByUrl(url)!!.etag)
    }

    @Test fun refreshStoresArticlesMatchingAFilterAsReadAndLeavesThemOutOfTheReport() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        val feed = repo.addFeed("https://a/feed").getOrThrow()
        RoomArticleFilterRepository(db).addFilter("how to watch", me.dougals.forage.domain.model.FilterMatch.STARTS_WITH, null)
        source.feeds["https://a/feed"] = ParsedFeed(
            "A", "https://site/",
            listOf(
                ParsedItem("1", "T-1", "https://site/1", null, "sum", null, publishedAt = 1000L),
                ParsedItem("2", "How to watch the final", "https://site/2", null, "sum", null, publishedAt = 2000L),
                ParsedItem("3", "Kernel news", "https://site/3", null, "sum", null, publishedAt = 3000L),
            ),
        )

        val report = repo.refresh().getOrThrow()

        assertEquals(true, db.articleDao().getByFeedAndGuid(feed.id, "2")!!.isRead)
        assertEquals(false, db.articleDao().getByFeedAndGuid(feed.id, "3")!!.isRead)
        assertEquals(1, report.newArticles)
        assertEquals(mapOf(feed.id to 1), report.newByFeed)
        assertEquals(listOf("Kernel news"), report.newHeadlines[feed.id]!!.map { it.title })
    }

    @Test fun aFeedWhoseOnlyNewArticlesAreFilteredGainsNothing() = runTest {
        source.feeds["https://a/feed"] = parsed("A", "1")
        val feed = repo.addFeed("https://a/feed").getOrThrow()
        RoomArticleFilterRepository(db).addFilter("watch", me.dougals.forage.domain.model.FilterMatch.CONTAINS, feed.id)
        source.feeds["https://a/feed"] = ParsedFeed(
            "A", "https://site/", listOf(ParsedItem("2", "Where to watch", "https://site/2", null, "sum", null, publishedAt = 2000L)),
        )

        val report = repo.refresh().getOrThrow()

        assertEquals(0, report.newArticles)
        assertTrue(report.newByFeed.isEmpty())
        assertEquals(1, repo.observeUnread().first().size)
    }
}
