package ar.com.houseofnd.omado.wear.core.datalayer

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object WearContractPaths {
    const val CONTRACT_VERSION = 1

    const val CAPABILITY_PHONE_HUB = "omado_phone_mesh_hub_v1"
    const val CAPABILITY_WEAR_CLIENT = "omado_wear_client_v1"

    const val PATH_SNAPSHOT_TODAY_TIMELINE = "/omado/v1/snapshot/today_timeline"
    const val PATH_SNAPSHOT_LISTS = "/omado/v1/snapshot/lists"
    const val PATH_STATUS_MESH_HUB = "/omado/v1/status/mesh_hub"
    const val PATH_CHANNEL_FULL_SNAPSHOT = "/omado/v1/channel/full_snapshot"

    const val PATH_CMD_TOGGLE_TASK = "/omado/v1/cmd/toggle_task"
    const val PATH_CMD_CREATE_TASK = "/omado/v1/cmd/create_task"
    const val PATH_CMD_SNOOZE_TASK = "/omado/v1/cmd/snooze_task"
    const val PATH_CMD_REQUEST_SYNC = "/omado/v1/cmd/request_sync"
    const val PATH_ACK_MUTATION = "/omado/v1/ack/mutation"

    const val DATA_KEY_PAYLOAD_GZ = "payload_gz"
    const val DATA_KEY_SCHEMA_VER = "schema_ver"

    const val MAX_COMPRESSED_BYTES = 80 * 1024
    const val MAX_DECOMPRESSED_BYTES = 1024 * 1024

    const val ACK_STATUS_OK = "ok"
    const val ACK_STATUS_DUPLICATE = "duplicate"
    const val ACK_STATUS_NOT_FOUND = "not_found"
    const val ACK_STATUS_ERROR = "error"
}

val WearContractJson: Json = Json {
    ignoreUnknownKeys = true
    classDiscriminator = "kind"
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
data class TodayTimelineSnapshot(
    @SerialName("contract_version") val contractVersion: Int,
    @SerialName("generated_at_utc") val generatedAtUtc: String,
    @SerialName("day_iso") val dayIso: String,
    val weather: WeatherSnapshot = WeatherSnapshot(available = false),
    @SerialName("overdue_count") val overdueCount: Int = 0,
    val truncated: Boolean = false,
    val items: List<TimelineItemSnapshot> = emptyList(),
)

@Serializable
data class WeatherSnapshot(
    val available: Boolean = false,
    @SerialName("temp_c") val tempC: Int? = null,
    @SerialName("max_c") val maxC: Int? = null,
    @SerialName("min_c") val minC: Int? = null,
    @SerialName("condition_code") val conditionCode: String? = null,
)

@Serializable
sealed interface TimelineItemSnapshot {
    val id: String
    val title: String
}

@Serializable
@SerialName("calendar_event")
data class CalendarEventSnapshot(
    override val id: String,
    override val title: String,
    @SerialName("start_at") val startAt: String,
    @SerialName("end_at") val endAt: String,
    @SerialName("is_all_day") val isAllDay: Boolean = false,
    @SerialName("calendar_color") val calendarColor: String = "#1EE08E",
    @SerialName("is_read_only") val isReadOnly: Boolean = true,
) : TimelineItemSnapshot

@Serializable
@SerialName("task")
data class TaskSnapshot(
    override val id: String,
    @SerialName("list_id") val listId: String,
    override val title: String,
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("due_has_time") val dueHasTime: Boolean = false,
    @SerialName("snoozed_until") val snoozedUntil: String? = null,
    @SerialName("is_completed") val isCompleted: Boolean = false,
    val importance: String = "normal",
    val hlc: String = "",
) : TimelineItemSnapshot

@Serializable
data class ListsSnapshot(
    @SerialName("contract_version") val contractVersion: Int,
    @SerialName("generated_at_utc") val generatedAtUtc: String,
    val lists: List<TaskListSnapshot> = emptyList(),
)

@Serializable
data class TaskListSnapshot(
    val id: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("pending_count") val pendingCount: Int = 0,
)

@Serializable
data class MeshHubStatusSnapshot(
    @SerialName("contract_version") val contractVersion: Int,
    @SerialName("mesh_paired") val meshPaired: Boolean = false,
    @SerialName("online_peers") val onlinePeers: Int = 0,
    @SerialName("last_sync_at_utc") val lastSyncAtUtc: String? = null,
    @SerialName("hub_device_name") val hubDeviceName: String? = null,
)

@Serializable
data class ToggleTaskCommand(
    @SerialName("request_id") val requestId: String,
    @SerialName("task_id") val taskId: String,
    @SerialName("is_completed") val isCompleted: Boolean,
    @SerialName("client_ts_ms") val clientTsMs: Long,
)

@Serializable
data class CreateTaskCommand(
    @SerialName("request_id") val requestId: String,
    @SerialName("list_id") val listId: String,
    val title: String,
    @SerialName("due_at") val dueAt: String? = null,
    @SerialName("due_has_time") val dueHasTime: Boolean = false,
    @SerialName("offset_minutes") val offsetMinutes: List<Int> = emptyList(),
)

@Serializable
data class SnoozeTaskCommand(
    @SerialName("request_id") val requestId: String,
    @SerialName("task_id") val taskId: String,
    @SerialName("snoozed_until") val snoozedUntil: String,
)

@Serializable
data class RequestSyncCommand(
    @SerialName("request_id") val requestId: String,
)

@Serializable
data class MutationAck(
    @SerialName("request_id") val requestId: String,
    val status: String,
    @SerialName("error_code") val errorCode: String? = null,
    val hlc: String? = null,
)
