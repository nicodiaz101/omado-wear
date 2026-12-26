package ar.com.houseofnd.omado.wear.core.datalayer

import java.nio.charset.StandardCharsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GzipPayloadCodecTest {

    @Test
    fun decodeTodayTimeline_parsesExactContractV1Payload() {
        val rawJson = """
            {
              "contract_version": 1,
              "generated_at_utc": "2026-12-21T13:42:00.000Z",
              "day_iso": "2026-12-21",
              "weather": {
                "available": true,
                "temp_c": 22,
                "max_c": 26,
                "min_c": 17,
                "condition_code": "partly_cloudy"
              },
              "overdue_count": 2,
              "truncated": false,
              "items": [
                {
                  "kind": "calendar_event",
                  "id": "a9d8c7b6-5432-510f-9a8b-7c6d5e4f3a2b",
                  "title": "Daily Standup",
                  "start_at": "2026-12-21T12:30:00.000Z",
                  "end_at": "2026-12-21T13:00:00.000Z",
                  "is_all_day": false,
                  "calendar_color": "#1EE08E",
                  "is_read_only": true
                },
                {
                  "kind": "task",
                  "id": "c4e18b20-91a3-4d7c-8f12-9900aabbccdd",
                  "list_id": "00000000-0000-4000-8000-000000000001",
                  "title": "Entregar arquitectura Android v3",
                  "due_at": "2026-12-21T21:00:00.000Z",
                  "due_has_time": true,
                  "snoozed_until": "2026-12-21T21:20:00.000Z",
                  "is_completed": false,
                  "importance": "high",
                  "hlc": "0000019b3c873930-0000-7f9c2d10-4b1a-4e8e-9c1d-2a3b4c5d6e7f"
                }
              ]
            }
        """.trimIndent()

        val gz = GzipPayloadCodec.compress(rawJson.toByteArray(StandardCharsets.UTF_8))
        val result = GzipPayloadCodec.decodeTodayTimeline(gz)

        assertTrue(result is DecodeResult.Success)
        val snapshot = (result as DecodeResult.Success).value
        assertEquals(1, snapshot.contractVersion)
        assertEquals("2026-12-21", snapshot.dayIso)
        assertEquals(2, snapshot.overdueCount)
        assertFalse(snapshot.truncated)
        assertTrue(snapshot.weather.available)
        assertEquals(22, snapshot.weather.tempC)
        assertEquals(2, snapshot.items.size)

        val event = snapshot.items[0] as CalendarEventSnapshot
        assertEquals("Daily Standup", event.title)
        assertEquals("#1EE08E", event.calendarColor)
        assertTrue(event.isReadOnly)

        val task = snapshot.items[1] as TaskSnapshot
        assertEquals("Entregar arquitectura Android v3", task.title)
        assertEquals("2026-12-21T21:00:00.000Z", task.dueAt)
        assertEquals("2026-12-21T21:20:00.000Z", task.snoozedUntil)
        assertEquals("high", task.importance)
    }

    @Test
    fun decodeLists_parsesExactContractV1Payload() {
        val rawJson = """
            {
              "contract_version": 1,
              "generated_at_utc": "2026-12-21T13:42:00.000Z",
              "lists": [
                { "id": "00000000-0000-4000-8000-000000000001", "display_name": "Tasks", "pending_count": 5 },
                { "id": "11111111-2222-4333-8444-555555555555", "display_name": "Trabajo", "pending_count": 4 }
              ]
            }
        """.trimIndent()

        val result = GzipPayloadCodec.decodeLists(
            GzipPayloadCodec.compress(rawJson.toByteArray(StandardCharsets.UTF_8))
        )

        assertTrue(result is DecodeResult.Success)
        val lists = (result as DecodeResult.Success).value.lists
        assertEquals(2, lists.size)
        assertEquals("Tasks", lists[0].displayName)
        assertEquals(4, lists[1].pendingCount)
    }

    @Test
    fun decodeMeshHubStatus_parsesExactContractV1Payload() {
        val rawJson = """
            {
              "contract_version": 1,
              "mesh_paired": true,
              "online_peers": 2,
              "last_sync_at_utc": "2026-12-21T13:40:12.000Z",
              "hub_device_name": "Galaxy S25 de Nicolás"
            }
        """.trimIndent()

        val result = GzipPayloadCodec.decodeMeshHubStatus(
            GzipPayloadCodec.compress(rawJson.toByteArray(StandardCharsets.UTF_8))
        )

        assertTrue(result is DecodeResult.Success)
        val status = (result as DecodeResult.Success).value
        assertTrue(status.meshPaired)
        assertEquals(2, status.onlinePeers)
        assertEquals("Galaxy S25 de Nicolás", status.hubDeviceName)
    }

    @Test
    fun decodeMutationAck_parsesNullErrorCode() {
        val rawJson = """
            {"request_id":"req-1","status":"ok","error_code":null,"hlc":"0000019b3c873930-0001"}
        """.trimIndent()

        val result = GzipPayloadCodec.decodeMutationAck(rawJson.toByteArray(StandardCharsets.UTF_8))

        assertTrue(result is DecodeResult.Success)
        val ack = (result as DecodeResult.Success).value
        assertEquals("req-1", ack.requestId)
        assertEquals("ok", ack.status)
        assertNull(ack.errorCode)
        assertEquals("0000019b3c873930-0001", ack.hlc)
    }

    @Test
    fun decodeTodayTimeline_rejectsFutureContractVersionEvenWithUnknownKind() {
        val rawJson = """
            {
              "contract_version": 2,
              "generated_at_utc": "2026-12-21T13:42:00.000Z",
              "day_iso": "2026-12-21",
              "items": [{ "kind": "habit_v35", "id": "h1", "title": "Read" }]
            }
        """.trimIndent()

        val result = GzipPayloadCodec.decodeTodayTimeline(
            GzipPayloadCodec.compress(rawJson.toByteArray(StandardCharsets.UTF_8))
        )

        assertEquals(DecodeResult.UnsupportedVersion(2), result)
    }

    @Test
    fun decodeTodayTimeline_returnsInvalidPayloadForCorruptedGzip() {
        val corrupted = byteArrayOf(0x1F, 0x8B.toByte(), 0x00, 0x01, 0x02)
        val result = GzipPayloadCodec.decodeTodayTimeline(corrupted)
        assertTrue(result is DecodeResult.InvalidPayload)
    }

    @Test
    fun decodeTodayTimeline_enforcesDecompressionLimitAgainstZipBomb() {
        val largeJson = buildString {
            append("""{"contract_version":1,"generated_at_utc":"2026-12-21T13:42:00.000Z","day_iso":"2026-12-21","items":[""")
            append("""{"kind":"task","id":"1","list_id":"l","title":"""")
            append("a".repeat(20_000))
            append(""""}]}""")
        }
        val gz = GzipPayloadCodec.compress(largeJson.toByteArray(StandardCharsets.UTF_8))

        val result = GzipPayloadCodec.decodeTodayTimeline(
            payloadGz = gz,
            maxDecompressedBytes = 1024,
        )

        assertTrue(result is DecodeResult.InvalidPayload)
        assertTrue((result as DecodeResult.InvalidPayload).cause is PayloadLimitExceededException)
    }
}
