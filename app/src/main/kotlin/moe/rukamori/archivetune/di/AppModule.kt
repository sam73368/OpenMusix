/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.di

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import moe.rukamori.archivetune.constants.MaxSongCacheSizeKey
import moe.rukamori.archivetune.db.InternalDatabase
import moe.rukamori.archivetune.db.MusicDatabase
import moe.rukamori.archivetune.listentogether.ListenTogetherClient
import moe.rukamori.archivetune.playback.BlockingCallMonitor
import moe.rukamori.archivetune.storage.CacheBudget
import moe.rukamori.archivetune.storage.StorageFolderKind
import moe.rukamori.archivetune.storage.StorageLocationRepository
import moe.rukamori.archivetune.utils.TvPerformance
import moe.rukamori.archivetune.utils.dataStore
import moe.rukamori.archivetune.utils.get
import moe.rukamori.archivetune.constants.MaxVideoCacheSizeKey
import java.io.File
import java.util.NavigableSet
import java.util.TreeSet
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class PlayerCache

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadCache

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class VideoCache

@dagger.hilt.EntryPoint
@InstallIn(SingletonComponent::class)
interface CanvasCacheEntryPoint {
    // Canvas loops are video: keep them out of the song cache so a slow video write never blocks a song.
    @VideoCache
    fun playerCache(): Cache
}

@dagger.hilt.EntryPoint
@InstallIn(SingletonComponent::class)
interface VideoCacheEntryPoint {
    @VideoCache
    fun videoCache(): Cache
}

internal class LazyCache(
    private val create: () -> Cache,
) : Cache {
    private val lock = Any()
    private var cache: Cache? = null
    private var released = false

    private fun delegate(): Cache =
        synchronized(lock) {
            check(!released) { "Cache has been released" }
            cache ?: create().also { cache = it }
        }

    private inline fun <T> withDelegate(
        operation: String,
        crossinline block: (Cache) -> T,
    ): T = BlockingCallMonitor.track(BlockingCallMonitor.CACHE, operation) { block(delegate()) }

    override fun addListener(
        key: String,
        listener: Cache.Listener,
    ) = withDelegate("addListener") { cache -> cache.addListener(key, listener) }

    override fun removeListener(
        key: String,
        listener: Cache.Listener,
    ) {
        val existing = synchronized(lock) { cache } ?: return
        existing.removeListener(key, listener)
    }

    override fun getCachedSpans(key: String): NavigableSet<CacheSpan> = withDelegate("getCachedSpans") { cache -> cache.getCachedSpans(key) }

    override fun getKeys(): NavigableSet<String> = withDelegate("getKeys") { cache -> TreeSet(cache.keys) }

    override fun getCacheSpace(): Long = withDelegate("getCacheSpace") { cache -> cache.cacheSpace }

    override fun getUid(): Long = withDelegate("getUid") { cache -> cache.uid }

    override fun getCachedLength(
        key: String,
        position: Long,
        length: Long,
    ): Long = withDelegate("getCachedLength") { cache -> cache.getCachedLength(key, position, length) }

    override fun getCachedBytes(
        key: String,
        position: Long,
        length: Long,
    ): Long = withDelegate("getCachedBytes") { cache -> cache.getCachedBytes(key, position, length) }

    override fun applyContentMetadataMutations(
        key: String,
        mutations: ContentMetadataMutations,
    ) = withDelegate("applyContentMetadataMutations") { cache -> cache.applyContentMetadataMutations(key, mutations) }

    override fun getContentMetadata(key: String): ContentMetadata = withDelegate("getContentMetadata") { cache -> cache.getContentMetadata(key) }

    override fun startReadWrite(
        key: String,
        position: Long,
        length: Long,
    ): CacheSpan = delegate().startReadWrite(key, position, length)

    override fun startReadWriteNonBlocking(
        key: String,
        position: Long,
        length: Long,
    ): CacheSpan? = withDelegate("startReadWriteNonBlocking") { cache -> cache.startReadWriteNonBlocking(key, position, length) }

    override fun startFile(
        key: String,
        position: Long,
        maxLength: Long,
    ): File = withDelegate("startFile") { cache -> cache.startFile(key, position, maxLength) }

    override fun commitFile(
        file: File,
        length: Long,
    ) = withDelegate("commitFile") { cache -> cache.commitFile(file, length) }

    override fun releaseHoleSpan(holeSpan: CacheSpan) = withDelegate("releaseHoleSpan") { cache -> cache.releaseHoleSpan(holeSpan) }

    override fun removeSpan(span: CacheSpan) = withDelegate("removeSpan") { cache -> cache.removeSpan(span) }

    override fun removeResource(key: String) = withDelegate("removeResource") { cache -> cache.removeResource(key) }

    override fun isCached(
        key: String,
        position: Long,
        length: Long,
    ): Boolean = withDelegate("isCached") { cache -> cache.isCached(key, position, length) }

    override fun release() {
        val toRelease = synchronized(lock) {
            if (released) return
            released = true
            cache.also { cache = null }
        }
        toRelease?.release()
    }
}

