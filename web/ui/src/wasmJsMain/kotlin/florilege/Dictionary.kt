package co.milcent.florilege

/** The words of the application in one language, taken from those of Android. */
internal class Dictionary private constructor(
    private val language: String,
    private val words: Map<Int, List<Pair<String, String>>>,
) {
    fun text(
        id: Int,
        values: Array<out Any>,
    ) = fill(words.getValue(id).single().second, values)

    fun plural(
        id: Int,
        count: Int,
        values: Array<out Any>,
    ): String {
        val forms = words.getValue(id).toMap()
        val form =
            when {
                // « 0 photo » in French, "0 photos" in English.
                count == 1 || (count == 0 && language == "fr") -> "one"

                // « 1 million de photos ».
                count != 0 && count % 1_000_000 == 0 && language == "fr" -> "many"

                else -> "other"
            }
        return fill(forms[form] ?: forms.getValue("other"), values)
    }

    fun list(id: Int) = words.getValue(id).map { it.second }.toTypedArray()

    private fun fill(
        text: String,
        values: Array<out Any>,
    ): String {
        // As it is on Android: without anything to put there, the signs are only text.
        if (values.isEmpty()) return text
        return PLACE.replace(text) { place ->
            if (place.value == "%%") return@replace "%"
            val value = values[place.groupValues[1].toInt() - 1]
            if (place.groupValues[2] == ",") decimal((value as Number).toDouble(), 0, language) else value.toString()
        }
    }

    companion object {
        private val PLACE = Regex("%(\\d+)\\$(,?)[ds]|%%")
        private val french = lazy { Dictionary("fr", FRENCH) }
        private val english = lazy { Dictionary("en", ENGLISH) }

        fun of(language: String) = if (language == "fr") french.value else english.value
    }
}

/** « 12 345 », "12,345". */
internal fun decimal(
    value: Double,
    decimals: Int,
    language: String,
): String = js("new Intl.NumberFormat(language, { maximumFractionDigits: decimals }).format(value)")
