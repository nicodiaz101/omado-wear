package ar.com.houseofnd.omado.wear.core.database

import androidx.room.withTransaction
import ar.com.houseofnd.omado.wear.core.sync.WearLocalStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class RoomWearLocalStore @Inject constructor(
    private val database: OmaDoWearDatabase,
    private val taskDao: CachedTaskDao,
    private val eventDao: CachedCalendarEventDao,
    private val listDao: CachedListDao,
    private val hubStatusDao: CachedHubStatusDao,
    private val mutationDao: PendingMutationDao,
) : WearLocalStore {

    override fun observePendingTasks(): Flow<List<CachedTaskEntity>> =
        taskDao.observePendingTasks()

    override fun observeTasksByList(listId: String): Flow<List<CachedTaskEntity>> =
        taskDao.observeTasksByList(listId)

    override fun observeCompletedTasks(): Flow<List<CachedTaskEntity>> =
        taskDao.observeCompletedTasks()

    override fun observeTaskById(taskId: String): Flow<CachedTaskEntity?> =
        taskDao.observeTaskById(taskId)

    override fun observeCalendarEvents(): Flow<List<CachedCalendarEventEntity>> =
        eventDao.observeEvents()

    override fun observeLists(): Flow<List<CachedListEntity>> =
        listDao.observeLists()

    override fun observeHubStatus(): Flow<CachedHubStatusEntity?> =
        hubStatusDao.observeStatus()

    override fun observePendingMutationCount(): Flow<Int> =
        mutationDao.observePendingCount()

    override suspend fun <T> runInTransaction(block: suspend () -> T): T =
        database.withTransaction(block)

    override suspend fun getTaskById(taskId: String): CachedTaskEntity? =
        taskDao.getTaskById(taskId)

    override suspend fun getAllTasks(): List<CachedTaskEntity> =
        taskDao.getAllTasks()

    override suspend fun upsertTask(task: CachedTaskEntity) =
        taskDao.upsertTask(task)

    override suspend fun upsertTasks(tasks: List<CachedTaskEntity>) =
        taskDao.upsertTasks(tasks)

    override suspend fun deleteTaskById(taskId: String) =
        taskDao.deleteTaskById(taskId)

    override suspend fun replaceCalendarEvents(events: List<CachedCalendarEventEntity>) {
        eventDao.deleteAllEvents()
        if (events.isNotEmpty()) {
            eventDao.upsertEvents(events)
        }
    }

    override suspend fun getAllLists(): List<CachedListEntity> =
        listDao.getAllLists()

    override suspend fun upsertLists(lists: List<CachedListEntity>) =
        listDao.upsertLists(lists)

    override suspend fun deleteListById(listId: String) =
        listDao.deleteListById(listId)

    override suspend fun getHubStatus(): CachedHubStatusEntity? =
        hubStatusDao.getStatus()

    override suspend fun upsertHubStatus(status: CachedHubStatusEntity) =
        hubStatusDao.upsertStatus(status)

    override suspend fun getQueuedMutations(): List<PendingMutationEntity> =
        mutationDao.getQueuedMutations()

    override suspend fun getActiveMutationTaskIds(): Set<String> =
        mutationDao.getActiveTaskIds().toSet()

    override suspend fun countMutationsForTask(taskId: String): Int =
        mutationDao.countForTask(taskId)

    override suspend fun getMutationByRequestId(requestId: String): PendingMutationEntity? =
        mutationDao.getByRequestId(requestId)

    override suspend fun upsertMutation(mutation: PendingMutationEntity) =
        mutationDao.upsertMutation(mutation)

    override suspend fun updateMutationState(requestId: String, state: String) =
        mutationDao.updateState(requestId, state)

    override suspend fun markMutationFailedForRetry(requestId: String) =
        mutationDao.markFailedForRetry(requestId)

    override suspend fun deleteMutationByRequestId(requestId: String) =
        mutationDao.deleteByRequestId(requestId)

    override suspend fun deleteQueuedMutationsByTaskAndPath(taskId: String, cmdPath: String) =
        mutationDao.deleteQueuedByTaskAndPath(taskId, cmdPath)
}
