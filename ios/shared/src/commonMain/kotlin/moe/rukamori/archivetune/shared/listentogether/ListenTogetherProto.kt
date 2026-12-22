/*
 * ArchiveTune (2026)
 * © Rukamori — github.com/rukamori
 * GPL-3.0 License | Contributors: see git history
 * Do not remove or alter this notice. - Per GPL-3.0 Section 4 & Section 5
 */

package moe.rukamori.archivetune.shared.listentogether

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import moe.rukamori.archivetune.shared.util.Inflate

object LtProto {
    private enum class Kind { TEXT, BOOL, INT, FLOAT, MESSAGE }

    private class Field(
        val number: Int,
        val name: String,
        val kind: Kind,
        val required: Boolean = false,
        val repeated: Boolean = false,
        val message: List<Field> = emptyList(),
    )

    private fun text(
        number: Int,
        name: String,
        required: Boolean = true,
    ) = Field(number, name, Kind.TEXT, required)

    private val track =
        listOf(
            text(1, "id"),
            text(2, "title"),
            text(3, "artist"),
            text(4, "album", required = false),
            Field(5, "duration", Kind.INT, required = true),
            text(6, "thumbnail", required = false),
            text(7, "suggested_by", required = false),
        )

    private val user =
        listOf(
            text(1, "user_id"),
            text(2, "username"),
            Field(3, "is_host", Kind.BOOL, required = true),
            Field(4, "is_connected", Kind.BOOL, required = true),
        )

    private val room =
        listOf(
            text(1, "room_code"),
            text(2, "host_id"),
            Field(3, "users", Kind.MESSAGE, required = true, repeated = true, message = user),
            Field(4, "current_track", Kind.MESSAGE, message = track),
            Field(5, "is_playing", Kind.BOOL, required = true),
            Field(6, "position", Kind.INT, required = true),
            Field(7, "last_update", Kind.INT, required = true),
            Field(8, "volume", Kind.FLOAT),
            Field(9, "queue", Kind.MESSAGE, repeated = true, message = track),
        )

    private val playback =
        listOf(
            text(1, "action"),
            text(2, "track_id", required = false),
            Field(3, "position", Kind.INT),
            Field(4, "track_info", Kind.MESSAGE, message = track),
            Field(5, "insert_next", Kind.BOOL),
            Field(6, "queue", Kind.MESSAGE, repeated = true, message = track),
            text(7, "queue_title", required = false),
            Field(8, "volume", Kind.FLOAT),
            Field(9, "server_time", Kind.INT),
        )

    private val userId = listOf(text(1, "user_id"))
    private val userIdAndReason = listOf(text(1, "user_id"), text(2, "reason", required = false))
    private val userEvent = listOf(text(1, "user_id"), text(2, "username"))
    private val trackId = listOf(text(1, "track_id"))
    private val reason = listOf(text(1, "reason"))
    private val suggestionId = listOf(text(1, "suggestion_id"))
    private val suggestionReason = listOf(text(1, "suggestion_id"), text(2, "reason", required = false))

