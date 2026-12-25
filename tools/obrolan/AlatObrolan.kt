import com.messagevault.app.core.chat.ChatBrain
import com.messagevault.app.core.chat.ChatFeatures
import com.messagevault.app.core.chat.ChatWords
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Alat bantu pelatihan pengenal maksud obrolan (dijalankan di komputer, tidak ikut ke APK).
 *   ciri <kalimat.tsv> <keluaran.bin> : kolom terakhir = kalimat ("\n" = baris baru); menulis nomor ciri tiap kalimat
 *   kata <kalimat.tsv>                : hasil pembacaan kata
 *   uji  <uji_obrolan.tsv>            : maksud<TAB>kalimat; "A/B" = keduanya boleh
 */
fun main(args: Array<String>) {
    val lines = File(args[1]).readLines().filter { it.isNotBlank() && !it.startsWith("# ") }
    fun text(line: String) = ChatWords.read(line.substringAfterLast('\t').replace("\\n", "\n"))
    when (args[0]) {
        "ciri" -> DataOutputStream(BufferedOutputStream(File(args[2]).outputStream(), 1 shl 20)).use { out ->
            out.writeInt(lines.size)
            for (line in lines) {
                val ids = ChatFeatures.of(text(line))
                out.writeInt(ids.size)
                ids.forEach { out.writeInt(it) }
            }
        }
        "kata" -> for (line in lines) println("${text(line).plain}   <- ${line.substringAfterLast('\t')}")
        "uji" -> {
            var right = 0
            var near = 0
            for (line in lines) {
                val (want, sentence) = line.split('\t', limit = 2)
                val ok = want.split('/')
                val g = ChatBrain.guess(ChatWords.read(sentence.replace("\\n", "\n")))!!
                val fine = g.best.name in ok
                if (fine) right++
                if (g.ranked.take(3).any { it.first.name in ok }) near++
                if (!fine || g.share < 0.5f) println("${if (fine) "ragu " else "SALAH"} harusnya $want | ${g.ranked.take(3).joinToString { "${it.first} ${"%.2f".format(it.second)}" }} | $sentence")
            }
            println("benar $right dari ${lines.size}, ada di tiga teratas $near")
        }
    }
}
