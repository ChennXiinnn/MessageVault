package com.messagevault.app.core.bd

/**
 * Contoh tulisan beserta jawaban mesin website (`ejaan.tsv`, ditulis `tools/build-ejaan.mjs --contoh` di proyek website). HP harus menjawab sama persis,
 * di JVM maupun di Android yang mesin polanya berbeda.
 */
object EjaanBersama {
    private fun plain(s: String) = s.replace("\\n", "\n")

    /** Baris yang jawabannya berbeda dari website; kosong bila semuanya sama. */
    fun wrong(): List<String> {
        val lines = checkNotNull(EjaanBersama::class.java.getResourceAsStream("/ejaan.tsv")).use { it.readBytes().toString(Charsets.UTF_8) }.trimEnd('\n').split('\n')
        check(lines.size > 900) { "contoh ejaan tidak terbaca: ${lines.size}" }
        return lines.mapNotNull { line ->
            val (kind, mark, input, output, changes, doubts) = line.split('\t')
            val text = plain(input)
            val got = when (kind) {
                "ejaan" -> BdSpelling.fix(text, track = mark == "track").let { r ->
                    Triple(r.text, r.changes.joinToString("|") { "${it.from}=${it.to}" }, r.doubts.joinToString("|") { (w, l) -> "$w=${l.joinToString("/")}" })
                }
                "ban" -> BdSpelling.tyre(text).let { r -> Triple(r.text, r.short.orEmpty(), "") }.also { if (BdSpelling.tyre(text).noPosition != (mark == "kosong")) return@mapNotNull "$input: posisi" }
                else -> Triple(BdSpelling.open(text), "", "")
            }
            val want = Triple(plain(output), changes, doubts)
            if (got == want) null else "$kind $mark \"$input\": $got, website $want"
        }
    }

    private operator fun <T> List<T>.component6(): T = get(5)
}
