/*
 * RetrogradeApplicationModule.kt
 *
 * Copyright (C) 2017 Retrograde Project
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.omnidroid.app

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import com.omnidroid.BuildConfig
import com.omnidroid.app.mobile.feature.main.MainActivity
import com.omnidroid.app.mobile.feature.settings.SettingsManager
import com.omnidroid.app.shared.GameInteractor
import com.omnidroid.app.shared.game.GameLauncher
import com.omnidroid.app.shared.game.GameProcessLock
import com.omnidroid.app.shared.input.InputDeviceManager
import com.omnidroid.app.shared.library.LibraryIndexScheduler
import com.omnidroid.app.shared.main.GameLaunchTaskHandler
import com.omnidroid.app.shared.ra.RetroAchievementsCoordinator
import com.omnidroid.app.shared.rumble.RumbleManager
import com.omnidroid.app.shared.settings.ControllerConfigsManager
import com.omnidroid.app.shared.settings.SettingsInteractor
import com.omnidroid.app.tv.channel.ChannelHandler
import com.omnidroid.app.tv.shared.TVHelper
import com.omnidroid.app.update.AppUpdater
import com.omnidroid.app.update.UpdaterProvider
import com.omnidroid.ext.feature.core.CoreUpdaterImpl
import com.omnidroid.ext.feature.review.ReviewManager
import com.omnidroid.ext.feature.savesync.SaveSyncManagerImpl
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.core.CoreOverrides
import com.omnidroid.lib.core.CoreUpdater
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.core.CoresSelection
import com.omnidroid.lib.core.GameRomHeaderReader
import com.omnidroid.lib.core.MetadataSliceInstaller
import com.omnidroid.lib.core.SliceInstallListener
import com.omnidroid.lib.game.GameLoader
import com.omnidroid.lib.graphics.VulkanDetector
import com.omnidroid.lib.library.OmnidroidLibrary
import com.omnidroid.lib.library.SliceStampStore
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.dao.GameSearchDao
import com.omnidroid.lib.library.db.dao.Migrations
import com.omnidroid.lib.library.metadata.GameMetadataProvider
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.ra.HardcorePolicy
import com.omnidroid.lib.ra.RaCredentialStore
import com.omnidroid.lib.ra.RaModuleManager
import com.omnidroid.lib.ra.RaModuleStore
import com.omnidroid.lib.ra.RetroAchievementsEngine
import com.omnidroid.ra.NativeRetroAchievementsEngine
import com.omnidroid.lib.saves.CustomSaveStorage
import com.omnidroid.lib.saves.SavesCoherencyEngine
import com.omnidroid.lib.saves.SavesManager
import com.omnidroid.lib.saves.StatesManager
import com.omnidroid.lib.saves.StatesPreviewManager
import com.omnidroid.lib.savesync.GameCloudSyncPreferences
import com.omnidroid.lib.savesync.SaveSyncManager
import com.omnidroid.lib.storage.DirectoriesManager
import com.omnidroid.lib.storage.StorageProvider
import com.omnidroid.lib.storage.StorageProviderRegistry
import com.omnidroid.lib.storage.local.LocalStorageProvider
import com.omnidroid.lib.storage.local.StorageAccessFrameworkProvider
import com.omnidroid.metadata.libretrodb.LibretroDBMetadataProvider
import com.omnidroid.metadata.libretrodb.MetadataSliceInstallerImpl
import com.omnidroid.metadata.libretrodb.db.LibretroDBManager
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.components.ActivityComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.android.scopes.ActivityScoped
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class OmnidroidApplicationBindsModule {
    @dagger.Binds
    abstract fun saveSyncManager(saveSyncManagerImpl: SaveSyncManagerImpl): SaveSyncManager
}

@Module
@InstallIn(ActivityComponent::class)
object OmnidroidActivityModule {
    @Provides
    @ActivityScoped
    fun settingsInteractor(
        activity: Activity,
        directoriesManager: DirectoriesManager,
        customSaveStorage: CustomSaveStorage,
    ) = SettingsInteractor(activity, directoriesManager, customSaveStorage)

    @Provides
    @ActivityScoped
    fun gameInteractor(
        activity: Activity,
        retrogradeDb: RetrogradeDatabase,
        gameLauncher: GameLauncher,
        saveSyncManager: SaveSyncManager,
    ): GameInteractor {
        val mainActivity = activity as MainActivity
        return GameInteractor(
            mainActivity,
            retrogradeDb,
            TVHelper.isTV(activity),
            gameLauncher,
            saveSyncManager,
            mainActivity::requestNotificationPermission,
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
object OmnidroidApplicationModule {
    /** Per-game answers that are cheap to lose: they are worked out again from the ROM. */
    private const val CORE_OVERRIDES_PREFERENCES = "core_overrides"

    @Provides
    @Singleton
    fun libretroDBManager(
        @ApplicationContext context: Context,
    ) = LibretroDBManager(context)

    @Provides
    @Singleton
    fun retrogradeDb(
        @ApplicationContext context: Context,
    ) = Room
        .databaseBuilder(context, RetrogradeDatabase::class.java, RetrogradeDatabase.DB_NAME)
        // Games record sessions from the :game process; refresh the library's live queries.
        .enableMultiInstanceInvalidation()
        .addCallback(GameSearchDao.CALLBACK)
        .addMigrations(
            GameSearchDao.MIGRATION,
            Migrations.VERSION_8_9,
            Migrations.VERSION_9_10,
            Migrations.VERSION_10_11,
            Migrations.VERSION_11_12,
            Migrations.VERSION_12_13,
            Migrations.VERSION_13_14,
            Migrations.VERSION_14_15,
            Migrations.VERSION_15_16,
            Migrations.VERSION_16_17,
            Migrations.VERSION_17_18,
            Migrations.VERSION_18_19,
            Migrations.VERSION_19_20,
            Migrations.VERSION_20_21,
            Migrations.VERSION_21_22,
            Migrations.VERSION_22_23,
        ).fallbackToDestructiveMigration()
        .build()

    @Provides
    @Singleton
    fun gameMetadataProvider(libretroDBManager: LibretroDBManager): GameMetadataProvider =
        LibretroDBMetadataProvider(libretroDBManager)

    @Provides
    @Singleton
    fun safDirectorySkipCache(
        db: RetrogradeDatabase,
        @ApplicationContext context: Context,
    ) = com.omnidroid.lib.library.scan.SafDirectorySkipCache(
        db.scanDirectoryDao(),
        SharedPreferencesHelper.getSharedPreferences(context),
    )

    @Provides
    @Singleton
    @IntoSet
    fun localSAFStorageProvider(
        @ApplicationContext context: Context,
        skipCache: com.omnidroid.lib.library.scan.SafDirectorySkipCache,
    ): StorageProvider = StorageAccessFrameworkProvider(context, skipCache)

    @Provides
    @Singleton
    @IntoSet
    fun localGameStorageProvider(
        @ApplicationContext context: Context,
        directoriesManager: DirectoriesManager,
    ): StorageProvider = LocalStorageProvider(context, directoriesManager)

    @Provides
    @Singleton
    fun gameStorageProviderRegistry(
        @ApplicationContext context: Context,
        providers: Set<@JvmSuppressWildcards StorageProvider>,
    ) = StorageProviderRegistry(context, providers)

    @Provides
    @Singleton
    fun omnidroidLibrary(
        db: RetrogradeDatabase,
        storageProviderRegistry: Lazy<StorageProviderRegistry>,
        gameMetadataProvider: Lazy<GameMetadataProvider>,
        biosManager: BiosManager,
        directoriesManager: DirectoriesManager,
        @ApplicationContext context: Context,
    ) = OmnidroidLibrary(
        db,
        storageProviderRegistry,
        gameMetadataProvider,
        biosManager,
        SliceStampStore(SharedPreferencesHelper.getLegacySharedPreferences(context)),
        directoriesManager,
    )

    @Provides
    @Singleton
    fun okHttpClient(): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(1, TimeUnit.MINUTES)
            .readTimeout(1, TimeUnit.MINUTES)
            .build()

    @Provides
    @Singleton
    fun retrofit(okHttpClient: OkHttpClient): Retrofit =
        Retrofit
            .Builder()
            .client(okHttpClient)
            .baseUrl("https://example.com/")
            .build()

    @Provides
    @Singleton
    fun directoriesManager(
        @ApplicationContext context: Context,
    ) = DirectoriesManager(context)

    @Provides
    @Singleton
    fun customSaveStorage(
        @ApplicationContext context: Context,
        directoriesManager: DirectoriesManager,
        retrogradeDatabase: RetrogradeDatabase,
    ) = CustomSaveStorage(context, directoriesManager, retrogradeDatabase.gameDao())

    @Provides
    @Singleton
    fun statesManager(
        directoriesManager: DirectoriesManager,
        customSaveStorage: CustomSaveStorage,
    ) = StatesManager(directoriesManager, customSaveStorage)

    @Provides
    @Singleton
    fun savesManager(
        directoriesManager: DirectoriesManager,
        customSaveStorage: CustomSaveStorage,
    ) = SavesManager(directoriesManager, customSaveStorage)

    @Provides
    @Singleton
    fun statesPreviewManager(
        directoriesManager: DirectoriesManager,
        customSaveStorage: CustomSaveStorage,
    ) = StatesPreviewManager(directoriesManager, customSaveStorage)

    @Provides
    @Singleton
    fun sliceInstaller(
        @ApplicationContext context: Context,
        dbManager: LibretroDBManager,
        okHttpClient: OkHttpClient,
    ): MetadataSliceInstaller =
        MetadataSliceInstallerImpl(
            database = dbManager.dbInstance,
            http = okHttpClient,
            listener =
                SliceInstallListener {
                    LibraryIndexScheduler.scheduleLibrarySync(context)
                },
        )

    @Provides
    @Singleton
    fun coreManager(
        directoriesManager: DirectoriesManager,
        retrofit: Retrofit,
        sliceInstaller: MetadataSliceInstaller,
    ): CoreUpdater = CoreUpdaterImpl(directoriesManager, retrofit, sliceInstaller)

    @Provides
    @Singleton
    fun appUpdater(
        @ApplicationContext context: Context,
        okHttpClient: OkHttpClient,
    ): AppUpdater = UpdaterProvider.create(context, okHttpClient)

    @Provides
    @Singleton
    fun coreVariablesManager(
        @ApplicationContext context: Context,
        sharedPreferences: Lazy<SharedPreferences>,
    ) = CoreVariablesManager(sharedPreferences, VulkanDetector.isVulkan11Supported(context))

    @Provides
    @Singleton
    fun gameLoader(
        omnidroidLibrary: OmnidroidLibrary,
        statesManager: StatesManager,
        savesManager: SavesManager,
        coreVariablesManager: CoreVariablesManager,
        retrogradeDatabase: RetrogradeDatabase,
        savesCoherencyEngine: SavesCoherencyEngine,
        directoriesManager: DirectoriesManager,
        biosManager: BiosManager,
        coreUpdater: CoreUpdater,
        retrofit: Retrofit,
        sharedPreferences: SharedPreferences,
    ) = GameLoader(
        omnidroidLibrary,
        statesManager,
        savesManager,
        coreVariablesManager,
        retrogradeDatabase,
        savesCoherencyEngine,
        directoriesManager,
        biosManager,
        coreUpdater,
        retrofit.create(CoreUpdater.CoreManagerApi::class.java),
        sharedPreferences,
    )

    @Provides
    @Singleton
    fun inputDeviceManager(
        @ApplicationContext context: Context,
        sharedPreferences: Lazy<SharedPreferences>,
    ) = InputDeviceManager(context, sharedPreferences)

    @Provides
    @Singleton
    fun biosManager(directoriesManager: DirectoriesManager) = BiosManager(directoriesManager)

    @Provides
    @Singleton
    fun coresSelection(sharedPreferences: Lazy<SharedPreferences>) = CoresSelection(sharedPreferences)

    @Provides
    @Singleton
    fun gameRomHeaderReader(storageProviderRegistry: Lazy<StorageProviderRegistry>) =
        GameRomHeaderReader(storageProviderRegistry)

    @Provides
    @Singleton
    fun coreOverrides(
        @ApplicationContext context: Context,
        gameRomHeaderReader: GameRomHeaderReader,
    ) = CoreOverrides(
        { context.getSharedPreferences(CORE_OVERRIDES_PREFERENCES, Context.MODE_PRIVATE) },
        { game -> gameRomHeaderReader.read(game, CoreOverrides.HEADER_LENGTH) },
    )

    @Provides
    @Singleton
    fun savesCoherencyEngine(
        savesManager: SavesManager,
        statesManager: StatesManager,
    ) = SavesCoherencyEngine(savesManager, statesManager)

    @Provides
    @Singleton
    fun saveSyncManagerImpl(
        @ApplicationContext context: Context,
        directoriesManager: DirectoriesManager,
    ) = SaveSyncManagerImpl(context, directoriesManager)

    @Provides
    @Singleton
    fun postGameHandler(retrogradeDatabase: RetrogradeDatabase) =
        GameLaunchTaskHandler(ReviewManager(), retrogradeDatabase)

    @Provides
    @Singleton
    fun channelHandler(
        @ApplicationContext context: Context,
        retrogradeDatabase: RetrogradeDatabase,
        retrofit: Retrofit,
    ) = ChannelHandler(context, retrogradeDatabase, retrofit)

    @Provides
    @Singleton
    fun retroControllerManager(sharedPreferences: Lazy<SharedPreferences>) = ControllerConfigsManager(sharedPreferences)

    @Provides
    @Singleton
    fun settingsManager(
        @ApplicationContext context: Context,
        sharedPreferences: Lazy<SharedPreferences>,
    ) = SettingsManager(context, sharedPreferences)

    @Provides
    @Singleton
    fun sharedPreferences(
        @ApplicationContext context: Context,
    ) = SharedPreferencesHelper.getSharedPreferences(context)

    @Provides
    @Singleton
    fun gameCloudSyncPreferences(
        @ApplicationContext context: Context,
    ) = GameCloudSyncPreferences(context)

    @Provides
    @Singleton
    fun displayClient(
        @ApplicationContext context: Context,
    ) = (context.applicationContext as OmnidroidApplication).displays

    @Provides
    @Singleton
    fun gameLauncher(
        coresSelection: CoresSelection,
        gameLaunchTaskHandler: GameLaunchTaskHandler,
        saveSyncManager: SaveSyncManager,
        settingsManager: SettingsManager,
        gameCloudSyncPreferences: GameCloudSyncPreferences,
        inputDeviceManager: InputDeviceManager,
        coreOverrides: CoreOverrides,
    ) = GameLauncher(
        coresSelection,
        gameLaunchTaskHandler,
        saveSyncManager,
        settingsManager,
        gameCloudSyncPreferences,
        inputDeviceManager,
        coreOverrides,
    )

    @Provides
    @Singleton
    fun rumbleManager(
        @ApplicationContext context: Context,
        settingsManager: SettingsManager,
        inputDeviceManager: InputDeviceManager,
    ) = RumbleManager(context, settingsManager, inputDeviceManager)

    @Provides
    @Singleton
    fun raModuleStore(
        @ApplicationContext context: Context,
        sharedPreferences: SharedPreferences,
    ) = RaModuleStore(context, sharedPreferences)

    @Provides
    @Singleton
    fun raModuleManager(
        @ApplicationContext context: Context,
        store: RaModuleStore,
        okHttpClient: OkHttpClient,
    ) = RaModuleManager(
        store = store,
        okHttpClient = okHttpClient,
        allowRemoteBinaryDownload = BuildConfig.GITHUB_UPDATES,
        canCleanupOldFiles = { !GameProcessLock.isHeldByAnotherProcess(context) },
    )

    @Provides
    @Singleton
    fun raCredentialStore(sharedPreferences: SharedPreferences) = RaCredentialStore(sharedPreferences)

    @Provides
    @Singleton
    fun retroAchievementsEngine(okHttpClient: OkHttpClient): RetroAchievementsEngine =
        NativeRetroAchievementsEngine(okHttpClient)

    @Provides
    @Singleton
    fun hardcorePolicy(engine: RetroAchievementsEngine) = HardcorePolicy(engine)

    @Provides
    @Singleton
    fun retroAchievementsCoordinator(
        @ApplicationContext context: Context,
        moduleManager: RaModuleManager,
        credentialStore: RaCredentialStore,
        engine: RetroAchievementsEngine,
        hardcorePolicy: HardcorePolicy,
        settingsManager: SettingsManager,
        retrogradeDatabase: RetrogradeDatabase,
        sharedPreferences: SharedPreferences,
    ) = RetroAchievementsCoordinator(
        context = context,
        moduleManager = moduleManager,
        credentialStore = credentialStore,
        engine = engine,
        hardcorePolicy = hardcorePolicy,
        settingsManager = settingsManager,
        database = retrogradeDatabase,
        sharedPreferences = sharedPreferences,
    )
}
