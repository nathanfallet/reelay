package me.nathanfallet.reelay.domain.models.comments

/**
 * Text folding for comment keywords, in common code (no `java.text.Normalizer`): lowercase, accents
 * removed, ligatures spelled out. "Crème BRÛLÉE" and "creme brulee" fold to the same text.
 */
internal object KeywordText {

    /** Lowercase Latin letters with a diacritic, and their base letter at the same index. */
    private const val ACCENTED =
        "àáâãäåçèéêëìíîïñòóôõöùúûüýÿāăąćĉċčďēĕėęěĝğġģĥĩīĭįĵķĺļľńņňōŏőŕŗřśŝşšţťũūŭůűųŵŷźżžơưǎǐǒǔǖǘǚǜǟǡǧǩǫǭǰǵǹǻȁȃȅȇȉȋȍȏȑȓȕȗșțȟȧȩȫȭȯȱȳ" +
            "øđħłŀıŧ"
    private const val BASE =
        "aaaaaaceeeeiiiinooooouuuuyyaaaccccdeeeeegggghiiiijklllnnnooorrrssssttuuuuuuwyzzzouaiouuuuuaagkoojgnaaaeeiioorruusthaeooooy" +
            "odhllit"

    private val LIGATURES = mapOf('œ' to "oe", 'æ' to "ae", 'ß' to "ss", 'ĳ' to "ij")

    /** Folds [text]: lowercase, accents and combining marks removed, ligatures spelled out. */
    fun fold(text: String): String = buildString(text.length) {
        for (char in text.lowercase()) {
            if (char in '̀'..'ͯ') continue // combining diacritics (decomposed "é")
            val index = ACCENTED.indexOf(char)
            when {
                index >= 0 -> append(BASE[index])
                else -> append(LIGATURES[char] ?: char.toString())
            }
        }
    }

    /** The words of [text] once folded: runs of letters and digits; spaces, punctuation, # and emojis separate them. */
    fun words(text: String): List<String> {
        val words = mutableListOf<String>()
        val current = StringBuilder()
        for (char in fold(text)) {
            if (char.isLetterOrDigit()) current.append(char)
            else if (current.isNotEmpty()) {
                words += current.toString()
                current.clear()
            }
        }
        if (current.isNotEmpty()) words += current.toString()
        return words
    }

    /**
     * Whether two folded words are the same word, a final "s" or "x" aside on either side: "sauce" and
     * "sauces", "haricot" and "haricots", "jeu" and "jeux". The word without it keeps at least two letters.
     */
    fun sameWord(a: String, b: String): Boolean =
        a == b || isPluralOf(a, b) || isPluralOf(b, a)

    private fun isPluralOf(plural: String, singular: String): Boolean =
        singular.length >= 2 && plural.length == singular.length + 1 &&
            (plural.last() == 's' || plural.last() == 'x') && plural.startsWith(singular)

    init {
        check(ACCENTED.length == BASE.length) { "Accent table out of sync" }
    }

}
