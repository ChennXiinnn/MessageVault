package com.messagevault.app.core.bd

import java.util.Locale

/**
 * Pertanyaan yang dijawab dari pengetahuan Base Control, bukan dari laporan: "komponen untuk rem blong?", "komponen DT 901?",
 * "siapa Dimas?". Null bila pertanyaannya bukan tentang itu; [BdAsk] yang menjawabnya.
 */
object BkAsk {
    const val EXAMPLE = "Komponen untuk rem blong?"

    private val COMPONENT = Regex("\\b(komponen|component|komponennya|major|sub ?component|reason|desc ?code|kode ?bd)\\b")
    private val NOISE = Regex(
        "\\b(komponen|component|komponennya|major|sub|reason|desc|code|kode|bd|apa|apakah|untuk|dari|saran|sarannya|input|inputnya|masuk|kemana|ke|mana|yang|kalau|bila|jika|problem|problemnya|laporan|unit|nya|itu|cocok|tepat|benar|sih|ya)\\b"
    )
    private val WHO = Regex("^\\s*siapa(?:kah)?\\s+(?:itu\\s+|nama\\s+)?(.+?)\\s*\\??\\s*$")
    private val NOT_NAME = setOf("mekanik", "mekaniknya", "yang", "pengirim", "operator", "saja", "aja", "kerja", "mengerjakan", "pelapor")

    fun answer(question: String, k: BdKnowledge, components: BdComponents?, records: List<BdRecord>, prefixes: Collection<String> = emptyList()): AskAnswer? {
        val q = question.lowercase(Locale.ROOT).trim()
        if (COMPONENT.containsMatchIn(q)) return component(question, q, components ?: return null, records, prefixes)
        val name = WHO.find(q)?.groupValues?.get(1) ?: return null
        if (name.split(' ').any { it in NOT_NAME } || name.any { it.isDigit() }) return null
        return person(name, k)
    }

    private fun component(question: String, q: String, components: BdComponents, records: List<BdRecord>, prefixes: Collection<String>): AskAnswer? {
        val code = BdTokens.split(BdText.of(question), prefixes).firstOrNull { it.kind == BdTokenKind.UNIT }?.let { BdFilter.unitCodeOf(it.text, prefixes) }
        val record = code?.let { c -> records.filter { it.unit == c && !it.check && (it.problem != null || it.action != null) }.maxByOrNull { it.sentAt } }
        if (code != null && record == null) return AskAnswer("Belum ada laporan $code yang problemnya tertulis.", suggestions = listOf(EXAMPLE))
        val problem = record?.problem ?: q.replace(NOISE, " ").replace(Regex("[?!\"]"), " ").replace(Regex("\\s+"), " ").trim()
        if (record == null && problem.length < 3) return AskAnswer("Tulis problemnya juga, misalnya \"$EXAMPLE\"", suggestions = listOf(EXAMPLE))
        val advice = components.advise(problem, record?.action, code?.substringBeforeLast('-'), record?.job ?: BdJob.BREAKDOWN, record?.waiting) ?: return null
        return AskAnswer(
            listOfNotNull(
                (code?.let { "$it, " } ?: "") + (problem ?: record?.action) + ":",
                "Major Component: ${advice.major}", "Sub Component: ${advice.sub}", "Reason: ${advice.reason}", advice.code?.let { "Code: ${it.code} (${it.label})" },
                "Yakin ${advice.confidence.label.lowercase(Locale.ROOT)}. " + advice.why.joinToString(" "),
                advice.options.takeIf { it.isNotEmpty() && !advice.ready }?.joinToString(", ", prefix = "Kemungkinan lain: ", postfix = ".") { it.major }
            ).joinToString("\n"),
            suggestions = listOfNotNull(code?.let { "$it kenapa?" }, "Unit apa yang masih BD?")
        )
    }

    private fun person(name: String, k: BdKnowledge): AskAnswer? {
        val n = k.name(name)
        val people = if (n.state == BkName.State.PILIH) n.options else listOfNotNull(n.person) + n.options
        if (people.isEmpty()) return if (k.people.isEmpty()) null else AskAnswer("Tidak ada \"$name\" di daftar man power.")
        val shown = people.distinct().take(6)
        return AskAnswer(
            (if (n.state == BkName.State.PILIH && n.note != null) n.note.replaceFirstChar { it.uppercase() } + ":\n" else "") +
                shown.joinToString("\n") { p -> "${p.name}: ${p.job}, ${p.place}" + if (p.mechanic) "" else " (bukan mekanik)" }
        )
    }
}
