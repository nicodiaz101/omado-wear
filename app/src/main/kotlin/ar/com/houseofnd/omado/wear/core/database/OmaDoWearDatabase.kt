package ar.com.houseofnd.omado.wear.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        CachedTaskEntity::class,
        CachedCalendarEventEntity::class,
        CachedListEntity::class,
        CachedHubStatusEntity::class,
        PendingMutationEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class OmaDoWearDatabase : RoomDatabase() {
    abstract fun cachedTaskDao(): CachedTaskDao
    abstract fun cachedCalendarEventDao(): CachedCalendarEventDao
    abstract fun cachedListDao(): CachedListDao
    abstract fun cachedHubStatusDao(): CachedHubStatusDao
    abstract fun pendingMutationDao(): PendingMutationDao

    companion object {
        const val DATABASE_NAME = "omado_wear.db"
    }
}
