import com.messagevault.app.core.bd.BdCategory
import com.messagevault.app.core.bd.BdFeatures
import com.messagevault.app.core.bd.BdFilter
import com.messagevault.app.core.bd.BdInput
import com.messagevault.app.core.bd.BdExample
import com.messagevault.app.core.bd.BdFieldExample
import com.messagevault.app.core.bd.BdIntent
import com.messagevault.app.core.bd.BdLearner
import com.messagevault.app.core.bd.BdLexicon
import com.messagevault.app.core.bd.BdPart
import com.messagevault.app.core.bd.BdReader
import com.messagevault.app.core.bd.BdTag
import com.messagevault.app.core.bd.BdTagger
import com.messagevault.app.core.bd.BdText
import com.messagevault.app.core.bd.BdTokenKind
import com.messagevault.app.core.bd.BdTokens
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
 *   isian <isian.tsv> <keluaran.bin>  : pesan bertanda peran (buat_isian.py) → ciri dan jawaban tiap kata, untuk latih_isian.c
 *   baca  <pesan.tsv>                 : menampilkan peran tiap kata menurut pembaca isian
 *   lembar <pesan.tsv>                : menampilkan lembar laporan lengkap seperti di aplikasi
 *   belajar <koreksi.tsv>             : mencoba belajar di HP; baris "1<TAB>pesan" / "0<TAB>pesan" / "PROBLEM<TAB>nilai<TAB>pesan"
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
        "isian" -> DataOutputStream(BufferedOutputStream(File(args[2]).outputStream(), 1 shl 20)).use { out ->
            out.writeInt(lines.size)
            for (line in lines) {
                val complete = line.startsWith('\uE010')
                val (text, roles) = unmark(line.removePrefix("\uE010").replace("\\n", "\n"))
                val bd = BdText.of(text)
                val tokens = BdTokens.split(bd)
                val features = BdTagger.features(tokens)
                out.writeInt(tokens.size)
                tokens.forEachIndexed { i, t ->
                    val role = roles[bd.range(t.start, t.end).first]
                    // Kata kerusakan/komponen/pekerjaan di luar isian tidak dinilai: templat lama memang tidak menandainya.
                    val vague = !complete && t.kind == BdTokenKind.WORD && t.groups.any { it == BdLexicon.Group.RUSAK || it == BdLexicon.Group.KOMPONEN || it == BdLexicon.Group.KERJA }
                    val label = when {
                        role in 1..6 -> role
                        role == 7 || vague -> -1
                        else -> 0
                    }
                    out.writeInt(label)
                    out.writeInt(features[i].size)
                    features[i].forEach { out.writeInt(it) }
                }
            }
        }
        "belajar" -> {
            val rows = lines.map { l -> l.split('\t').map { it.replace("\\n", "\n") } }
            val answers = rows.filter { it.size == 2 }.mapIndexed { i, r -> BdExample(r[1], r[0] == "1", at = i.toLong()) }
            val fields = rows.filter { it.size == 3 }.map { r -> BdFieldExample(r[2], BdPart.valueOf(r[0]), r[1]) }
            val t0 = System.currentTimeMillis()
            val t = BdLearner.train(answers, fields)
            println("${t.note} [${System.currentTimeMillis() - t0} ms]")
            println("contoh ${t.own}: ${t.ownBefore} → ${t.ownAfter} | ujian ${t.exam}: ${t.examBefore} → ${t.examAfter} | isian ${t.fields}: ${t.fieldsBefore} → ${t.fieldsAfter} | ukuran ${t.skill?.size} (${t.skill?.encode()?.size} byte)")
        }
        "lembar" -> for (line in lines) {
            val text = line.substringAfterLast('\t').replace("\\n", "\n")
            val r = BdFilter.classify(BdInput(text, System.currentTimeMillis()))
            println("\n=== " + text.replace("\n", " / ").take(150) + "  [" + r.verdict + "]")
            for (sheet in BdReader.read(text, r.units, r.job, r.status, r.shiftDate, r.shift)) {
                for (e in sheet.entries) println("   %-9s %-55s %s %d%% %s".format(e.part.label, e.value.replace("\n", " / "), e.origin, e.confidence, e.note ?: ""))
                println("   belum tertulis: " + sheet.missing.joinToString { it.label })
            }
        }
        "baca" -> for (line in lines) {
            val text = line.substringAfterLast('\t').replace("\\n", "\n")
            val bd = BdText.of(text)
            val r = BdTagger.tag(BdTokens.split(bd)) ?: error("model tidak ada")
            println(text.replace("\n", " / ").take(170))
            var i = 0
            while (i < r.tags.size) {
                var j = i
                while (j < r.tags.size && r.tags[j] == r.tags[i]) j++
                if (r.tags[i] != BdTag.LAIN) println("    %-9s %s  (%d%%)".format(r.tags[i], bd.slice(r.tokens[i].start, r.tokens[j - 1].end).replace("\n", " / "), (r.confidence.slice(i until j).min() * 100).toInt()))
                i = j
            }
        }
        "token" -> for (line in lines) {
            val p = BdFeatures.prepare(line.substringAfterLast('\t').replace("\\n", "\n"))
            println(p.tokens.joinToString(" ") + "\t| " + line.take(110))
        }
    }
}

/** Membuang tanda peran (\uE001–\uE007 … \uE000) dan mencatat peran tiap hurufnya; tanda terluar yang berlaku. */
private fun unmark(line: String): Pair<String, IntArray> {
    val text = StringBuilder()
    val roles = ArrayList<Int>()
    val stack = ArrayDeque<Int>()
    for (c in line) when (c) {
        in '\uE001'..'\uE007' -> stack.addLast(c - '\uE000')
        '\uE000' -> stack.removeLastOrNull()
        else -> {
            text.append(c)
            roles += stack.firstOrNull() ?: 0
        }
    }
    return text.toString() to roles.toIntArray()
}