    private val schemas: Map<String, List<Field>> =
        mapOf(
            LtTypes.CREATE_ROOM to listOf(text(1, "username")),
            LtTypes.JOIN_ROOM to listOf(text(1, "room_code"), text(2, "username")),
            LtTypes.APPROVE_JOIN to userId,
            LtTypes.REJECT_JOIN to userIdAndReason,
            LtTypes.PLAYBACK_ACTION to playback,
            LtTypes.BUFFER_READY to trackId,
            LtTypes.KICK_USER to userIdAndReason,
            LtTypes.TRANSFER_HOST to listOf(text(1, "new_host_id")),
            LtTypes.RECONNECT to listOf(text(1, "session_token")),
            LtTypes.SUGGEST_TRACK to listOf(Field(1, "track_info", Kind.MESSAGE, message = track)),
            LtTypes.APPROVE_SUGGESTION to suggestionId,
            LtTypes.REJECT_SUGGESTION to suggestionReason,
            LtTypes.ROOM_CREATED to listOf(text(1, "room_code"), text(2, "user_id"), text(3, "session_token")),
            LtTypes.JOIN_REQUEST to userEvent,
            LtTypes.JOIN_APPROVED to
                listOf(
                    text(1, "room_code"),
                    text(2, "user_id"),
                    text(3, "session_token"),
                    Field(4, "state", Kind.MESSAGE, required = true, message = room),
                ),
            LtTypes.JOIN_REJECTED to reason,
            LtTypes.USER_JOINED to userEvent,
            LtTypes.USER_LEFT to userEvent,
            LtTypes.SYNC_PLAYBACK to playback,
            LtTypes.BUFFER_WAIT to listOf(text(1, "track_id"), Field(2, "waiting_for", Kind.TEXT, repeated = true)),
            LtTypes.BUFFER_COMPLETE to trackId,
            LtTypes.ERROR to listOf(text(1, "code"), text(2, "message")),
            LtTypes.HOST_CHANGED to listOf(text(1, "new_host_id"), text(2, "new_host_name")),
            LtTypes.KICKED to reason,
            LtTypes.SYNC_STATE to
                listOf(
                    Field(1, "current_track", Kind.MESSAGE, message = track),
                    Field(2, "is_playing", Kind.BOOL, required = true),
                    Field(3, "position", Kind.INT, required = true),
                    Field(4, "last_update", Kind.INT, required = true),
                    Field(5, "queue", Kind.MESSAGE, repeated = true, message = track),
                    Field(6, "volume", Kind.FLOAT),
                ),
            LtTypes.RECONNECTED to
                listOf(
                    text(1, "room_code"),
                    text(2, "user_id"),
                    Field(3, "state", Kind.MESSAGE, required = true, message = room),
                    Field(4, "is_host", Kind.BOOL, required = true),
                ),
            LtTypes.USER_RECONNECTED to userEvent,
            LtTypes.USER_DISCONNECTED to userEvent,
            LtTypes.SUGGESTION_RECEIVED to
                listOf(
                    text(1, "suggestion_id"),
                    text(2, "from_user_id"),
                    text(3, "from_username"),
                    Field(4, "track_info", Kind.MESSAGE, required = true, message = track),
                ),
            LtTypes.SUGGESTION_APPROVED to listOf(text(1, "suggestion_id"), Field(2, "track_info", Kind.MESSAGE, message = track)),
            LtTypes.SUGGESTION_REJECTED to suggestionReason,
        )

    fun supports(type: String): Boolean = type in schemas || type == LtTypes.PING || type == LtTypes.LEAVE_ROOM || type == LtTypes.REQUEST_SYNC

    fun encode(text: String): ByteArray? {
        val message = LtCodec.decode(text) ?: return null
        if (!supports(message.type)) return null
        var payload = message.payload as? JsonObject
        if (message.type == LtTypes.PLAYBACK_ACTION && payload != null && "volume" !in payload) {
            payload = JsonObject(payload + ("volume" to JsonPrimitive(1f)))
        }
        val out = Sink()
        out.bytes(1, message.type.encodeToByteArray())
        val schema = schemas[message.type]
        if (payload != null && schema != null) {
            val body = Sink().also { write(it, schema, payload) }.toByteArray()
            if (body.isNotEmpty()) out.bytes(2, body)
        }
        return out.toByteArray()
    }

    fun decode(data: ByteArray): String? =
        runCatching {
            val envelope = read(data)
            val type = (envelope[1]?.lastOrNull() as? ByteArray)?.decodeToString() ?: return null
            var body = envelope[2]?.lastOrNull() as? ByteArray ?: ByteArray(0)
            if ((envelope[3]?.lastOrNull() as? Long ?: 0L) != 0L) body = Inflate.gunzip(body, MAX_PAYLOAD) ?: return null
            val payload = schemas[type]?.let { parse(it, body) }
            LtCodec.json.encodeToString(LtMessage.serializer(), LtMessage(type, payload))
        }.getOrNull()

    private fun write(
        out: Sink,
        schema: List<Field>,
        source: JsonObject,
    ) {
        schema.forEach { field ->
            val value = source[field.name]?.takeIf { it !is JsonNull } ?: return@forEach
            val values = if (field.repeated) (value as? JsonArray).orEmpty() else listOf(value)
            values.forEach { writeValue(out, field, it) }
        }
    }

    private fun writeValue(
        out: Sink,
        field: Field,
        value: JsonElement,
    ) {
        val primitive = value as? JsonPrimitive
        when (field.kind) {
            Kind.TEXT -> primitive?.contentOrNull?.takeIf { it.isNotEmpty() || field.repeated }?.let { out.bytes(field.number, it.encodeToByteArray()) }
            Kind.BOOL -> if (primitive?.booleanOrNull == true) out.varint(field.number, 1L)
            Kind.INT -> primitive?.longOrNull?.takeIf { it != 0L }?.let { out.varint(field.number, it) }
            Kind.FLOAT -> primitive?.floatOrNull?.takeIf { it != 0f }?.let { out.float(field.number, it) }
            Kind.MESSAGE -> (value as? JsonObject)?.let { child -> out.bytes(field.number, Sink().also { write(it, field.message, child) }.toByteArray()) }
        }
    }

