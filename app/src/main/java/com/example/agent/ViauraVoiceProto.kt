package com.example.agent

import java.io.ByteArrayOutputStream

/**
 * Minimal zero-dependency protobuf wire codec for Antigravity Voice mode (exa.remote_agent_proxy_pb, Voice.proto).
 * Used by ViauraAgyVoiceCall for live Fola voice calls over ws://127.0.0.1:1561/voice/ws.
 * Documented in: brain/categories/settings.md.
 */
internal object ViauraVoiceProto {

    /** Maps agy model id string to its exa.language_server_pb.Model integer enum value. */
    fun modelIdToEnumNumber(id: String): Int {
        val m = Regex("""MODEL_PLACEHOLDER_M(\d+)""").find(id)
        if (m != null) return 1000 + (m.groupValues[1].toIntOrNull() ?: 0)
        val upper = id.uppercase()
        return when {
            "GEMINI_2_5_FLASH_LITE" in upper -> 330
            "GEMINI_2_5_FLASH_THINKING" in upper -> 313
            "GEMINI_2_5_FLASH" in upper -> 312
            "GEMINI_2_5_PRO" in upper -> 246
            else -> 0
        }
    }

    // ---------------- Encode VoiceClientMessage ----------------

    fun encodeMicAudio(pcm16k: ByteArray): ByteArray =
        ByteArrayOutputStream(pcm16k.size + 12).apply {
            writeTag(2, 2) // field 2, length-delimited bytes
            writeVarint(pcm16k.size.toLong())
            write(pcm16k)
        }.toByteArray()

    fun encodeSettingsUpdate(planModel: Int = 0, playbackSpeed: Double = 0.0): ByteArray {
        val sub = ByteArrayOutputStream(24)
        if (planModel > 0) {
            sub.writeTag(1, 0) // varint
            sub.writeVarint(planModel.toLong())
        }
        if (playbackSpeed > 0.0) {
            sub.writeTag(2, 1) // 64-bit double
            val bits = java.lang.Double.doubleToRawLongBits(playbackSpeed)
            for (i in 0 until 8) sub.write(((bits ushr (i * 8)) and 0xFFL).toInt())
        }
        val payload = sub.toByteArray()
        return ByteArrayOutputStream(payload.size + 8).apply {
            writeTag(3, 2)
            writeVarint(payload.size.toLong())
            write(payload)
        }.toByteArray()
    }

    // ---------------- Decode VoiceServerMessage ----------------

    data class Status(
        val state: Int = 0, // 0=UNSPEC, 1=STARTING, 2=LISTENING, 3=RETRYING, 4=STOPPING, 5=FAILED
        val failureReason: Int = 0,
        val message: String = "",
        val attempt: Int = 0,
        val maxAttempts: Int = 0,
        val cascadeId: String = ""
    )

    data class Transcript(val text: String = "", val seq: Int = 0)
    data class UserSpeech(val text: String = "", val seq: Int = 0, val interim: Boolean = false)

    data class ServerMessage(
        val voiceAudio: ByteArray? = null,
        val status: Status? = null,
        val voiceTranscript: Transcript? = null,
        val userSpeech: UserSpeech? = null,
        val clearAudio: Boolean = false
    )

