package com.messagevault.app.core.bd

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * Kemampuan yang dipelajari di HP ini: penyesuaian kecil di atas model bawaan, hasil latihan dari koreksi pengguna
 * ([BdLearner]). Model bawaannya tidak pernah diubah, jadi kemampuan ini selalu bisa dikembalikan atau dihapus.
 */
class BdSkill(
    /** Nomor ciri → penyesuaian untuk tiap maksud ([BdIntent]). */
    val intent: Map<Int, FloatArray>,
    /** Nomor ciri → penyesuaian untuk tiap peran kata ([BdTag]). */
    val tags: Map<Int, FloatArray>
) {
    fun intentRow(feature: Int): FloatArray? = intent[feature]
    fun tagRow(feature: Int): FloatArray? = tags[feature]

    val size: Int get() = intent.size + tags.size

    fun encode(): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(MAGIC)
            for ((map, width) in listOf(intent to BdIntent.entries.size, tags to BdTagger.TAGS)) {
                out.writeInt(map.size)
                out.writeInt(width)
                for ((id, row) in map.toSortedMap()) {
                    out.writeShort(id)
                    row.forEach { out.writeFloat(it) }
                }
            }
        }
        return bytes.toByteArray()
    }

    companion object {
        private const val MAGIC = 0x42445331

        /** Null bila bukan berkas kemampuan yang cocok dengan versi aplikasi ini. */
        fun decode(bytes: ByteArray): BdSkill? = runCatching {
            DataInputStream(ByteArrayInputStream(bytes)).use { inp ->
                check(inp.readInt() == MAGIC)
                fun map(width: Int): Map<Int, FloatArray> {
                    val n = inp.readInt()
                    check(n in 0..BdTagger.DIM && inp.readInt() == width)
                    return HashMap<Int, FloatArray>(n * 2).apply { repeat(n) { put(inp.readUnsignedShort(), FloatArray(width) { inp.readFloat() }) } }
                }
                BdSkill(map(BdIntent.entries.size), map(BdTagger.TAGS))
            }
        }.getOrNull()
    }
}