    private fun parse(
        schema: List<Field>,
        data: ByteArray,
    ): JsonObject {
        val raw = read(data)
        val entries = LinkedHashMap<String, JsonElement>()
        schema.forEach { field ->
            val values = raw[field.number].orEmpty()
            if (field.repeated) {
                val items = values.mapNotNull { value(field, it) }
                if (items.isNotEmpty() || field.required) entries[field.name] = JsonArray(items)
            } else {
                val parsed = values.lastOrNull()?.let { value(field, it) }?.takeIf { field.required || !isDefault(field, it) }
                (parsed ?: default(field))?.let { entries[field.name] = it }
            }
        }
        return JsonObject(entries)
    }

    private fun value(
        field: Field,
        raw: Any,
    ): JsonElement? =
        when (field.kind) {
            Kind.TEXT -> (raw as? ByteArray)?.let { JsonPrimitive(it.decodeToString()) }
            Kind.BOOL -> (raw as? Long)?.let { JsonPrimitive(it != 0L) }
            Kind.INT -> (raw as? Long)?.let { JsonPrimitive(it) }
            Kind.FLOAT -> (raw as? Int)?.let { JsonPrimitive(Float.fromBits(it)) }
            Kind.MESSAGE -> (raw as? ByteArray)?.let { parse(field.message, it) }
        }

    private fun isDefault(
        field: Field,
        value: JsonElement,
    ): Boolean =
        when (field.kind) {
            Kind.TEXT -> (value as JsonPrimitive).contentOrNull.isNullOrEmpty()
            Kind.BOOL -> (value as JsonPrimitive).booleanOrNull != true
            Kind.INT -> ((value as JsonPrimitive).longOrNull ?: 0L) <= 0L
            Kind.FLOAT -> ((value as JsonPrimitive).floatOrNull ?: 0f) <= 0f
            Kind.MESSAGE -> value.jsonObject.isEmpty()
        }

    private fun default(field: Field): JsonElement? {
        if (!field.required) return null
        return when (field.kind) {
            Kind.TEXT -> JsonPrimitive("")
            Kind.BOOL -> JsonPrimitive(false)
            Kind.INT -> JsonPrimitive(0L)
            Kind.FLOAT -> JsonPrimitive(0f)
            Kind.MESSAGE -> parse(field.message, ByteArray(0))
        }
    }

    private fun read(data: ByteArray): Map<Int, List<Any>> {
        val fields = HashMap<Int, MutableList<Any>>()
        var at = 0

        fun varint(): Long {
            var result = 0L
            var shift = 0
            while (true) {
                require(at < data.size && shift < 64) { "Message tronqué" }
                val byte = data[at++].toInt()
                result = result or ((byte and 0x7f).toLong() shl shift)
                if (byte and 0x80 == 0) return result
                shift += 7
            }
        }

        fun fixed(size: Int): Long {
            require(size <= data.size - at) { "Message tronqué" }
            var result = 0L
            repeat(size) { result = result or ((data[at + it].toLong() and 0xff) shl (8 * it)) }
            at += size
            return result
        }

        while (at < data.size) {
            val tag = varint()
            val number = (tag ushr 3).toInt()
            val value: Any =
                when ((tag and 7L).toInt()) {
                    0 -> varint()
                    1 -> fixed(8)
                    2 -> {
                        val length = varint()
                        require(length in 0L..(data.size - at).toLong()) { "Message tronqué" }
                        data.copyOfRange(at, at + length.toInt()).also { at += length.toInt() }
                    }
                    5 -> fixed(4).toInt()
                    else -> throw IllegalArgumentException("Type inconnu")
                }
            fields.getOrPut(number) { mutableListOf() }.add(value)
        }
        return fields
    }

    private class Sink {
        private var data = ByteArray(256)
        private var size = 0

        private fun put(byte: Int) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = byte.toByte()
        }

        private fun raw(value: Long) {
            var rest = value
            while (rest and 0x7fL.inv() != 0L) {
                put(((rest and 0x7f) or 0x80).toInt())
                rest = rest ushr 7
            }
            put(rest.toInt())
        }

        fun varint(
            number: Int,
            value: Long,
        ) {
            raw((number.toLong() shl 3))
            raw(value)
        }

        fun float(
            number: Int,
            value: Float,
        ) {
            raw((number.toLong() shl 3) or 5L)
            val bits = value.toRawBits()
            repeat(4) { put((bits ushr (8 * it)) and 0xff) }
        }

        fun bytes(
            number: Int,
            value: ByteArray,
        ) {
            raw((number.toLong() shl 3) or 2L)
            raw(value.size.toLong())
            while (data.size - size < value.size) data = data.copyOf(data.size * 2)
            value.copyInto(data, size)
            size += value.size
        }

        fun toByteArray(): ByteArray = data.copyOf(size)
    }

    private const val MAX_PAYLOAD = 4 * 1024 * 1024
}
