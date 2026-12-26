package ar.com.houseofnd.omado.wear.core.sync

import ar.com.houseofnd.omado.wear.core.database.CachedCalendarEventEntity
import ar.com.houseofnd.omado.wear.core.database.CachedHubStatusEntity
import ar.com.houseofnd.omado.wear.core.database.CachedListEntity
import ar.com.houseofnd.omado.wear.core.database.CachedTaskEntity
import ar.com.houseofnd.omado.wear.core.database.PendingMutationEntity
import ar.com.houseofnd.omado.wear.core.datalayer.CalendarEventSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.CreateTaskCommand
import ar.com.houseofnd.omado.wear.core.datalayer.GzipPayloadCodec
import ar.com.houseofnd.omado.wear.core.datalayer.ListsSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.MeshHubStatusSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.MutationAck
import ar.com.houseofnd.omado.wear.core.datalayer.SnoozeTaskCommand
import ar.com.houseofnd.omado.wear.core.datalayer.TaskSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.TodayTimelineSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.ToggleTaskCommand
import ar.com.houseofnd.omado.wear.core.datalayer.WearContractPaths
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

interface WearLocalStore {
    fun observePendingTasks(): Flow<List<CachedTaskEntity>>
    fun observeTasksByList(listId: String): Flow<List<CachedTaskEntity>>
    fun observeCompletedTasks(): Flow<List<CachedTaskEntity>>
    fun observeTaskById(taskId: String): Flow<CachedTaskEntity?>
    fun observeCalendarEvents(): Flow<List<CachedCalendarEventEntity>>
    fun observeLists(): Flow<List<CachedListEntity>>
    fun observeHubStatus(): Flow<CachedHubStatusEntity?>
    fun observePendingMutationCount(): Flow<Int>

    suspend fun <T> runInTransaction(block: suspend () -> T): T

    suspend fun getTaskById(taskId: String): CachedTaskEntity?
    suspend fun getAllTasks(): List<CachedTaskEntity>
    suspend fun upsertTask(task: CachedTaskEntity)
    suspend fun upsertTasks(tasks: List<CachedTaskEntity>)
    suspend fun deleteTaskById(taskId: String)

    suspend fun replaceCalendarEvents(events: List<CachedCalendarEventEntity>)

    suspend fun getAllLists(): List<CachedListEntity>
    suspend fun upsertLists(lists: List<CachedListEntity>)
    suspend fun deleteListById(listId: String)

    suspend fun getHubStatus(): CachedHubStatusEntity?
    suspend fun upsertHubStatus(status: CachedHubStatusEntity)

    suspend fun getQueuedMutations(): List<PendingMutationEntity>
    suspend fun getActiveMutationTaskIds(): Set<String>
    suspend fun countMutationsForTask(taskId: String): Int
    suspend fun getMutationByRequestId(requestId: String): PendingMutationEntity?
    suspend fun upsertMutation(mutation: PendingMutationEntity)
    suspend fun updateMutationState(requestId: String, state: String)
    suspend fun markMutationFailedForRetry(requestId: String)
    suspend fun deleteMutationByRequestId(requestId: String)
    suspend fun deleteQueuedMutationsByTaskAndPath(taskId: String, cmdPath: String)
}

