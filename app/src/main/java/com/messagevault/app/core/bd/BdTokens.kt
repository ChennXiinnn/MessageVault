package com.messagevault.app.core.bd

import com.messagevault.app.core.WhatsAppCopyParser
import java.text.Normalizer

/**
 * Teks yang sudah dirapikan (huruf kecil, tanpa emoji dan tanda tebal) beserta letak tiap hurufnya di teks asli,
 * supaya isian yang dibaca selalu kutipan persis dari pesannya.
 */
class BdText private constructor(val original: String, val norm: String, private val starts: IntArray, private val ends: IntArray) {

    /** Potongan teks asli untuk [from] until [to] di [norm]; tanda *_~ dan spasi di tepinya dibuang. */
    fun slice(from: Int, to: Int): String {
        if (from >= to) return ""
        return original.substring(starts[from], ends[to - 1]).replace(MARKS, "").replace(SPACES, " ").trim()
    }

    /** Letak potongan itu di teks asli (untuk disorot). */
    fun range(from: Int, to: Int): IntRange = starts[from] until ends[to - 1]

    companion object {
        private val MARKS = Regex("[*_~]")
        private val SPACES = Regex("[ \\u00A0]{2,}")

        fun of(original: String): BdText {
            val text = WhatsAppCopyParser.blankHeaders(original)
            val sb = StringBuilder(text.length)
            val starts = ArrayList<Int>(text.length)
            val ends = ArrayList<Int>(text.length)
            fun put(c: Char, from: Int, to: Int) {
                sb.append(c)
                starts += from
                ends += to
            }
            var i = 0
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val end = i + Character.charCount(cp)
                when {
                    cp < 128 -> {
                        val c = cp.toChar()
                        when (c) {
                            '\r', '*', '_', '~' -> Unit
                            '\t' -> put(' ', i, end)
                            else -> put(c.lowercaseChar(), i, end)
                        }
                    }
                    BdFilter.isInvisible(cp) -> Unit
                    BdFilter.isSpecialSpace(cp) || BdFilter.isEmoji(cp) -> put(' ', i, end)
                    else -> for (c in Normalizer.normalize(String(Character.toChars(cp)), Normalizer.Form.NFKC)) put(c.lowercaseChar(), i, end)
                }
                i = end
            }
            BdFilter.secondTimeLabels(sb).forEach { sb.setCharAt(it, '\n') }
            return BdText(original, sb.toString(), starts.toIntArray(), ends.toIntArray())
        }
    }
}

enum class BdTokenKind { LINE, UNIT, TIME, DATE, METER, NUMBER, MENTION, LINK, WORD, MARK }

/** Satu kata atau penanda. [start]–[end] menunjuk ke [BdText.norm]. */
class BdToken(val kind: BdTokenKind, val text: String, val start: Int, val end: Int) {
    /** Kata baku ("gnti" → "ganti"), atau penanda umum untuk unit, jam, dan angka. */
    val key: String = when (kind) {
        BdTokenKind.WORD -> BdLexicon.canonical(text)
        BdTokenKind.LINE -> "#nl"
        BdTokenKind.UNIT -> "#u"
        BdTokenKind.TIME -> "#j"
        BdTokenKind.DATE -> "#tgl"
        BdTokenKind.METER -> "#hm"
        BdTokenKind.NUMBER -> if (text.length <= 2) "#d" else "#n"
        BdTokenKind.MENTION -> "#org"
        BdTokenKind.LINK -> "#tautan"
        BdTokenKind.MARK -> text
    }
    val groups: Set<BdLexicon.Group> = if (kind == BdTokenKind.WORD) BdLexicon.groupsOf(key) else emptySet()
    val isWord: Boolean get() = kind == BdTokenKind.WORD
}

object BdTokens {
    private const val MAX = 220

    private val MENTION = Regex("@[\\u2066-\\u2068]?\\s?~?\\s?(\\+?\\d[\\d\\s-]{6,}\\d|[\\p{L}\\d_.]+)")
    private val LINK = Regex("(https?://|www\\.)\\S+")
    private val METER = Regex("(hm|hour\\s*meter|hourmeter|odometer|odo)\\b\\s*(?:/\\s*km\\b)?\\s*[:=.]?\\s*(\\d{3,6}(?:[.,]\\d{1,2})?)(?![\\d:])")
    private val DATE_NUM = Regex("\\d{1,2}\\s?[-/.]\\s?\\d{1,2}\\s?[-/.]\\s?(?:20)?\\d{2}(?!\\d)")
    private val DATE_TXT = Regex("\\d{1,2}\\s+(?:jan|feb|peb|mar|apr|mei|may|jun|jul|agu|agt|aug|sep|okt|oct|nov|nop|des|dec)[a-z]*\\.?,?(?:\\s+(?:20)?\\d{2}(?!\\d))?")
    private val TIME = Regex("([01]?\\d|2[0-4])[.:;]([0-5]\\d)(?![\\d]|[.:/]\\d)")
    private val NUMBER = Regex("\\d+(?:[.,]\\d+)*")
    private val SHORT = Regex("(?:w/p|b/d|t/m|p2h|p5m|r\\.f\\.u)(?![a-z0-9])")
    private val WORD = Regex("\\p{L}+(?:'\\p{L}+)*")

    fun split(text: BdText, extraUnitPrefixes: Collection<String> = emptyList()): List<BdToken> {
        val s = text.norm
        val unit = BdFilter.unitPatternFor(extraUnitPrefixes)
        val out = ArrayList<BdToken>()
        var i = 0
        while (i < s.length && out.size < MAX) {
            val c = s[i]
            if (c == ' ') {
                i++
                continue
            }
            val fresh = i == 0 || !s[i - 1].isLetterOrDigit()
            var kind = BdTokenKind.MARK
            var m: MatchResult? = null
            fun attempt(k: BdTokenKind, r: Regex): Boolean {
                val found = r.matchAt(s, i) ?: return false
                kind = k
                m = found
                return true
            }
            when {
                c == '\n' -> kind = BdTokenKind.LINE
                c == '@' -> attempt(BdTokenKind.MENTION, MENTION)
                c.isDigit() -> (fresh && (attempt(BdTokenKind.DATE, DATE_NUM) || attempt(BdTokenKind.DATE, DATE_TXT) || attempt(BdTokenKind.TIME, TIME))) || attempt(BdTokenKind.NUMBER, NUMBER)
                c.isLetter() -> (fresh && (attempt(BdTokenKind.LINK, LINK) || attempt(BdTokenKind.METER, METER) || attempt(BdTokenKind.UNIT, unit) || attempt(BdTokenKind.WORD, SHORT))) ||
                    attempt(BdTokenKind.WORD, WORD)
            }
            val end = m?.range?.last?.plus(1) ?: (i + 1)
            // Baris kosong berurutan cukup dihitung sekali.
            if (kind != BdTokenKind.LINE || (out.isNotEmpty() && out.last().kind != BdTokenKind.LINE)) out += BdToken(kind, s.substring(i, end), i, end)
            i = end
        }
        while (out.isNotEmpty() && out.last().kind == BdTokenKind.LINE) out.removeAt(out.size - 1)
        return out
    }

    /** Angka HM dari penanda METER ("hm 14023.8" → 14023.8). */
    fun meterValue(token: BdToken): String? = METER.find(token.text)?.groupValues?.get(2)
}
