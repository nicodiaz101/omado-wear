package ar.com.houseofnd.omado.wear.core.datalayer

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

class PayloadLimitExceededException(message: String) : IOException(message)

sealed class DecodeResult<out T> {
    data class Success<T>(val value: T) : DecodeResult<T>()
    data class UnsupportedVersion(val foundVersion: Int?) : DecodeResult<Nothing>()
    data class InvalidPayload(val cause: Throwable) : DecodeResult<Nothing>()
}

object GzipPayloadCodec {
    private const val BUFFER_SIZE_BYTES = 8 * 1024

    fun compress(rawUtf8: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { gzip ->
            gzip.write(rawUtf8)
        }
        return output.toByteArray()
    }

    fun decompressBounded(
        compressed: ByteArray,
        maxDecompressedBytes: Int = WearContractPaths.MAX_DECOMPRESSED_BYTES,
    ): ByteArray {
        require(maxDecompressedBytes > 0) { "maxDecompressedBytes must be positive" }
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_SIZE_BYTES)
        var totalBytes = 0L

        GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
            while (true) {
                val read = gzip.read(buffer)
                if (read == -1) break
                totalBytes += read
                if (totalBytes > maxDecompressedBytes) {
                    throw PayloadLimitExceededException(
                        "Decompressed payload exceeded limit of $maxDecompressedBytes bytes"
                    )
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toByteArray()
    }

    fun decodeTodayTimeline(
        payloadGz: ByteArray,
        json: Json = WearContractJson,
        maxDecompressedBytes: Int = WearContractPaths.MAX_DECOMPRESSED_BYTES,
    ): DecodeResult<TodayTimelineSnapshot> = decodeVersionedSnapshot(
        payloadGz = payloadGz,
        deserializer = TodayTimelineSnapshot.serializer(),
        json = json,
        maxDecompressedBytes = maxDecompressedBytes,
    )

    fun decodeLists(
        payloadGz: ByteArray,
        json: Json = WearContractJson,
        maxDecompressedBytes: Int = WearContractPaths.MAX_DECOMPRESSED_BYTES,
    ): DecodeResult<ListsSnapshot> = decodeVersionedSnapshot(
        payloadGz = payloadGz,
        deserializer = ListsSnapshot.serializer(),
        json = json,
        maxDecompressedBytes = maxDecompressedBytes,
    )

    fun decodeMeshHubStatus(
        payloadGz: ByteArray,
        json: Json = WearContractJson,
        maxDecompressedBytes: Int = WearContractPaths.MAX_DECOMPRESSED_BYTES,
    ): DecodeResult<MeshHubStatusSnapshot> = decodeVersionedSnapshot(
        payloadGz = payloadGz,
        deserializer = MeshHubStatusSnapshot.serializer(),
        json = json,
        maxDecompressedBytes = maxDecompressedBytes,
    )

    fun <T> decodeVersionedSnapshot(
        payloadGz: ByteArray,
        deserializer: DeserializationStrategy<T>,
        json: Json = WearContractJson,
        maxDecompressedBytes: Int = WearContractPaths.MAX_DECOMPRESSED_BYTES,
    ): DecodeResult<T> {
        val rawJson = try {
            decompressBounded(payloadGz, maxDecompressedBytes).toString(StandardCharsets.UTF_8)
        } catch (e: IOException) {
            return DecodeResult.InvalidPayload(e)
        }

        return try {
            // Inspect contract_version before typed/polymorphic decoding so newer schema
            // additions (for example unknown item "kind" values) return UnsupportedVersion.
            val root = json.parseToJsonElement(rawJson) as? JsonObject
                ?: return DecodeResult.InvalidPayload(
                    IllegalArgumentException("Snapshot JSON root must be an object")
                )
            val version = root["contract_version"]?.jsonPrimitive?.intOrNull
            if (version != WearContractPaths.CONTRACT_VERSION) {
                return DecodeResult.UnsupportedVersion(version)
            }
            DecodeResult.Success(json.decodeFromJsonElement(deserializer, root))
        } catch (e: SerializationException) {
            DecodeResult.InvalidPayload(e)
        } catch (e: IllegalArgumentException) {
            DecodeResult.InvalidPayload(e)
        }
    }

    fun <T> encodeCommandJson(
        value: T,
        serializer: SerializationStrategy<T>,
        json: Json = WearContractJson,
    ): String = json.encodeToString(serializer, value)

    fun decodeMutationAck(
        rawJsonBytes: ByteArray,
        json: Json = WearContractJson,
    ): DecodeResult<MutationAck> = try {
        val text = rawJsonBytes.toString(StandardCharsets.UTF_8)
        DecodeResult.Success(json.decodeFromString(MutationAck.serializer(), text))
    } catch (e: SerializationException) {
        DecodeResult.InvalidPayload(e)
    } catch (e: IllegalArgumentException) {
        DecodeResult.InvalidPayload(e)
    }
}
