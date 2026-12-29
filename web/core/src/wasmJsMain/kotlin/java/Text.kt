@file:Suppress("ktlint:standard:package-name")

package java.text

object Normalizer {
    enum class Form { NFD }

    fun normalize(
        text: String,
        form: Form,
    ): String = normalized(text, form.name)
}

private fun normalized(
    text: String,
    form: String,
): String = js("text.normalize(form)")
