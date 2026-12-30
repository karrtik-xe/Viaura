package com.example.util

import java.nio.charset.StandardCharsets

/**
 * Turns the system's record of a native crash into plain readable text.
 *
 * Since Android 12 `ApplicationExitInfo.getTraceInputStream()` of a native crash is NOT text but a binary protobuf
 * (debuggerd `Tombstone` message). Shown as text it was a column of `?` boxes next to the register names (x9, x10 ...).
 * [decode] reads that protobuf by hand (no library needed) and prints signal, abort message, crashed-thread backtrace,
 * registers, open file descriptors and the last log lines. When the bytes are plain text (ANR traces, Android 11 tombstones)
 * they are only cleaned. When the bytes cannot be parsed the readable ASCII strings inside are listed instead.
 * [sanitize] removes every character that a font cannot draw (replacement characters, control codes).
 */
internal object CrashTombstoneDecoder {

    fun decode(raw: ByteArray): String {
        if (raw.isEmpty()) return ""
        if (looksLikeText(raw)) return sanitize(String(raw, StandardCharsets.UTF_8))
        val parsed = try { decodeTombstone(raw) } catch (_: Throwable) { "" }
        if (parsed.isNotBlank()) return sanitize(parsed)
        return sanitize(printableStrings(raw))
    }