@Singleton
class WearTasksRepository(
    private val store: WearLocalStore,
    private val clockMs: () -> Long,
    private val idGenerator: () -> String,
) {
    @Inject
    constructor(store: WearLocalStore) : this(
        store = store,
        clockMs = System::currentTimeMillis,
        idGenerator = { UUID.randomUUID().toString() },
    )

    fun observePendingTasks(): Flow<List<CachedTaskEntity>> = store.observePendingTasks()

    fun observeTasksByList(listId: String): Flow<List<CachedTaskEntity>> =
        store.observeTasksByList(listId)

    fun observeCompletedTasks(): Flow<List<CachedTaskEntity>> = store.observeCompletedTasks()

    fun observeTaskById(taskId: String): Flow<CachedTaskEntity?> = store.observeTaskById(taskId)

    fun observeCalendarEvents(): Flow<List<CachedCalendarEventEntity>> =
        store.observeCalendarEvents()

    fun observeLists(): Flow<List<CachedListEntity>> = store.observeLists()

    fun observeHubStatus(): Flow<CachedHubStatusEntity?> = store.observeHubStatus()

    fun observePendingMutationCount(): Flow<Int> = store.observePendingMutationCount()

    suspend fun getQueuedMutations(): List<PendingMutationEntity> = store.getQueuedMutations()

    suspend fun toggleTask(taskId: String, isCompleted: Boolean): PendingMutationEntity? {
        return store.runInTransaction {
            val current = store.getTaskById(taskId) ?: return@runInTransaction null
            val nowMs = clockMs()
            val updated = current.copy(
                isCompleted = isCompleted,
                // Contract invariant: completing a task clears snoozed_until.
                snoozedUntil = if (isCompleted) null else current.snoozedUntil,
                pendingLocalTsMs = nowMs,
            )
            store.upsertTask(updated)

            // Coalesce unsent queued mutations for this task.
            store.deleteQueuedMutationsByTaskAndPath(taskId, WearContractPaths.PATH_CMD_TOGGLE_TASK)
            if (isCompleted) {
                store.deleteQueuedMutationsByTaskAndPath(taskId, WearContractPaths.PATH_CMD_SNOOZE_TASK)
            }

            val requestId = idGenerator()
            val payloadJson = GzipPayloadCodec.encodeCommandJson(
                value = ToggleTaskCommand(
                    requestId = requestId,
                    taskId = taskId,
                    isCompleted = isCompleted,
                    clientTsMs = nowMs,
                ),
                serializer = ToggleTaskCommand.serializer(),
            )
            val mutation = PendingMutationEntity(
                requestId = requestId,
                cmdPath = WearContractPaths.PATH_CMD_TOGGLE_TASK,
                taskId = taskId,
                payloadJson = payloadJson,
                clientTsMs = nowMs,
                state = PendingMutationEntity.STATE_QUEUED,
            )
            store.upsertMutation(mutation)
            mutation
        }
    }

    suspend fun snoozeTask(taskId: String, snoozedUntilIso: String): PendingMutationEntity? {
        return store.runInTransaction {
            val current = store.getTaskById(taskId) ?: return@runInTransaction null
            val nowMs = clockMs()
            // Strict contract invariant: snooze modifies ONLY snoozed_until (never due_at).
            val updated = current.copy(
                snoozedUntil = snoozedUntilIso,
                pendingLocalTsMs = nowMs,
            )
            store.upsertTask(updated)

            // Coalesce rapid snooze taps while still queued.
            store.deleteQueuedMutationsByTaskAndPath(taskId, WearContractPaths.PATH_CMD_SNOOZE_TASK)

            val requestId = idGenerator()
            val payloadJson = GzipPayloadCodec.encodeCommandJson(
                value = SnoozeTaskCommand(
                    requestId = requestId,
                    taskId = taskId,
                    snoozedUntil = snoozedUntilIso,
                ),
                serializer = SnoozeTaskCommand.serializer(),
            )
            val mutation = PendingMutationEntity(
                requestId = requestId,
                cmdPath = WearContractPaths.PATH_CMD_SNOOZE_TASK,
                taskId = taskId,
                payloadJson = payloadJson,
                clientTsMs = nowMs,
                state = PendingMutationEntity.STATE_QUEUED,
            )
            store.upsertMutation(mutation)
            mutation
        }
    }

    suspend fun createTask(
        listId: String,
        title: String,
        dueAtIso: String? = null,
        dueHasTime: Boolean = false,
        offsetMinutes: List<Int> = emptyList(),
    ): PendingMutationEntity {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "Task title must not be blank" }

        return store.runInTransaction {
            val nowMs = clockMs()
            val requestId = idGenerator()
            val payloadJson = GzipPayloadCodec.encodeCommandJson(
                value = CreateTaskCommand(
                    requestId = requestId,
                    listId = listId,
                    title = trimmedTitle,
                    dueAt = dueAtIso,
                    dueHasTime = dueHasTime,
                    offsetMinutes = offsetMinutes,
                ),
                serializer = CreateTaskCommand.serializer(),
            )
            val mutation = PendingMutationEntity(
                requestId = requestId,
                cmdPath = WearContractPaths.PATH_CMD_CREATE_TASK,
                taskId = null,
                payloadJson = payloadJson,
                clientTsMs = nowMs,
                state = PendingMutationEntity.STATE_QUEUED,
            )
            store.upsertMutation(mutation)
            mutation
        }
    }

    suspend fun mergeTodayTimelineSnapshot(snapshot: TodayTimelineSnapshot) {
        val snapshotEpochMs = parseInstantEpochMs(snapshot.generatedAtUtc)

        store.runInTransaction {
            val existingTasks = store.getAllTasks().associateBy { it.id }
            val activePendingTaskIds = store.getActiveMutationTaskIds()

            val incomingTasks = mutableListOf<CachedTaskEntity>()
            val incomingEvents = mutableListOf<CachedCalendarEventEntity>()
            val incomingTaskIds = mutableSetOf<String>()

            for (item in snapshot.items) {
                when (item) {
                    is CalendarEventSnapshot -> incomingEvents += item.toEntity()
                    is TaskSnapshot -> {
                        incomingTaskIds += item.id
                        val local = existingTasks[item.id]
                        if (shouldKeepLocalOptimistic(local, activePendingTaskIds, snapshotEpochMs)) {
                            incomingTasks += local!!
                        } else {
                            incomingTasks += item.toEntity()
                        }
                    }
                }
            }

            if (incomingTasks.isNotEmpty()) {
                store.upsertTasks(incomingTasks)
            }

            if (!snapshot.truncated) {
                for (existing in existingTasks.values) {
                    val absentRemotely = existing.id !in incomingTaskIds
                    val protectedByPending = shouldKeepLocalOptimistic(
                        local = existing,
                        activePendingTaskIds = activePendingTaskIds,
                        snapshotEpochMs = snapshotEpochMs,
                    )
                    if (absentRemotely && !protectedByPending) {
                        store.deleteTaskById(existing.id)
                    }
                }
            }

            store.replaceCalendarEvents(incomingEvents)

            val currentStatus = store.getHubStatus() ?: CachedHubStatusEntity()
            store.upsertHubStatus(
                currentStatus.copy(
                    singletonId = CachedHubStatusEntity.SINGLETON_ID,
                    weatherAvailable = snapshot.weather.available,
                    weatherTempC = snapshot.weather.tempC,
                    weatherMaxC = snapshot.weather.maxC,
                    weatherMinC = snapshot.weather.minC,
                    weatherConditionCode = snapshot.weather.conditionCode,
                    dayIso = snapshot.dayIso,
                    overdueCount = snapshot.overdueCount,
                    lastSnapshotGeneratedAtUtc = snapshot.generatedAtUtc,
                    hasInitialSnapshot = true,
                )
            )
        }
    }

    suspend fun mergeListsSnapshot(snapshot: ListsSnapshot) {
        store.runInTransaction {
            val existingIds = store.getAllLists().map { it.id }.toSet()
            val incomingEntities = snapshot.lists.map { list ->
                CachedListEntity(
                    id = list.id,
                    displayName = list.displayName,
                    pendingCount = list.pendingCount,
                )
            }
            val incomingIds = incomingEntities.map { it.id }.toSet()
            if (incomingEntities.isNotEmpty()) {
                store.upsertLists(incomingEntities)
            }
            for (removedId in existingIds - incomingIds) {
                store.deleteListById(removedId)
            }
        }
    }

    suspend fun mergeMeshHubStatusSnapshot(snapshot: MeshHubStatusSnapshot) {
        store.runInTransaction {
            val currentStatus = store.getHubStatus() ?: CachedHubStatusEntity()
            store.upsertHubStatus(
                currentStatus.copy(
                    singletonId = CachedHubStatusEntity.SINGLETON_ID,
                    meshPaired = snapshot.meshPaired,
                    onlinePeers = snapshot.onlinePeers,
                    lastSyncAtUtc = snapshot.lastSyncAtUtc,
                    hubDeviceName = snapshot.hubDeviceName,
                )
            )
        }
    }

    suspend fun handleMutationAck(ack: MutationAck) {
        store.runInTransaction {
            val existingMutation = store.getMutationByRequestId(ack.requestId) ?: return@runInTransaction
            when (ack.status) {
                WearContractPaths.ACK_STATUS_OK,
                WearContractPaths.ACK_STATUS_DUPLICATE,
                WearContractPaths.ACK_STATUS_NOT_FOUND -> {
                    store.deleteMutationByRequestId(ack.requestId)
                    val taskId = existingMutation.taskId
                    if (taskId != null && store.countMutationsForTask(taskId) == 0) {
                        val localTask = store.getTaskById(taskId)
                        if (localTask != null) {
                            store.upsertTask(
                                localTask.copy(
                                    hlc = ack.hlc ?: localTask.hlc,
                                    pendingLocalTsMs = null,
                                )
                            )
                        }
                    }
                }
                WearContractPaths.ACK_STATUS_ERROR -> {
                    store.markMutationFailedForRetry(ack.requestId)
                }
            }
        }
    }

    suspend fun markMutationInFlight(requestId: String) {
        store.updateMutationState(requestId, PendingMutationEntity.STATE_IN_FLIGHT)
    }

    suspend fun markMutationFailedForRetry(requestId: String) {
        store.markMutationFailedForRetry(requestId)
    }

    private fun shouldKeepLocalOptimistic(
        local: CachedTaskEntity?,
        activePendingTaskIds: Set<String>,
        snapshotEpochMs: Long?,
    ): Boolean {
        if (local == null) return false
        val pendingTsMs = local.pendingLocalTsMs ?: return false
        if (local.id !in activePendingTaskIds) return false
        return snapshotEpochMs == null || snapshotEpochMs < pendingTsMs
    }

    private fun parseInstantEpochMs(isoUtc: String): Long? = try {
        Instant.parse(isoUtc).toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }

    private fun CalendarEventSnapshot.toEntity(): CachedCalendarEventEntity =
        CachedCalendarEventEntity(
            id = id,
            title = title,
            startAt = startAt,
            endAt = endAt,
            isAllDay = isAllDay,
            calendarColor = calendarColor,
            isReadOnly = isReadOnly,
        )

    private fun TaskSnapshot.toEntity(): CachedTaskEntity =
        CachedTaskEntity(
            id = id,
            listId = listId,
            title = title,
            dueAt = dueAt,
            dueHasTime = dueHasTime,
            snoozedUntil = snoozedUntil,
            isCompleted = isCompleted,
            importance = importance,
            hlc = hlc,
            pendingLocalTsMs = null,
        )
}
