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
package me.dougals.forage.di

import android.content.Context
import android.net.ConnectivityManager
import me.dougals.forage.data.net.ConnectivityNetworkStatus
import android.webkit.CookieManager
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import me.dougals.forage.domain.auth.SessionCapture
import me.dougals.forage.data.auth.SessionCookieInterceptor
import me.dougals.forage.domain.auth.SessionStore
import me.dougals.forage.data.auth.PrefsSessionStore
import me.dougals.forage.data.auth.KeystoreSecretCipher
import me.dougals.forage.data.auth.SecretCipher
import me.dougals.forage.data.auth.securePrefs
import me.dougals.forage.data.content.ImageResourceFetcher
import me.dougals.forage.data.content.CoilThumbnailCache
import me.dougals.forage.data.content.OfflineArchiver
import me.dougals.forage.data.content.SnippetBackfill
import me.dougals.forage.domain.repository.ThumbnailCache
import me.dougals.forage.data.content.OkHttpPageFetcher
import me.dougals.forage.data.content.PageFetcher
import me.dougals.forage.data.local.ForageDatabase
import me.dougals.forage.domain.nextcloud.CredentialStore
import me.dougals.forage.data.nextcloud.NextcloudApiProvider
import me.dougals.forage.domain.nextcloud.NextcloudLoginFlow
import me.dougals.forage.data.nextcloud.NextcloudSyncer
import me.dougals.forage.data.nextcloud.OkHttpNextcloudLoginFlow
import me.dougals.forage.data.nextcloud.PendingChangeFlusher
import me.dougals.forage.data.nextcloud.PrefsSyncStateStore
import me.dougals.forage.data.nextcloud.RetrofitNextcloudApiProvider
import me.dougals.forage.domain.nextcloud.SyncStateStore
import me.dougals.forage.data.nextcloud.PrefsCredentialStore
import me.dougals.forage.data.opml.OpmlTransfer
import me.dougals.forage.domain.opml.OpmlExchange
import me.dougals.forage.data.suggestions.AssetSuggestionCatalogue
import me.dougals.forage.domain.suggest.SuggestionCatalogue
import me.dougals.forage.data.remote.FeedFetcher
import me.dougals.forage.data.remote.FeedParser
import me.dougals.forage.data.remote.FeedSource
import me.dougals.forage.data.repository.LocalFeedRepository
import me.dougals.forage.data.repository.RoomArticleFilterRepository
import me.dougals.forage.domain.repository.ArticleFilterRepository
import me.dougals.forage.data.repository.ModeAwareFeedRepository
import me.dougals.forage.data.repository.NextcloudFeedRepository
import me.dougals.forage.data.settings.DataStoreSettingsRepository
import me.dougals.forage.data.settings.settingsDataStore
import me.dougals.forage.data.work.ArchiveScheduler
import me.dougals.forage.data.work.SyncScheduler
import me.dougals.forage.data.work.WorkManagerSchedulers
import me.dougals.forage.AppNotificationTargets
import me.dougals.forage.data.notify.AndroidDigestNotifier
import me.dougals.forage.data.notify.NotificationTargets
import me.dougals.forage.domain.app.AppVisibility
import me.dougals.forage.domain.app.AppVisibilityTracker
import me.dougals.forage.domain.content.ArticleDownloader
import me.dougals.forage.domain.content.ImageFetcher
import me.dougals.forage.domain.model.RefreshProgress
import me.dougals.forage.domain.notify.DigestNotifier
import me.dougals.forage.domain.notify.NewArticleDigest
import me.dougals.forage.domain.repository.FeedRepository
import me.dougals.forage.domain.repository.SettingsRepository
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/** Client for fetching feeds and article pages: carries per-host session cookies, nothing else. */
@Qualifier annotation class WebClient

/** Client for the Nextcloud API: no cookie interceptor; Basic auth is added by the API provider. */
@Qualifier annotation class ApiClient

/** Whole-call ceilings (connect to last byte). 180 s moves a 10 MB feed at about 55 kB/s. */
internal const val WEB_CALL_TIMEOUT_S = 180L