    /** Drops what a font cannot draw: U+FFFD, control codes (except new line / tab) and C1 codes. */
    fun sanitize(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val c = ch.code
            when {
                ch == '\n' || ch == '\t' -> sb.append(ch)
                ch == '\r' || ch == '�' -> Unit
                c < 32 || c == 127 || c in 0x80..0x9F -> Unit
                else -> sb.append(ch)
            }
        }
        return redactSecrets(sb.toString())
    }

    private val secretHeaderOrField = Regex(
        """(?i)(authorization|x-api-key|x-emby-token|x-plex-token|x-codeium-csrf-token|cookie|set-cookie|api[_-]?key|access[_-]?token|refresh[_-]?token|id[_-]?token|client[_-]?secret|password)(\s*[:=]\s*(?:bearer\s+)?["']?)[^\s"'&,;}\]]+"""
    )
    private val secretTokenPrefix = Regex(
        """\b(AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{16,}|gh[pousr]_[0-9A-Za-z]{20,}|github_pat_[0-9A-Za-z_]{20,}|ya29\.[\w.\-]+|1//[\w\-]+|eyJ[\w\-]+\.[\w\-]+\.[\w\-]+)"""
    )

    private fun redactSecrets(text: String): String = text
        .replace(secretHeaderOrField, "$1$2***")
        .replace(secretTokenPrefix, "***")

    private fun looksLikeText(raw: ByteArray): Boolean {
        val n = minOf(raw.size, 4096)
        var bad = 0
        for (i in 0 until n) {
            val v = raw[i].toInt() and 0xFF
            if (v == 0 || (v < 32 && v != 9 && v != 10 && v != 13)) bad++
        }
        return bad * 100 <= n
    }

    private fun printableStrings(raw: ByteArray): String {
        val out = StringBuilder()
        val cur = StringBuilder()
        var lines = 0
        fun flush() {
            if (cur.length >= 4 && lines < 300) {
                out.append(cur).append('\n')
                lines++
            }
            cur.setLength(0)
        }
        for (b in raw) {
            val v = b.toInt() and 0xFF
            if (v in 0x20..0x7E) cur.append(v.toChar()) else flush()
        }
        flush()
        return out.toString()
    }

    // ---------------------------------------------------------------- minimal protobuf reader

    private class Field(val num: Int, val wire: Int, val value: Long, val off: Int, val len: Int)

    private fun fields(b: ByteArray, from: Int, to: Int): List<Field> {
        val out = ArrayList<Field>()
        var p = from
        // returns -1 when the bytes end inside a number
        fun varintAt(start: Int, outPos: IntArray): Long {
            var q = start
            var shift = 0
            var r = 0L
            while (true) {
                if (q >= to || shift > 63) { outPos[0] = -1; return 0L }
                val x = b[q++].toInt()
                r = r or ((x and 0x7F).toLong() shl shift)
                if ((x and 0x80) == 0) { outPos[0] = q; return r }
                shift += 7
            }
        }
        val pos = IntArray(1)
        while (p < to) {
            val tag = varintAt(p, pos)
            if (pos[0] < 0) return out
            p = pos[0]
            val num = (tag ushr 3).toInt()
            when ((tag and 7L).toInt()) {
                0 -> {
                    val v = varintAt(p, pos)
                    if (pos[0] < 0) return out
                    p = pos[0]
                    out.add(Field(num, 0, v, 0, 0))
                }
                1 -> {
                    if (p + 8 > to) return out
                    var v = 0L
                    for (i in 7 downTo 0) v = (v shl 8) or (b[p + i].toLong() and 0xFF)
                    p += 8
                    out.add(Field(num, 1, v, 0, 0))
                }
                2 -> {
                    val len = varintAt(p, pos)
                    if (pos[0] < 0) return out
                    p = pos[0]
                    if (len < 0 || len > (to - p).toLong()) return out
                    out.add(Field(num, 2, 0L, p, len.toInt()))
                    p += len.toInt()
                }
                5 -> {
                    if (p + 4 > to) return out
                    var v = 0L
                    for (i in 3 downTo 0) v = (v shl 8) or (b[p + i].toLong() and 0xFF)
                    p += 4
                    out.add(Field(num, 5, v, 0, 0))
                }
                else -> return out
            }
        }
        return out
    }

    private fun List<Field>.fld(num: Int): Field? = firstOrNull { it.num == num }
    private fun List<Field>.flds(num: Int): List<Field> = filter { it.num == num }
    private fun List<Field>.lng(num: Int): Long? = fld(num)?.takeIf { it.wire != 2 }?.value
    private fun str(b: ByteArray, f: Field?): String =
        if (f == null || f.wire != 2) "" else String(b, f.off, f.len, StandardCharsets.UTF_8)
    private fun List<Field>.txt(b: ByteArray, num: Int): String = str(b, fld(num))
    private fun sub(b: ByteArray, f: Field): List<Field> = if (f.wire == 2) fields(b, f.off, f.off + f.len) else emptyList()
    private fun hex(v: Long): String = "0x" + java.lang.Long.toHexString(v)

    // ---------------------------------------------------------------- debuggerd Tombstone message

    private fun decodeTombstone(b: ByteArray): String {
        val top = fields(b, 0, b.size)
        if (top.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("--- NATIVE CRASH (decoded tombstone) ---\n")

        val arch = when (top.lng(1)) {
            0L -> "arm32"; 1L -> "arm64"; 2L -> "x86"; 3L -> "x86_64"; 4L -> "riscv64"; else -> null
        }
        if (arch != null) sb.append("ABI: ").append(arch).append('\n')
        top.txt(b, 2).takeIf { it.isNotBlank() }?.let { sb.append("Build fingerprint: ").append(it).append('\n') }
        top.txt(b, 3).takeIf { it.isNotBlank() }?.let { sb.append("Revision: ").append(it).append('\n') }
        top.txt(b, 4).takeIf { it.isNotBlank() }?.let { sb.append("Timestamp: ").append(it).append('\n') }
        val pid = top.lng(5)
        val tid = top.lng(6)
        val uid = top.lng(7)
        if (pid != null || tid != null || uid != null) {
            sb.append("pid: ").append(pid ?: "-").append(", tid: ").append(tid ?: "-").append(", uid: ").append(uid ?: "-").append('\n')
        }
        val cmd = top.flds(9).joinToString(" ") { str(b, it) }.trim()
        if (cmd.isNotEmpty()) sb.append("Cmdline: ").append(cmd).append('\n')

        top.fld(10)?.let { f ->
            val s = sub(b, f)
            val number = s.lng(1)
            val name = s.txt(b, 2)
            val code = s.lng(3)
            val codeName = s.txt(b, 4)
            sb.append("Signal: ").append(number ?: "-")
            if (name.isNotEmpty()) sb.append(" (").append(name).append(')')
            if (code != null) {
                sb.append(", code ").append(code)
                if (codeName.isNotEmpty()) sb.append(" (").append(codeName).append(')')
            }
            if (s.lng(8) != 0L && s.lng(9) != null) sb.append(", fault addr ").append(hex(s.lng(9)!!))
            sb.append('\n')
        }
        top.txt(b, 14).takeIf { it.isNotBlank() }?.let { sb.append("Abort message: ").append(it).append('\n') }
        for (c in top.flds(15)) {
            val text = sub(b, c).txt(b, 1)
            if (text.isNotBlank()) sb.append("Cause: ").append(text).append('\n')
        }

        // threads: map<uint32, Thread> = repeated entry { key = 1, value = 2 }
        class Th(val id: Long, val name: String, val fields: List<Field>)
        val threads = ArrayList<Th>()
        for (entry in top.flds(16)) {
            val e = sub(b, entry)
            val valueField = e.fld(2) ?: continue
            val t = sub(b, valueField)
            threads.add(Th(t.lng(1) ?: e.lng(1) ?: -1L, t.txt(b, 2), t))
        }
        val crashed = threads.firstOrNull { it.id == tid } ?: threads.firstOrNull()
        if (crashed != null) {
            sb.append("\n--- CRASHED THREAD: ").append(crashed.name.ifBlank { "?" }).append(" (tid ").append(crashed.id).append(") ---\n")
            for (n in crashed.fields.flds(7)) str(b, n).takeIf { it.isNotBlank() }?.let { sb.append("Note: ").append(it).append('\n') }
            val regs = crashed.fields.flds(3).map { sub(b, it) }
            if (regs.isNotEmpty()) {
                sb.append("Registers:\n")
                var col = 0
                for (r in regs) {
                    sb.append(r.txt(b, 1)).append('=').append(hex(r.lng(2) ?: 0L)).append(' ')
                    if (++col % 4 == 0) sb.append('\n')
                }
                if (col % 4 != 0) sb.append('\n')
            }
            appendBacktrace(sb, b, crashed.fields, 60)
            val missing = crashed.fields.flds(9).map { str(b, it) }.filter { it.isNotBlank() }
            if (missing.isNotEmpty()) sb.append("Unreadable ELF files: ").append(missing.joinToString(", ")).append('\n')
        }
        val others = threads.filter { it !== crashed }.sortedBy { it.id }.take(14)
        if (others.isNotEmpty()) {
            sb.append("\n--- OTHER THREADS (top frames) ---\n")
            for (t in others) {
                sb.append("thread ").append(t.id).append(' ').append(t.name.ifBlank { "?" }).append('\n')
                appendBacktrace(sb, b, t.fields, 8)
            }
        }

        // open file descriptors (a "fdsan" abort is recognised by the owner / tag of a descriptor)
        val fds = top.flds(19)
        if (fds.isNotEmpty()) {
            sb.append("\n--- OPEN FILE DESCRIPTORS ---\n")
            for (f in fds.take(40)) {
                val d = sub(b, f)
                sb.append("fd ").append(d.lng(1) ?: -1L).append(": ").append(d.txt(b, 2))
                val owner = d.txt(b, 3)
                if (owner.isNotEmpty()) sb.append(" (owner ").append(owner).append(" 0x").append(java.lang.Long.toHexString(d.lng(4) ?: 0L)).append(')')
                sb.append('\n')
            }
            if (fds.size > 40) sb.append("... ").append(fds.size - 40).append(" more\n")
        }

        // last log lines of the dead process
        for (lb in top.flds(18)) {
            val l = sub(b, lb)
            val bufName = l.txt(b, 1)
            val msgs = l.flds(2).map { sub(b, it) }
            if (msgs.isEmpty()) continue
            sb.append("\n--- LOG: ").append(bufName.ifBlank { "log" }).append(" (last ").append(minOf(msgs.size, 40)).append(") ---\n")
            for (m in msgs.takeLast(40)) {
                val prio = when (m.lng(4)) {
                    2L -> 'V'; 3L -> 'D'; 4L -> 'I'; 5L -> 'W'; 6L -> 'E'; 7L -> 'F'; else -> '?'
                }
                sb.append(m.txt(b, 1)).append(' ').append(m.lng(2) ?: 0L).append('/').append(m.lng(3) ?: 0L).append(' ')
                    .append(prio).append(' ').append(m.txt(b, 5)).append(": ").append(m.txt(b, 6)).append('\n')
            }
        }
        return sb.toString().take(40_000)
    }

    private fun appendBacktrace(sb: StringBuilder, b: ByteArray, thread: List<Field>, max: Int) {
        val frames = thread.flds(4).map { sub(b, it) }
        if (frames.isEmpty()) return
        sb.append("Backtrace:\n")
        for ((i, fr) in frames.take(max).withIndex()) {
            val relPc = fr.lng(1) ?: fr.lng(2) ?: 0L
            val file = fr.txt(b, 6).ifBlank { "<anonymous>" }
            val fn = fr.txt(b, 4)
            val off = fr.lng(5)
            sb.append("  #").append(i.toString().padStart(2, '0')).append(" pc ")
                .append(java.lang.Long.toHexString(relPc).padStart(16, '0')).append("  ").append(file)
            if (fn.isNotEmpty()) {
                sb.append(" (").append(fn)
                if (off != null && off != 0L) sb.append('+').append(off)
                sb.append(')')
            }
            fr.txt(b, 8).takeIf { it.isNotBlank() }?.let { sb.append(" (BuildId: ").append(it).append(')') }
            sb.append('\n')
        }
        if (frames.size > max) sb.append("  ... ").append(frames.size - max).append(" more frames\n")
    }
}
