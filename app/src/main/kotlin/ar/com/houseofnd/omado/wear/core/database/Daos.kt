package ar.com.houseofnd.omado.wear.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

private const val TASK_COLUMNS =
    "id, list_id, title, due_at, due_has_time, snoozed_until, is_completed, importance, hlc, pending_local_ts_ms"

private const val EVENT_COLUMNS =
    "id, title, start_at, end_at, is_all_day, calendar_color, is_read_only"

private const val LIST_COLUMNS =
    "id, display_name, pending_count"

private const val HUB_STATUS_COLUMNS =
    "singleton_id, mesh_paired, online_peers, last_sync_at_utc, hub_device_name, " +
        "weather_available, weather_temp_c, weather_max_c, weather_min_c, weather_condition_code, " +
        "day_iso, overdue_count, last_snapshot_generated_at_utc, has_initial_snapshot"

private const val MUTATION_COLUMNS =
    "request_id, cmd_path, task_id, payload_json, client_ts_ms, state, retry_count"

@Dao
interface CachedTaskDao {
    @Query("SELECT $TASK_COLUMNS FROM cached_tasks WHERE is_completed = 0 ORDER BY COALESCE(snoozed_until, due_at, '9999') ASC, title ASC")
    fun observePendingTasks(): Flow<List<CachedTaskEntity>>

    @Query("SELECT $TASK_COLUMNS FROM cached_tasks WHERE list_id = :listId ORDER BY is_completed ASC, COALESCE(snoozed_until, due_at, '9999') ASC, title ASC")
    fun observeTasksByList(listId: String): Flow<List<CachedTaskEntity>>

    @Query("SELECT $TASK_COLUMNS FROM cached_tasks WHERE is_completed = 1 ORDER BY hlc DESC, title ASC")
    fun observeCompletedTasks(): Flow<List<CachedTaskEntity>>

    @Query("SELECT $TASK_COLUMNS FROM cached_tasks WHERE id = :taskId LIMIT 1")
    fun observeTaskById(taskId: String): Flow<CachedTaskEntity?>

    @Query("SELECT $TASK_COLUMNS FROM cached_tasks WHERE id = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: String): CachedTaskEntity?

    @Query("SELECT $TASK_COLUMNS FROM cached_tasks")
    suspend fun getAllTasks(): List<CachedTaskEntity>

    @Upsert
    suspend fun upsertTask(task: CachedTaskEntity)

    @Upsert
    suspend fun upsertTasks(tasks: List<CachedTaskEntity>)

    @Query("DELETE FROM cached_tasks WHERE id = :taskId")
    suspend fun deleteTaskById(taskId: String)
}

@Dao
interface CachedCalendarEventDao {
    @Query("SELECT $EVENT_COLUMNS FROM cached_calendar_events ORDER BY start_at ASC, title ASC")
    fun observeEvents(): Flow<List<CachedCalendarEventEntity>>

    @Upsert
    suspend fun upsertEvents(events: List<CachedCalendarEventEntity>)

    @Query("DELETE FROM cached_calendar_events")
    suspend fun deleteAllEvents()
}

@Dao
interface CachedListDao {
    @Query("SELECT $LIST_COLUMNS FROM cached_lists ORDER BY display_name ASC")
    fun observeLists(): Flow<List<CachedListEntity>>

    @Query("SELECT $LIST_COLUMNS FROM cached_lists")
    suspend fun getAllLists(): List<CachedListEntity>

    @Upsert
    suspend fun upsertLists(lists: List<CachedListEntity>)

    @Query("DELETE FROM cached_lists WHERE id = :listId")
    suspend fun deleteListById(listId: String)
}

@Dao
interface CachedHubStatusDao {
    @Query("SELECT $HUB_STATUS_COLUMNS FROM cached_hub_status WHERE singleton_id = ${CachedHubStatusEntity.SINGLETON_ID} LIMIT 1")
    fun observeStatus(): Flow<CachedHubStatusEntity?>

    @Query("SELECT $HUB_STATUS_COLUMNS FROM cached_hub_status WHERE singleton_id = ${CachedHubStatusEntity.SINGLETON_ID} LIMIT 1")
    suspend fun getStatus(): CachedHubStatusEntity?

    @Upsert
    suspend fun upsertStatus(status: CachedHubStatusEntity)
}

@Dao
interface PendingMutationDao {
    @Query("SELECT COUNT(request_id) FROM pending_mutations")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT $MUTATION_COLUMNS FROM pending_mutations WHERE state = '${PendingMutationEntity.STATE_QUEUED}' ORDER BY client_ts_ms ASC")
    suspend fun getQueuedMutations(): List<PendingMutationEntity>

    @Query("SELECT DISTINCT task_id FROM pending_mutations WHERE task_id IS NOT NULL")
    suspend fun getActiveTaskIds(): List<String>

    @Query("SELECT COUNT(request_id) FROM pending_mutations WHERE task_id = :taskId")
    suspend fun countForTask(taskId: String): Int

    @Query("SELECT $MUTATION_COLUMNS FROM pending_mutations WHERE request_id = :requestId LIMIT 1")
    suspend fun getByRequestId(requestId: String): PendingMutationEntity?

    @Upsert
    suspend fun upsertMutation(mutation: PendingMutationEntity)

    @Query("UPDATE pending_mutations SET state = :state WHERE request_id = :requestId")
    suspend fun updateState(requestId: String, state: String)

    @Query("UPDATE pending_mutations SET state = '${PendingMutationEntity.STATE_QUEUED}', retry_count = retry_count + 1 WHERE request_id = :requestId")
    suspend fun markFailedForRetry(requestId: String)

    @Query("DELETE FROM pending_mutations WHERE request_id = :requestId")
    suspend fun deleteByRequestId(requestId: String)

    @Query("DELETE FROM pending_mutations WHERE task_id = :taskId AND cmd_path = :cmdPath AND state = '${PendingMutationEntity.STATE_QUEUED}'")
    suspend fun deleteQueuedByTaskAndPath(taskId: String, cmdPath: String)
}
