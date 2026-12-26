package ar.com.houseofnd.omado.wear.core.sync

import ar.com.houseofnd.omado.wear.core.database.CachedCalendarEventEntity
import ar.com.houseofnd.omado.wear.core.database.CachedHubStatusEntity
import ar.com.houseofnd.omado.wear.core.database.CachedListEntity
import ar.com.houseofnd.omado.wear.core.database.CachedTaskEntity
import ar.com.houseofnd.omado.wear.core.database.PendingMutationEntity
import ar.com.houseofnd.omado.wear.core.datalayer.CalendarEventSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.MeshHubStatusSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.MutationAck
import ar.com.houseofnd.omado.wear.core.datalayer.SnoozeTaskCommand
import ar.com.houseofnd.omado.wear.core.datalayer.TaskSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.TodayTimelineSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.WeatherSnapshot
import ar.com.houseofnd.omado.wear.core.datalayer.WearContractJson
import ar.com.houseofnd.omado.wear.core.datalayer.WearContractPaths
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WearTasksRepositoryTest {

    @Test
    fun snoozeTask_preservesDueAtAndCoalescesQueuedMutations() = runBlocking {
        var nowMs = 1_797_860_520_000L
        var seq = 0
        val store = FakeWearLocalStore()
        val repo = WearTasksRepository(
            store = store,
            clockMs = { nowMs },
            idGenerator = { "req-${++seq}" },
        )

        store.upsertTask(
            CachedTaskEntity(
                id = "task-1",
                listId = "list-1",
                title = "Entregar arquitectura Android v3",
                dueAt = "2026-12-21T21:00:00.000Z",
                dueHasTime = true,
                snoozedUntil = null,
                isCompleted = false,
                importance = "high",
                hlc = "hlc-1",
            )
        )

        repo.snoozeTask("task-1", "2026-12-21T21:15:00.000Z")
        nowMs += 1_000L
        val second = repo.snoozeTask("task-1", "2026-12-21T21:35:00.000Z")

        val savedTask = store.getTaskById("task-1")
        assertNotNull(savedTask)
        assertEquals("2026-12-21T21:00:00.000Z", savedTask!!.dueAt)
        assertTrue(savedTask.dueHasTime)
        assertEquals("2026-12-21T21:35:00.000Z", savedTask.snoozedUntil)
        assertEquals(nowMs, savedTask.pendingLocalTsMs)

        val queued = repo.getQueuedMutations()
        assertEquals(1, queued.size)
        assertEquals(second!!.requestId, queued[0].requestId)
        val cmd = WearContractJson.decodeFromString(SnoozeTaskCommand.serializer(), queued[0].payloadJson)
        assertEquals("2026-12-21T21:35:00.000Z", cmd.snoozedUntil)
    }

    @Test
    fun toggleTaskCompleted_clearsSnoozeAndDropsQueuedSnoozeMutation() = runBlocking {
        var nowMs = 1_797_860_520_000L
        var seq = 0
        val store = FakeWearLocalStore()
        val repo = WearTasksRepository(
            store = store,
            clockMs = { nowMs },
            idGenerator = { "req-${++seq}" },
        )

        store.upsertTask(
            CachedTaskEntity(
                id = "task-1",
                listId = "list-1",
                title = "Revisar PR",
                dueAt = "2026-12-21T21:00:00.000Z",
                dueHasTime = true,
                snoozedUntil = "2026-12-21T21:20:00.000Z",
                isCompleted = false,
                importance = "normal",
                hlc = "hlc-1",
            )
        )

        repo.snoozeTask("task-1", "2026-12-21T21:35:00.000Z")
        nowMs += 500L
        repo.toggleTask("task-1", isCompleted = true)

        val savedTask = store.getTaskById("task-1")!!
        assertTrue(savedTask.isCompleted)
        assertNull(savedTask.snoozedUntil)

        val queued = repo.getQueuedMutations()
        assertEquals(1, queued.size)
        assertEquals(WearContractPaths.PATH_CMD_TOGGLE_TASK, queued[0].cmdPath)
    }

    @Test
    fun mergeTodayTimelineSnapshot_keepsLocalOptimisticStateAgainstOlderSnapshot() = runBlocking {
        val localMutationTsMs = java.time.Instant.parse("2026-12-21T13:45:00.000Z").toEpochMilli()
        val store = FakeWearLocalStore()
        val repo = WearTasksRepository(
            store = store,
            clockMs = { localMutationTsMs },
            idGenerator = { "req-1" },
        )

        store.upsertTask(
            CachedTaskEntity(
                id = "task-1",
                listId = "list-1",
                title = "Entregar arquitectura",
                dueAt = "2026-12-21T21:00:00.000Z",
                dueHasTime = true,
                snoozedUntil = null,
                isCompleted = false,
                importance = "high",
                hlc = "hlc-1",
            )
        )
        repo.toggleTask("task-1", isCompleted = true)

        val staleSnapshot = TodayTimelineSnapshot(
            contractVersion = 1,
            generatedAtUtc = "2026-12-21T13:42:00.000Z",
            dayIso = "2026-12-21",
            weather = WeatherSnapshot(available = true, tempC = 22),
            overdueCount = 1,
            truncated = false,
            items = listOf(
                TaskSnapshot(
                    id = "task-1",
                    listId = "list-1",
                    title = "Entregar arquitectura",
                    dueAt = "2026-12-21T21:00:00.000Z",
                    dueHasTime = true,
                    isCompleted = false,
                    importance = "high",
                    hlc = "hlc-1",
                ),
                CalendarEventSnapshot(
                    id = "evt-1",
                    title = "Daily Standup",
                    startAt = "2026-12-21T12:30:00.000Z",
                    endAt = "2026-12-21T13:00:00.000Z",
                ),
            ),
        )

        repo.mergeTodayTimelineSnapshot(staleSnapshot)

        val taskAfterStale = store.getTaskById("task-1")!!
        assertTrue(taskAfterStale.isCompleted)
        assertEquals(localMutationTsMs, taskAfterStale.pendingLocalTsMs)
        assertTrue(store.getHubStatus()!!.hasInitialSnapshot)
    }

    @Test
    fun handleMutationAck_okClearsPendingAndUpdatesHlc_errorRequeues() = runBlocking {
        var seq = 0
        val store = FakeWearLocalStore()
        val repo = WearTasksRepository(
            store = store,
            clockMs = { 10_000L },
            idGenerator = { "req-${++seq}" },
        )
        store.upsertTask(
            CachedTaskEntity(
                id = "task-1",
                listId = "list-1",
                title = "Task",
                dueAt = "2026-12-21T21:00:00.000Z",
                dueHasTime = true,
                snoozedUntil = null,
                isCompleted = false,
                importance = "normal",
                hlc = "hlc-1",
            )
        )

        val mutation = repo.toggleTask("task-1", isCompleted = true)!!
        repo.markMutationInFlight(mutation.requestId)
        repo.handleMutationAck(
            MutationAck(requestId = mutation.requestId, status = WearContractPaths.ACK_STATUS_ERROR, errorCode = "io")
        )

        val retried = store.getMutationByRequestId(mutation.requestId)!!
        assertEquals(PendingMutationEntity.STATE_QUEUED, retried.state)
        assertEquals(1, retried.retryCount)

        repo.handleMutationAck(
            MutationAck(requestId = mutation.requestId, status = WearContractPaths.ACK_STATUS_OK, hlc = "hlc-2")
        )

        assertNull(store.getMutationByRequestId(mutation.requestId))
        val settled = store.getTaskById("task-1")!!
        assertNull(settled.pendingLocalTsMs)
        assertEquals("hlc-2", settled.hlc)
    }

    @Test
    fun mergeMeshHubStatusSnapshot_preservesWeatherAndDayFields() = runBlocking {
        val store = FakeWearLocalStore()
        val repo = WearTasksRepository(store = store, clockMs = { 1L }, idGenerator = { "req-1" })

        repo.mergeTodayTimelineSnapshot(
            TodayTimelineSnapshot(
                contractVersion = 1,
                generatedAtUtc = "2026-12-21T13:42:00.000Z",
                dayIso = "2026-12-21",
                weather = WeatherSnapshot(available = true, tempC = 23),
                overdueCount = 2,
            )
        )
        repo.mergeMeshHubStatusSnapshot(
            MeshHubStatusSnapshot(
                contractVersion = 1,
                meshPaired = true,
                onlinePeers = 2,
                lastSyncAtUtc = "2026-12-21T13:43:00.000Z",
                hubDeviceName = "Galaxy S25",
            )
        )

        val status = store.getHubStatus()!!
        assertEquals("2026-12-21", status.dayIso)
        assertEquals(23, status.weatherTempC)
        assertEquals(2, status.overdueCount)
        assertTrue(status.meshPaired)
        assertEquals(2, status.onlinePeers)
        assertEquals("Galaxy S25", status.hubDeviceName)
        assertTrue(status.hasInitialSnapshot)
    }

    private class FakeWearLocalStore : WearLocalStore {
        private val tasksFlow = MutableStateFlow<Map<String, CachedTaskEntity>>(emptyMap())
        private val eventsFlow = MutableStateFlow<List<CachedCalendarEventEntity>>(emptyList())
        private val listsFlow = MutableStateFlow<Map<String, CachedListEntity>>(emptyMap())
        private val statusFlow = MutableStateFlow<CachedHubStatusEntity?>(null)
        private val mutationsFlow = MutableStateFlow<Map<String, PendingMutationEntity>>(emptyMap())

        override fun observePendingTasks(): Flow<List<CachedTaskEntity>> =
            tasksFlow.map { map -> map.values.filter { !it.isCompleted } }

        override fun observeTasksByList(listId: String): Flow<List<CachedTaskEntity>> =
            tasksFlow.map { map -> map.values.filter { it.listId == listId } }

        override fun observeCompletedTasks(): Flow<List<CachedTaskEntity>> =
            tasksFlow.map { map -> map.values.filter { it.isCompleted } }

        override fun observeTaskById(taskId: String): Flow<CachedTaskEntity?> =
            tasksFlow.map { it[taskId] }

        override fun observeCalendarEvents(): Flow<List<CachedCalendarEventEntity>> = eventsFlow

        override fun observeLists(): Flow<List<CachedListEntity>> =
            listsFlow.map { it.values.toList() }

        override fun observeHubStatus(): Flow<CachedHubStatusEntity?> = statusFlow

        override fun observePendingMutationCount(): Flow<Int> =
            mutationsFlow.map { it.size }

        override suspend fun <T> runInTransaction(block: suspend () -> T): T = block()

        override suspend fun getTaskById(taskId: String): CachedTaskEntity? = tasksFlow.value[taskId]

        override suspend fun getAllTasks(): List<CachedTaskEntity> = tasksFlow.value.values.toList()

        override suspend fun upsertTask(task: CachedTaskEntity) {
            tasksFlow.value = tasksFlow.value + (task.id to task)
        }

        override suspend fun upsertTasks(tasks: List<CachedTaskEntity>) {
            val copy = tasksFlow.value.toMutableMap()
            tasks.forEach { copy[it.id] = it }
            tasksFlow.value = copy
        }

        override suspend fun deleteTaskById(taskId: String) {
            tasksFlow.value = tasksFlow.value - taskId
        }

        override suspend fun replaceCalendarEvents(events: List<CachedCalendarEventEntity>) {
            eventsFlow.value = events
        }

        override suspend fun getAllLists(): List<CachedListEntity> = listsFlow.value.values.toList()

        override suspend fun upsertLists(lists: List<CachedListEntity>) {
            val copy = listsFlow.value.toMutableMap()
            lists.forEach { copy[it.id] = it }
            listsFlow.value = copy
        }

        override suspend fun deleteListById(listId: String) {
            listsFlow.value = listsFlow.value - listId
        }

        override suspend fun getHubStatus(): CachedHubStatusEntity? = statusFlow.value

        override suspend fun upsertHubStatus(status: CachedHubStatusEntity) {
            statusFlow.value = status
        }

        override suspend fun getQueuedMutations(): List<PendingMutationEntity> =
            mutationsFlow.value.values
                .filter { it.state == PendingMutationEntity.STATE_QUEUED }
                .sortedBy { it.clientTsMs }

        override suspend fun getActiveMutationTaskIds(): Set<String> =
            mutationsFlow.value.values.mapNotNull { it.taskId }.toSet()

        override suspend fun countMutationsForTask(taskId: String): Int =
            mutationsFlow.value.values.count { it.taskId == taskId }

        override suspend fun getMutationByRequestId(requestId: String): PendingMutationEntity? =
            mutationsFlow.value[requestId]

        override suspend fun upsertMutation(mutation: PendingMutationEntity) {
            mutationsFlow.value = mutationsFlow.value + (mutation.requestId to mutation)
        }

        override suspend fun updateMutationState(requestId: String, state: String) {
            val existing = mutationsFlow.value[requestId] ?: return
            mutationsFlow.value = mutationsFlow.value + (requestId to existing.copy(state = state))
        }

        override suspend fun markMutationFailedForRetry(requestId: String) {
            val existing = mutationsFlow.value[requestId] ?: return
            mutationsFlow.value = mutationsFlow.value + (
                requestId to existing.copy(
                    state = PendingMutationEntity.STATE_QUEUED,
                    retryCount = existing.retryCount + 1,
                )
            )
        }

        override suspend fun deleteMutationByRequestId(requestId: String) {
            mutationsFlow.value = mutationsFlow.value - requestId
        }

        override suspend fun deleteQueuedMutationsByTaskAndPath(taskId: String, cmdPath: String) {
            mutationsFlow.value = mutationsFlow.value.filterValues {
                !(it.taskId == taskId &&
                    it.cmdPath == cmdPath &&
                    it.state == PendingMutationEntity.STATE_QUEUED)
            }
        }
    }
}
