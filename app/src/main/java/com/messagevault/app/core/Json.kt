package com.messagevault.app.core

/**
 * Pembaca dan penulis JSON kecil, untuk berkas yang dipilih pengguna (data Base Control) dan bekal aplikasi yang dibagikan. Hasil bacaannya
 * Map, List, String, Double, Boolean, atau null.
 * Kotlin murni supaya bisa diuji tanpa Android, dan menolak berkas yang rusak dengan pesan yang jelas.
 */
object Json {
    class Invalid(message: String) : Exception(message)

    fun parse(text: String): Any? {
        val r = Reader(text)
        r.space()
        val v = r.value(0)
        r.space()
        if (r.at < text.length) r.fail("ada teks sesudah akhir data")
        return v
    }

    /** Kebalikan [parse]: Map, Iterable, String, angka, Boolean, atau null. */
    fun write(value: Any?): String = StringBuilder().also { put(it, value) }.toString()

    private fun put(b: StringBuilder, v: Any?) {
        when (v) {
            null -> b.append("null")
            is Map<*, *> -> {
                b.append('{')
                v.entries.forEachIndexed { i, (k, x) ->
                    if (i > 0) b.append(',')
                    quote(b, k.toString())
                    b.append(':')
                    put(b, x)
                }
                b.append('}')
            }
            is Iterable<*> -> {
                b.append('[')
                v.forEachIndexed { i, x ->
                    if (i > 0) b.append(',')
                    put(b, x)
                }
                b.append(']')
            }
            is Boolean, is Number -> b.append(v)
            else -> quote(b, v.toString())
        }
    }

    private fun quote(b: StringBuilder, s: String) {
        b.append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> b.append('\\').append(c)
            c == '\n' -> b.append("\\n")
            c < ' ' || c == '\u2028' || c == '\u2029' -> b.append("\\u%04x".format(c.code))
            else -> b.append(c)
        }
        b.append('"')
    }

    private class Reader(val s: String) {
        var at = if (s.startsWith('\uFEFF')) 1 else 0

        fun fail(why: String): Nothing = throw Invalid("Berkas JSON rusak di posisi $at: $why")

        fun space() {
            while (at < s.length && s[at].let { it == ' ' || it == '\n' || it == '\r' || it == '\t' }) at++
        }

        fun value(depth: Int): Any? {
            if (depth > 64) fail("terlalu dalam")
            if (at >= s.length) fail("berakhir terlalu cepat")
            return when (val c = s[at]) {
                '{' -> obj(depth)
                '[' -> list(depth)
                '"' -> string()
                't' -> word("true", true)
                'f' -> word("false", false)
                'n' -> word("null", null)
                else -> if (c == '-' || c in '0'..'9') number() else fail("huruf '$c' tidak terduga")
            }
        }

        private fun word(w: String, v: Any?): Any? {
            if (!s.startsWith(w, at)) fail("kata tidak dikenal")
            at += w.length
            return v
        }

        private fun number(): Double {
            val from = at
            while (at < s.length && (s[at] in '0'..'9' || s[at] in "+-.eE")) at++
            return s.substring(from, at).toDoubleOrNull() ?: fail("angka tidak sah")
        }

        private fun string(): String {
            at++
            val b = StringBuilder()
            while (true) {
                if (at >= s.length) fail("tanda kutip tidak ditutup")
                when (val c = s[at++]) {
                    '"' -> return b.toString()
                    '\\' -> {
                        if (at >= s.length) fail("tanda kutip tidak ditutup")
                        when (val e = s[at++]) {
                            '"', '\\', '/' -> b.append(e)
                            'n' -> b.append('\n')
                            'r' -> b.append('\r')
                            't' -> b.append('\t')
                            'b' -> b.append('\b')
                            'f' -> b.append('\u000C')
                            'u' -> {
                                val code = if (at + 4 <= s.length) s.substring(at, at + 4).toIntOrNull(16) else null
                                b.append((code ?: fail("kode huruf tidak sah")).toChar())
                                at += 4
                            }
                            else -> fail("tanda \\$e tidak dikenal")
                        }
                    }
                    else -> b.append(c)
                }
            }
        }

        private fun obj(depth: Int): Map<String, Any?> {
            at++
            val out = LinkedHashMap<String, Any?>()
            space()
            if (at < s.length && s[at] == '}') { at++; return out }
            while (true) {
                space()
                if (at >= s.length || s[at] != '"') fail("nama isian diharapkan")
                val key = string()
                space()
                if (at >= s.length || s[at] != ':') fail("tanda ':' diharapkan")
                at++
                space()
                out[key] = value(depth + 1)
                space()
                when (if (at < s.length) s[at++] else ' ') {
                    ',' -> Unit
                    '}' -> return out
                    else -> fail("tanda ',' atau '}' diharapkan")
                }
            }
        }

        private fun list(depth: Int): List<Any?> {
            at++
            val out = ArrayList<Any?>()
            space()
            if (at < s.length && s[at] == ']') { at++; return out }
            while (true) {
                space()
                out += value(depth + 1)
                space()
                when (if (at < s.length) s[at++] else ' ') {
                    ',' -> Unit
                    ']' -> return out
                    else -> fail("tanda ',' atau ']' diharapkan")
                }
            }
        }
    }
}
