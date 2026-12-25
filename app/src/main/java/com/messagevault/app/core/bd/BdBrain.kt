package com.messagevault.app.core.bd

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tanh

/** Maksud satu pesan menurut AI. Urutannya sama dengan keluaran model; enam yang pertama adalah laporan. */
enum class BdIntent(val label: String, val isReport: Boolean) {
    BD("laporan kerusakan (BD)", true),
    CONT("laporan masih dikerjakan (Continue)", true),
    RFU("laporan selesai/siap (RFU)", true),
    RUN("laporan masih running", true),
    SERV("laporan service", true),
    GREAS("laporan greasing/inspeksi", true),
    INFO("info operasional", false),
    HSE("keselamatan & disiplin", false),
    TUGAS("permintaan, jadwal, atau pertanyaan", false),
    OBROLAN("obrolan", false);

    /** Status dan pekerjaan sesudah pengguna memilih jenis ini untuk laporan yang tadinya [status] dan [job]. */
    fun applyTo(status: BdStatus, job: BdJob): Pair<BdStatus, BdJob> = when (this) {
        BD -> BdStatus.BD to BdJob.BREAKDOWN
        CONT -> BdStatus.CONTINUE to if (job == BdJob.GREASING || job == BdJob.INSPEKSI) BdJob.BREAKDOWN else job
        RFU -> BdStatus.RFU to BdJob.BREAKDOWN
        RUN -> BdStatus.RUNNING to BdJob.BREAKDOWN
        SERV -> (if (status == BdStatus.RUNNING || status == BdStatus.BELUM_TERTULIS) BdStatus.BD else status) to if (job.isScheduled && job != BdJob.GREASING && job != BdJob.INSPEKSI) job else BdJob.SERVICE
        GREAS -> BdStatus.RFU to if (job == BdJob.INSPEKSI) job else BdJob.GREASING
        else -> status to job
    }

    companion object {
        fun fromName(name: String?): BdIntent? = entries.firstOrNull { it.name == name }
    }
}

/** Pendapat AI atas satu pesan: peluang tiap maksud (jumlahnya 1). */
class BdOpinion(private val p: FloatArray) {
    /** Peluang pesan ini laporan (BD, Continue, RFU, running, service, atau greasing). */
    val report: Float = BdIntent.entries.filter { it.isReport }.map { p[it.ordinal] }.sum()

    /** Maksud yang paling mungkin di sisi yang menang (laporan atau bukan laporan). */
    val intent: BdIntent = BdIntent.entries.filter { it.isReport == (report >= 0.5f) }.maxBy { p[it.ordinal] }

    operator fun get(intent: BdIntent): Float = p[intent.ordinal]

    /** Seberapa yakin AI pada sisi yang menang, 50–99 (tidak pernah ditulis 100%). */
    val confidence: Int = (max(report, 1f - report) * 100).roundToInt().coerceIn(50, 99)

    /** Status unit menurut makna kalimat; null bila AI tidak cukup yakin membedakannya. */
    fun status(minShare: Float = 0.6f): BdStatus? {
        val parts = listOf(BdIntent.BD to BdStatus.BD, BdIntent.CONT to BdStatus.CONTINUE, BdIntent.RFU to BdStatus.RFU, BdIntent.RUN to BdStatus.RUNNING)
        val total = parts.map { p[it.first.ordinal] }.sum()
        if (total < 0.25f) return null
        val (best, status) = parts.maxBy { p[it.first.ordinal] }
        return status.takeIf { p[best.ordinal] / total >= minShare }
    }
}

/**
 * AI Penyaring BD: jaringan saraf kecil yang berjalan sepenuhnya di HP (tanpa internet, tanpa layanan luar).
 *
 * Dilatih dengan ratusan ribu kalimat buatan di tools/bd-ai, bukan dari pesan siapa pun. Modelnya berkas
 * `bd_ai/model.bin` (±0,8 MB) di dalam aplikasi: vektor ciri dijumlahkan → tanh → 32 neuron → 10 maksud.
 */
object BdBrain {
    /** Naikkan setiap kali model, ciri, atau aturan gabungannya berubah: laporan yang belum diputuskan dinilai ulang. */
    const val VERSION = 4

    private const val RESOURCE = "/bd_ai/model.bin"

    private class Model(
        val k: Int, val h: Int, val c: Int, val scale: Float, val e: ByteArray,
        val b0: FloatArray, val w1: FloatArray, val b1: FloatArray, val w2: FloatArray, val b2: FloatArray
    )

    private val model: Model? by lazy { runCatching { load() }.getOrNull() }

    /** False bila berkas model tidak terbaca; penyaring lalu memakai aturan saja. */
    val available: Boolean get() = model != null

