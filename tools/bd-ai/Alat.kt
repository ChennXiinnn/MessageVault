import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdFeatures
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdInput
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdVerdict
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File

/**
 * Alat bantu pelatihan AI Penyaring BD (dijalankan di komputer, tidak ikut ke APK).
 *   ciri  <pesan.tsv> <keluaran.bin>  : kolom terakhir tiap baris = pesan ("\n" = baris baru); menulis nomor ciri tiap pesan
 *   token <pesan.tsv>                 : menampilkan hasil pembacaan kata, untuk diperiksa
 *   nilai <pesan.tsv>                 : menjalankan penyaring lengkap (aturan + AI) seperti di HP
 *   uji   <uji_manual.tsv> [kelompok] : membandingkan penyaring lengkap dengan jawaban di berkas ujian
 */
fun main(args: Array<String>) {
    val lines = File(args[1]).readLines().filter { it.isNotBlank() && !it.startsWith("# ") }
    when (args[0]) {
        "ciri" -> DataOutputStream(BufferedOutputStream(File(args[2]).outputStream(), 1 shl 20)).use { out ->
            out.writeInt(lines.size)
            for (line in lines) {
                val ids = BdFeatures.features(BdFeatures.prepare(line.substringAfterLast('\t').replace("\\n", "\n")))
                out.writeInt(ids.size)
                ids.forEach { out.writeInt(it) }
            }
        }
        "nilai" -> for (line in lines) {
            val r = BdFilter.classify(BdInput(line.substringAfterLast('\t').replace("\\n", "\n"), System.currentTimeMillis()))
            val tab = if (r.verdict == BdVerdict.OBROLAN) "-" else BdCategory.of(r.units, r.job, r.status).joinToString("+")
            println("${r.verdict}\t$tab\t${r.intent}\t${r.confidence}\t${line.substringAfterLast('\t').take(150)}\n\t\t${r.reasons.joinToString(" | ")}  ${r.flags}")
        }
        "uji" -> {
            var laporanLolos = 0; var laporan = 0; var laporanCek = 0; var laporanHilang = 0
            var bukan = 0; var bukanCek = 0; var bukanMasuk = 0
            for (line in lines) {
                val (group, answer, text) = line.split('\t', limit = 3)
                if (args.size > 2 && group !in args[2].split(',')) continue
                val expected = answer.split('/').any { BdIntent.valueOf(it).isReport }
                val both = answer.split('/').map { BdIntent.valueOf(it).isReport }.distinct().size > 1
                val r = BdFilter.classify(BdInput(text.replace("\\n", "\n"), System.currentTimeMillis()))
                if (expected) {
                    laporan++
                    when (r.verdict) { BdVerdict.LAPORAN -> laporanLolos++; BdVerdict.CEK -> laporanCek++; BdVerdict.OBROLAN -> laporanHilang++ }
                } else {
                    bukan++
                    when (r.verdict) { BdVerdict.LAPORAN -> bukanMasuk++; BdVerdict.CEK -> bukanCek++; BdVerdict.OBROLAN -> Unit }
                }
                val fine = both || r.verdict == (if (expected) BdVerdict.LAPORAN else BdVerdict.OBROLAN)
                if (!fine) println("${r.verdict} (harusnya $answer) ${r.intent} ${r.confidence}% | ${text.take(120)}  → ${r.reasons.joinToString(" | ").take(200)}")
            }
            println("laporan: $laporanLolos/$laporan langsung masuk, $laporanCek perlu cek, $laporanHilang hilang")
            println("bukan laporan: ${bukan - bukanCek - bukanMasuk}/$bukan disaring, $bukanCek perlu cek, $bukanMasuk salah masuk")
        }
        "token" -> for (line in lines) {
            val p = BdFeatures.prepare(line.substringAfterLast('\t').replace("\\n", "\n"))
            println(p.tokens.joinToString(" ") + "\t| " + line.take(110))
        }
    }
}