    fun decodeServerMessage(bytes: ByteArray): ServerMessage {
        var voiceAudio: ByteArray? = null
        var status: Status? = null
        var vt: Transcript? = null
        var us: UserSpeech? = null
        var clear = false
        val r = Reader(bytes)
        while (!r.eof()) {
            val tag = r.readVarint()
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7L).toInt()
            when (field) {
                1 -> if (wire == 2) voiceAudio = r.readBytes() else r.skip(wire)
                2 -> if (wire == 2) status = decodeStatus(r.readBytes()) else r.skip(wire)
                7 -> if (wire == 2) vt = decodeTranscript(r.readBytes()) else r.skip(wire)
                8 -> if (wire == 2) us = decodeUserSpeech(r.readBytes()) else r.skip(wire)
                9 -> if (wire == 2) { r.readBytes(); clear = true } else r.skip(wire)
                else -> r.skip(wire)
            }
        }
        return ServerMessage(voiceAudio, status, vt, us, clear)
    }

    private fun decodeStatus(b: ByteArray): Status {
        var state = 0; var fail = 0; var msg = ""; var att = 0; var maxA = 0; var cid = ""
        val r = Reader(b)
        while (!r.eof()) {
            val tag = r.readVarint(); val field = (tag ushr 3).toInt(); val wire = (tag and 7L).toInt()
            when (field) {
                1 -> if (wire == 0) state = r.readVarint().toInt() else r.skip(wire)
                2 -> if (wire == 0) fail = r.readVarint().toInt() else r.skip(wire)
                3 -> if (wire == 2) msg = r.readString() else r.skip(wire)
                4 -> if (wire == 0) att = r.readVarint().toInt() else r.skip(wire)
                5 -> if (wire == 0) maxA = r.readVarint().toInt() else r.skip(wire)
                6 -> if (wire == 2) cid = r.readString() else r.skip(wire)
                else -> r.skip(wire)
            }
        }
        return Status(state, fail, msg, att, maxA, cid)
    }

    private fun decodeTranscript(b: ByteArray): Transcript {
        var text = ""; var seq = 0
        val r = Reader(b)
        while (!r.eof()) {
            val tag = r.readVarint(); val field = (tag ushr 3).toInt(); val wire = (tag and 7L).toInt()
            when (field) {
                1 -> if (wire == 2) text = r.readString() else r.skip(wire)
                2 -> if (wire == 0) seq = r.readVarint().toInt() else r.skip(wire)
                else -> r.skip(wire)
            }
        }
        return Transcript(text, seq)
    }

    private fun decodeUserSpeech(b: ByteArray): UserSpeech {
        var text = ""; var seq = 0; var interim = false
        val r = Reader(b)
        while (!r.eof()) {
            val tag = r.readVarint(); val field = (tag ushr 3).toInt(); val wire = (tag and 7L).toInt()
            when (field) {
                1 -> if (wire == 2) text = r.readString() else r.skip(wire)
                2 -> if (wire == 0) seq = r.readVarint().toInt() else r.skip(wire)
                3 -> if (wire == 0) interim = r.readVarint() != 0L else r.skip(wire)
                else -> r.skip(wire)
            }
        }
        return UserSpeech(text, seq, interim)
    }

    private fun ByteArrayOutputStream.writeTag(field: Int, wire: Int) =
        writeVarint(((field shl 3) or wire).toLong())

    private fun ByteArrayOutputStream.writeVarint(value: Long) {
        var v = value
        while ((v and 0x7FL.inv()) != 0L) {
            write(((v.toInt() and 0x7F) or 0x80))
            v = v ushr 7
        }
        write(v.toInt() and 0x7F)
    }

    private class Reader(private val data: ByteArray) {
        private var pos = 0
        fun eof() = pos >= data.size
        fun readVarint(): Long {
            var shift = 0
            var result = 0L
            while (pos < data.size && shift < 64) {
                val b = data[pos++].toInt() and 0xFF
                result = result or ((b and 0x7F).toLong() shl shift)
                if ((b and 0x80) == 0) return result
                shift += 7
            }
            return result
        }
        fun readBytes(): ByteArray {
            val len = readVarint().toInt().coerceIn(0, (data.size - pos).coerceAtLeast(0))
            val out = data.copyOfRange(pos, pos + len)
            pos += len
            return out
        }
        fun readString(): String = String(readBytes(), Charsets.UTF_8)
        fun skip(wire: Int) {
            when (wire) {
                0 -> readVarint()
                1 -> pos = (pos + 8).coerceAtMost(data.size)
                2 -> { val l = readVarint().toInt().coerceAtLeast(0); pos = (pos + l).coerceAtMost(data.size) }
                5 -> pos = (pos + 4).coerceAtMost(data.size)
                else -> pos = data.size
            }
        }
    }
}