    private fun load(): Model {
        val bytes = checkNotNull(BdBrain::class.java.getResourceAsStream(RESOURCE)) { "model AI tidak ada" }.use { it.readBytes() }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        check(ByteArray(4).also { b.get(it) }.toString(Charsets.US_ASCII) == "BDAI" && b.int == 1) { "format model tidak dikenal" }
        val dim = b.int
        val k = b.int
        val h = b.int
        val c = b.int
        check(dim == BdFeatures.DIM && c == BdIntent.entries.size) { "model tidak cocok dengan aplikasi" }
        val scale = b.float
        val e = ByteArray(dim * k).also { b.get(it) }
        fun floats(n: Int) = FloatArray(n) { b.float }
        return Model(k, h, c, scale, e, floats(k), floats(k * h), floats(h), floats(h * c), floats(c)).also { check(!b.hasRemaining()) }
    }

    fun read(text: String?, extraUnitPrefixes: Collection<String> = emptyList(), skill: BdSkill? = null): BdOpinion? =
        read(BdFeatures.prepare(text, extraUnitPrefixes), skill)

    fun read(prepared: BdFeatures.Prepared, skill: BdSkill? = null): BdOpinion? {
        val ids = BdFeatures.features(prepared)
        val p = base(ids) ?: return null
        return BdOpinion(if (skill == null || skill.intent.isEmpty()) p else adjust(p, ids, skill.intent))
    }

    /** Pendapat model bawaan digeser oleh hasil belajar di HP ini; ciri yang tidak pernah dilatih tidak mengubah apa-apa. */
    internal fun adjust(p: FloatArray, ids: IntArray, rows: Map<Int, FloatArray>): FloatArray {
        val z = DoubleArray(p.size) { kotlin.math.ln(max(p[it], 1e-7f)).toDouble() }
        val f = 1.0 / sqrt(max(ids.size, 1).toDouble())
        for (id in ids) rows[id]?.let { row -> for (c in z.indices) z[c] += row[c] * f }
        val top = z.max()
        var sum = 0.0
        for (c in z.indices) {
            z[c] = exp(z[c] - top)
            sum += z[c]
        }
        return FloatArray(p.size) { (z[it] / sum).toFloat() }
    }

    /** Peluang tiap maksud menurut model bawaan. */
    internal fun base(ids: IntArray): FloatArray? {
        val m = model ?: return null
        val z = FloatArray(m.k)
        for (id in ids) {
            var at = id * m.k
            for (j in 0 until m.k) z[j] += m.e[at++].toFloat()
        }
        val f = m.scale / sqrt(max(ids.size, 1).toFloat())
        for (j in 0 until m.k) z[j] = tanh(z[j] * f + m.b0[j])
        val r = FloatArray(m.h) { n ->
            var s = m.b1[n]
            for (j in 0 until m.k) s += z[j] * m.w1[j * m.h + n]
            max(s, 0f)
        }
        val o = FloatArray(m.c) { n ->
            var s = m.b2[n]
            for (j in 0 until m.h) s += r[j] * m.w2[j * m.c + n]
            s
        }
        val top = o.max()
        var sum = 0f
        for (n in o.indices) {
            o[n] = exp(o[n] - top)
            sum += o[n]
        }
        for (n in o.indices) o[n] /= sum
        return o
    }

    /**
     * Kata yang paling menentukan: tiap kata dicoba dihilangkan, lalu dilihat seberapa banyak keyakinan AI turun.
     * Dipakai untuk menjelaskan keputusan, bukan untuk memutuskan.
     */
    fun keywords(prepared: BdFeatures.Prepared, opinion: BdOpinion, limit: Int = 3, skill: BdSkill? = null): List<String> {
        val report = opinion.report >= 0.5f
        val base = logit(opinion.report)
        return prepared.tokens.indices
            .filter { i -> prepared.surface[i].length > 1 && !prepared.tokens[i].startsWith("#") && meaningful(prepared.tokens[i]) }
            .take(60)
            .mapNotNull { i ->
                val without = read(prepared.without(i), skill) ?: return@mapNotNull null
                val drop = if (report) base - logit(without.report) else logit(without.report) - base
                (prepared.surface[i] to drop).takeIf { drop > 0.15f }
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()
            .take(limit)
    }

    /** Kata sambung dan sebutan orang ("di", "ya", "pak") tidak menjelaskan apa-apa bagi pengguna. */
    private fun meaningful(token: String): Boolean {
        val groups = BdLexicon.groupsOf(token)
        return if (groups.isEmpty()) !BdLexicon.isKnown(token) else groups.any { it != BdLexicon.Group.ORANG }
    }

    private fun logit(p: Float): Float {
        val q = p.coerceIn(1e-5f, 1f - 1e-5f)
        return kotlin.math.ln(q / (1f - q))
    }
}
