package ar.com.houseofnd.omado.wear.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "cached_tasks",
    indices = [
        Index(value = ["list_id"]),
        Index(value = ["due_at"]),
        Index(value = ["is_completed", "due_at"]),
    ],
)
data class CachedTaskEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "list_id")
    val listId: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "due_at")
    val dueAt: String?,
    @ColumnInfo(name = "due_has_time")
    val dueHasTime: Boolean,
    @ColumnInfo(name = "snoozed_until")
    val snoozedUntil: String?,
    @ColumnInfo(name = "is_completed")
    val isCompleted: Boolean,
    @ColumnInfo(name = "importance")
    val importance: String,
    @ColumnInfo(name = "hlc")
    val hlc: String,
    @ColumnInfo(name = "pending_local_ts_ms")
    val pendingLocalTsMs: Long? = null,
)

@Entity(
    tableName = "cached_calendar_events",
    indices = [
        Index(value = ["start_at"]),
    ],
)
data class CachedCalendarEventEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "start_at")
    val startAt: String,
    @ColumnInfo(name = "end_at")
    val endAt: String,
    @ColumnInfo(name = "is_all_day")
    val isAllDay: Boolean,
    @ColumnInfo(name = "calendar_color")
    val calendarColor: String,
    @ColumnInfo(name = "is_read_only")
    val isReadOnly: Boolean,
)

@Entity(tableName = "cached_lists")
data class CachedListEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "pending_count")
    val pendingCount: Int,
)

@Entity(tableName = "cached_hub_status")
data class CachedHubStatusEntity(
    @PrimaryKey
    @ColumnInfo(name = "singleton_id")
    val singletonId: Int = SINGLETON_ID,
    @ColumnInfo(name = "mesh_paired")
    val meshPaired: Boolean = false,
    @ColumnInfo(name = "online_peers")
    val onlinePeers: Int = 0,
    @ColumnInfo(name = "last_sync_at_utc")
    val lastSyncAtUtc: String? = null,
    @ColumnInfo(name = "hub_device_name")
    val hubDeviceName: String? = null,
    @ColumnInfo(name = "weather_available")
    val weatherAvailable: Boolean = false,
    @ColumnInfo(name = "weather_temp_c")
    val weatherTempC: Int? = null,
    @ColumnInfo(name = "weather_max_c")
    val weatherMaxC: Int? = null,
    @ColumnInfo(name = "weather_min_c")
    val weatherMinC: Int? = null,
    @ColumnInfo(name = "weather_condition_code")
    val weatherConditionCode: String? = null,
    @ColumnInfo(name = "day_iso")
    val dayIso: String? = null,
    @ColumnInfo(name = "overdue_count")
    val overdueCount: Int = 0,
    @ColumnInfo(name = "last_snapshot_generated_at_utc")
    val lastSnapshotGeneratedAtUtc: String? = null,
    @ColumnInfo(name = "has_initial_snapshot")
    val hasInitialSnapshot: Boolean = false,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Entity(
    tableName = "pending_mutations",
    indices = [
        Index(value = ["task_id"]),
        Index(value = ["task_id", "cmd_path", "state"]),
        Index(value = ["state", "client_ts_ms"]),
    ],
)
data class PendingMutationEntity(
    @PrimaryKey
    @ColumnInfo(name = "request_id")
    val requestId: String,
    @ColumnInfo(name = "cmd_path")
    val cmdPath: String,
    @ColumnInfo(name = "task_id")
    val taskId: String?,
    @ColumnInfo(name = "payload_json")
    val payloadJson: String,
    @ColumnInfo(name = "client_ts_ms")
    val clientTsMs: Long,
    @ColumnInfo(name = "state")
    val state: String,
    @ColumnInfo(name = "retry_count")
    val retryCount: Int = 0,
) {
    companion object {
        const val STATE_QUEUED = "QUEUED"
        const val STATE_IN_FLIGHT = "IN_FLIGHT"
    }
}
