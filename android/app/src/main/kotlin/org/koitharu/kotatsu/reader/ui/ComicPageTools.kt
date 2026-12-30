package org.koitharu.kotatsu.reader.ui

import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile

internal fun <T> readComicEntry(path: String, entryName: String, read: (InputStream) -> T): T =
    ZipFile(path).use { zip ->
        val entry = requireNotNull(zip.getEntry(entryName)) { "Missing comic page" }
        require(!entry.isDirectory)
        zip.getInputStream(entry).use(read)
    }

internal enum class ComicCase(val label: String) {
    ORIGINAL("Original"), UPPER("ABC"), LOWER("abc"), SENTENCE("Abc");

    fun format(text: String, caps: Boolean, locale: Locale): String = when (this) {
        ORIGINAL -> if (caps) text.uppercase(locale) else text
        UPPER -> text.uppercase(locale)
        LOWER -> text.lowercase(locale)
        SENTENCE -> {
            var start = true
            buildString {
                for (c in text.lowercase(locale)) {
                    if (c.isLetter() && start) {
                        append(c.titlecase(locale))
                        start = false
                    } else append(c)
                    if (c in ".!?。！？") start = true
                }
            }
        }
    }
}

internal fun allCaps(text: String) = text.any(Char::isUpperCase) && text.none(Char::isLowerCase)

internal fun sameLettering(a: String, b: String): Boolean =
    a.filter(Char::isLetterOrDigit).equals(b.filter(Char::isLetterOrDigit), ignoreCase = true)

internal fun isLatinPanel(lines: List<String>): Boolean {
    var latin = 0
    var other = 0
    for (line in lines) for (c in line) if (c.isLetter()) {
        if (c in 'A'..'Z' || c in 'a'..'z' || c in '\u00C0'..'\u024F') latin++ else other++
    }
    return latin >= 3 && latin > other * 3
}

// Use evidence from a whole panel so one-word replies inherit the dialogue language.
private val spanishWords = Regex("""\b(que|qué|una|los|las|está|estoy|eres|para|pero|con|del|porque|tengo|cómo|quiero|esto|aquí|dónde|hay|puedo|gracias|hola|por|favor|tienes|sí|nada|muy|bien)\b""")
internal fun spanishPanel(lines: List<String>): Boolean {
    if (!isLatinPanel(lines)) return false
    val text = lines.joinToString(" ").lowercase(Locale.ROOT)
    return '¿' in text || '¡' in text || spanishWords.findAll(text).map { it.value }.distinct().take(2).count() >= 2
}