/** 240 s moves a 15 MB image at about 65 kB/s; the Nextcloud API calls are far smaller. */
internal const val API_CALL_TIMEOUT_S = 240L

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun database(@ApplicationContext c: Context): ForageDatabase =
        Room.databaseBuilder(c, ForageDatabase::class.java, "forage.db")
            .addMigrations(ForageDatabase.MIGRATION_1_2, ForageDatabase.MIGRATION_2_3, ForageDatabase.MIGRATION_3_4).build()

    @Provides @Singleton fun secretCipher(): SecretCipher = KeystoreSecretCipher()
    @Provides @Singleton fun sessionStore(@ApplicationContext c: Context, cipher: SecretCipher): SessionStore = PrefsSessionStore(securePrefs(c, "sessions", legacyName = "forage_sessions"), cipher)
    @Provides @Singleton fun credentialStore(@ApplicationContext c: Context, cipher: SecretCipher): CredentialStore = PrefsCredentialStore(securePrefs(c, "nextcloud", legacyName = "forage_nextcloud"), cipher)
    @Provides @Singleton
    fun syncState(@ApplicationContext c: Context): SyncStateStore =
        PrefsSyncStateStore(c.getSharedPreferences("sync_state", Context.MODE_PRIVATE))

    @Provides @Singleton
    fun settings(@ApplicationContext c: Context): SettingsRepository = DataStoreSettingsRepository(c.settingsDataStore)

    @Provides @Singleton @WebClient
    fun webClient(sessions: SessionStore): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(WEB_CALL_TIMEOUT_S, TimeUnit.SECONDS)
        .addNetworkInterceptor(SessionCookieInterceptor(sessions))
        .build()

    @Provides @Singleton @ApiClient
    fun apiClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(API_CALL_TIMEOUT_S, TimeUnit.SECONDS).build()

    @Provides @Singleton
    fun nextcloudApi(creds: CredentialStore, @ApiClient client: OkHttpClient): NextcloudApiProvider =
        RetrofitNextcloudApiProvider(creds, client)

    @Provides @Singleton
    fun nextcloudLoginFlow(@ApiClient client: OkHttpClient): NextcloudLoginFlow = OkHttpNextcloudLoginFlow(client)

    @Provides @Singleton
    fun feedSource(@WebClient client: OkHttpClient, settings: SettingsRepository): FeedSource =
        FeedFetcher(client, FeedParser(), allowLocalNetwork = { settings.settings.first().allowLocalNetwork })

    @Provides @Singleton
    fun pageFetcher(@WebClient client: OkHttpClient, settings: SettingsRepository): PageFetcher =
        OkHttpPageFetcher(client, allowPrivateNetworks = { settings.settings.first().allowLocalNetwork })

    @Provides @Singleton
    fun imageFetcher(@ApiClient client: OkHttpClient): ImageResourceFetcher = ImageResourceFetcher(client)

    @Provides @Singleton fun schedulers(@ApplicationContext c: Context) = WorkManagerSchedulers(c)
    @Provides fun syncScheduler(s: WorkManagerSchedulers): SyncScheduler = s
    @Provides fun archiveScheduler(s: WorkManagerSchedulers): ArchiveScheduler = s

    @Provides @Singleton fun flusher(db: ForageDatabase, api: NextcloudApiProvider) = PendingChangeFlusher(db, api)
    @Provides @Singleton
    fun syncer(db: ForageDatabase, api: NextcloudApiProvider, state: SyncStateStore, archive: ArchiveScheduler) =
        NextcloudSyncer(db, api, state, archive)
    @Provides @Singleton fun archiver(db: ForageDatabase, fetcher: PageFetcher) = OfflineArchiver(db, fetcher)
    @Provides fun articleDownloader(archiver: OfflineArchiver): ArticleDownloader = archiver
    @Provides fun imageFetcherInterface(fetcher: ImageResourceFetcher): ImageFetcher = fetcher

    @Provides @Singleton fun snippetBackfill(db: ForageDatabase) = SnippetBackfill(db)

    @Provides @Singleton fun thumbnailCache(@ApplicationContext c: Context): ThumbnailCache = CoilThumbnailCache(c)

    @Provides @Singleton fun refreshProgress() = RefreshProgress()

    @Provides @Singleton
    fun feedRepository(
        db: ForageDatabase, source: FeedSource, api: NextcloudApiProvider, flusher: PendingChangeFlusher,
        syncer: NextcloudSyncer, sync: SyncScheduler, archive: ArchiveScheduler, settings: SettingsRepository,
        progress: RefreshProgress, @ApplicationContext context: Context,
    ): FeedRepository = ModeAwareFeedRepository(
        mode = settings.settings.map { it.syncMode }.distinctUntilChanged(),
        local = LocalFeedRepository(db, source, archive, progress = progress),
        nextcloud = NextcloudFeedRepository(db, api, flusher, syncer, sync, archive),
        network = ConnectivityNetworkStatus(context.getSystemService(ConnectivityManager::class.java)),
    )

    @Provides @Singleton fun articleFilters(db: ForageDatabase): ArticleFilterRepository = RoomArticleFilterRepository(db)

    @Provides @Singleton fun appVisibilityTracker() = AppVisibilityTracker()
    @Provides fun appVisibility(tracker: AppVisibilityTracker): AppVisibility = tracker
    @Provides @Singleton fun notificationTargets(@ApplicationContext c: Context): NotificationTargets = AppNotificationTargets(c)
    @Provides @Singleton
    fun digestNotifier(@ApplicationContext c: Context, targets: NotificationTargets, visibility: AppVisibility): DigestNotifier =
        AndroidDigestNotifier(c, targets, visibility)
    @Provides
    fun newArticleDigest(repo: FeedRepository, settings: SettingsRepository, state: SyncStateStore, notifier: DigestNotifier) =
        NewArticleDigest(repo, settings, state, notifier)

    @Provides @Singleton fun suggestionCatalogue(@ApplicationContext c: Context): SuggestionCatalogue = AssetSuggestionCatalogue(c)

    @Provides fun opmlExchange(repo: FeedRepository): OpmlExchange = OpmlTransfer(repo)

    @Provides
    fun sessionCapture(store: SessionStore) = SessionCapture({ url -> CookieManager.getInstance().getCookie(url) }, store)
}