internal const val VIDEO_CACHE_DATABASE_NAME = "archivetune_video_cache.db"

internal class MediaCacheDatabaseProvider(
    context: Context,
    name: String,
) : SQLiteOpenHelper(context.applicationContext, name, null, 1),
    DatabaseProvider {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) = Unit

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) = Unit

    override fun onDowngrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) = Unit
}

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Singleton
    @Provides
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): MusicDatabase = InternalDatabase.newInstance(context)

    @Singleton
    @Provides
    fun provideDatabaseProvider(
        @ApplicationContext context: Context,
    ): DatabaseProvider = StandaloneDatabaseProvider(context).apply { setWriteAheadLoggingEnabled(true) }

    @Singleton
    @Provides
    @PlayerCache
    fun providePlayerCache(
        @ApplicationContext context: Context,
        databaseProvider: DatabaseProvider,
    ): Cache =
        LazyCache {
            val directory = StorageLocationRepository.cacheDirectory(context, StorageFolderKind.SONG_CACHE)
            SimpleCache(
                directory,
                mediaCacheEvictor(directory, context.dataStore.get(MaxSongCacheSizeKey, CacheBudget.defaultSongCacheMb)),
                databaseProvider,
            )
        }

    @Singleton
    @Provides
    @DownloadCache
    fun provideDownloadCache(
        @ApplicationContext context: Context,
        databaseProvider: DatabaseProvider,
    ): Cache =
        LazyCache {
            SimpleCache(
                StorageLocationRepository.cacheDirectory(context, StorageFolderKind.DOWNLOADS),
                NoOpCacheEvictor(),
                databaseProvider,
            )
        }

    @Singleton
    @Provides
    @VideoCache
    fun provideVideoCache(
        @ApplicationContext context: Context,
    ): Cache =
        LazyCache {
            val directory = StorageLocationRepository.cacheDirectory(context, StorageFolderKind.VIDEO_CACHE)
            SimpleCache(
                directory,
                mediaCacheEvictor(directory, context.dataStore.get(MaxVideoCacheSizeKey, CacheBudget.defaultVideoCacheMb)),
                MediaCacheDatabaseProvider(context, VIDEO_CACHE_DATABASE_NAME),
            )
        }

    @Singleton
    @Provides
    fun provideListenTogetherClient(
        @ApplicationContext context: Context,
    ): ListenTogetherClient = ListenTogetherClient(context)
}

private fun mediaCacheEvictor(
    directory: File,
    sizeMb: Int,
): CacheEvictor {
    val configuredBytes = CacheBudget.configuredBytes(sizeMb)
    if (TvPerformance.isTelevision) {
        return SafeLruCacheEvictor(configuredBytes) { cacheBytes ->
            CacheBudget.mediaLimitBytes(directory, configuredBytes, cacheBytes)
        }
    }
    return if (sizeMb < 0) NoOpCacheEvictor() else SafeLruCacheEvictor(configuredBytes)
}
