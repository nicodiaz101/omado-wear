package ar.com.houseofnd.omado.wear.core.database

import android.content.Context
import androidx.room.Room
import ar.com.houseofnd.omado.wear.core.sync.WearLocalStore
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideOmaDoWearDatabase(
        @ApplicationContext context: Context,
    ): OmaDoWearDatabase = Room.databaseBuilder(
        context,
        OmaDoWearDatabase::class.java,
        OmaDoWearDatabase.DATABASE_NAME,
    ).build()

    @Provides
    fun provideCachedTaskDao(db: OmaDoWearDatabase): CachedTaskDao = db.cachedTaskDao()

    @Provides
    fun provideCachedCalendarEventDao(db: OmaDoWearDatabase): CachedCalendarEventDao =
        db.cachedCalendarEventDao()

    @Provides
    fun provideCachedListDao(db: OmaDoWearDatabase): CachedListDao = db.cachedListDao()

    @Provides
    fun provideCachedHubStatusDao(db: OmaDoWearDatabase): CachedHubStatusDao =
        db.cachedHubStatusDao()

    @Provides
    fun providePendingMutationDao(db: OmaDoWearDatabase): PendingMutationDao =
        db.pendingMutationDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StoreBindingModule {
    @Binds
    @Singleton
    abstract fun bindWearLocalStore(impl: RoomWearLocalStore): WearLocalStore
}
