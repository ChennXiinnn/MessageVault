package com.messagevault.app.core.otak

/**
 * Bentuk satu berkas bagian otak: kepala sepanjang [HEAD] berupa tulisan biasa, lalu isinya apa adanya. Bagian dikenali dari kepalanya, bukan dari nama
 * berkasnya, karena peramban dan WhatsApp suka mengganti nama.
 */
object OtakPart {
    const val HEAD = 4096
    const val MIME = "application/octet-stream"
    private const val MAGIC = "MVOTAK1\n"

    class Head(val id: String, val part: Int, val of: Int, val size: Long)

    fun head(model: OtakModel, part: Int): ByteArray {
        val text = MAGIC + "otak=${model.id}\nbagian=$part\ndari=${model.parts.size}\nukuran=${model.size}\nsidik=${model.parts[part - 1]}\n\n" +
            "Bagian $part dari ${model.parts.size} untuk ${model.title}, otak asisten MessageVault.\nBuka MessageVault > Lainnya > Otak asisten > Pasang dari berkas, lalu pilih semua bagiannya.\n${model.origin}\n"
        return text.toByteArray(Charsets.UTF_8).copyOf(HEAD)
    }

    /** Null bila [bytes] bukan awal berkas bagian otak. */
    fun read(bytes: ByteArray): Head? {
        if (bytes.size < HEAD || !bytes.copyOf(MAGIC.length).contentEquals(MAGIC.toByteArray(Charsets.US_ASCII))) return null
        val end = bytes.indexOf(0).let { if (it < 0) bytes.size else it }
        val value = String(bytes, 0, end, Charsets.UTF_8).lineSequence().drop(1).takeWhile { it.isNotEmpty() }.associate { it.substringBefore('=') to it.substringAfter('=', "") }
        return Head(value["otak"] ?: return null, value["bagian"]?.toIntOrNull() ?: return null, value["dari"]?.toIntOrNull() ?: return null, value["ukuran"]?.toLongOrNull() ?: return null)
    }
}
