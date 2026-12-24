package com.sumizuri.app.data.language

// The ways a language may count things. English has two of them and Arabic has all six.
enum class PluralForm(val key: String, val example: Int) {
    Zero("zero", 0),
    One("one", 1),
    Two("two", 2),
    Few("few", 3),
    Many("many", 11),
    Other("other", 100),
    ;

    companion object {
        fun of(key: String): PluralForm? = entries.firstOrNull { it.key == key.lowercase() }
    }
}

// How a group of languages counts: the forms it uses and which one a number takes.
private class Counting(vararg val forms: PluralForm, val pick: (Int) -> PluralForm)

private val NoForms = Counting(PluralForm.Other) { PluralForm.Other }
private val OneOther = Counting(PluralForm.One, PluralForm.Other) { if (it == 1) PluralForm.One else PluralForm.Other }
private val ZeroIsOne = Counting(PluralForm.One, PluralForm.Other) { if (it <= 1) PluralForm.One else PluralForm.Other }

// Languages with a form of their own for whole millions.
private fun withMillions(zeroIsOne: Boolean) = Counting(PluralForm.One, PluralForm.Many, PluralForm.Other) {
    when {
        it == 1 || (zeroIsOne && it == 0) -> PluralForm.One
        it != 0 && it % 1_000_000 == 0 -> PluralForm.Many
        else -> PluralForm.Other
    }
}
private val Millions = withMillions(zeroIsOne = false)
private val MillionsFromZero = withMillions(zeroIsOne = true)

private val EastSlavic = Counting(PluralForm.One, PluralForm.Few, PluralForm.Many, PluralForm.Other) {
    when {
        it % 10 == 1 && it % 100 != 11 -> PluralForm.One
        it % 10 in 2..4 && it % 100 !in 12..14 -> PluralForm.Few
        else -> PluralForm.Many
    }
}
private val SouthSlavic = Counting(PluralForm.One, PluralForm.Few, PluralForm.Other) {
    when {
        it % 10 == 1 && it % 100 != 11 -> PluralForm.One
        it % 10 in 2..4 && it % 100 !in 12..14 -> PluralForm.Few
        else -> PluralForm.Other
    }
}
private val Polish = Counting(PluralForm.One, PluralForm.Few, PluralForm.Many, PluralForm.Other) {
    when {
        it == 1 -> PluralForm.One
        it % 10 in 2..4 && it % 100 !in 12..14 -> PluralForm.Few
        else -> PluralForm.Many
    }
}
private val Czech = Counting(PluralForm.One, PluralForm.Few, PluralForm.Other) {
    when (it) {
        1 -> PluralForm.One
        in 2..4 -> PluralForm.Few
        else -> PluralForm.Other
    }
}
private val Romanian = Counting(PluralForm.One, PluralForm.Few, PluralForm.Other) {
    when {
        it == 1 -> PluralForm.One
        it == 0 || it % 100 in 1..19 -> PluralForm.Few
        else -> PluralForm.Other
    }
}
private val Lithuanian = Counting(PluralForm.One, PluralForm.Few, PluralForm.Other) {
    when {
        it % 100 in 11..19 || it % 10 == 0 -> PluralForm.Other
        it % 10 == 1 -> PluralForm.One
        else -> PluralForm.Few
    }
}
private val Latvian = Counting(PluralForm.Zero, PluralForm.One, PluralForm.Other) {
    when {
        it % 10 == 0 || it % 100 in 11..19 -> PluralForm.Zero
        it % 10 == 1 -> PluralForm.One
        else -> PluralForm.Other
    }
}
private val Arabic = Counting(*PluralForm.entries.toTypedArray()) {
    when {
        it == 0 -> PluralForm.Zero
        it == 1 -> PluralForm.One
        it == 2 -> PluralForm.Two
        it % 100 in 3..10 -> PluralForm.Few
        it % 100 in 11..99 -> PluralForm.Many
        else -> PluralForm.Other
    }
}
private val Slovenian = Counting(PluralForm.One, PluralForm.Two, PluralForm.Few, PluralForm.Other) {
    when (it % 100) {
        1 -> PluralForm.One
        2 -> PluralForm.Two
        3, 4 -> PluralForm.Few
        else -> PluralForm.Other
    }
}
private val Hebrew = Counting(PluralForm.One, PluralForm.Two, PluralForm.Other) {
    when (it) {
        1 -> PluralForm.One
        2 -> PluralForm.Two
        else -> PluralForm.Other
    }
}
private val Filipino = Counting(PluralForm.One, PluralForm.Other) {
    if (it % 10 == 4 || it % 10 == 6 || it % 10 == 9) PluralForm.Other else PluralForm.One
}

// The rules of the languages, after the plural rules of the Unicode project for whole numbers.
private fun countingOf(code: String): Counting = when (code.substringBefore('-').lowercase()) {
    "ja", "ko", "zh", "vi", "th", "id", "in", "ms", "my", "lo", "km" -> NoForms
    "es", "it", "ca" -> Millions
    "pt" -> if (code.endsWith("-PT", ignoreCase = true)) Millions else MillionsFromZero
    "fr" -> MillionsFromZero
    "hi", "bn", "fa", "gu", "kn", "am", "zu" -> ZeroIsOne
    "ru", "uk", "be" -> EastSlavic
    "sr", "hr", "bs" -> SouthSlavic
    "pl" -> Polish
    "sl" -> Slovenian
    "cs", "sk" -> Czech
    "ro" -> Romanian
    "lt" -> Lithuanian
    "lv" -> Latvian
    "ar" -> Arabic
    "he", "iw" -> Hebrew
    "fil", "tl" -> Filipino
    else -> OneOther
}

// The form a number takes in a language.
fun pluralFormOf(code: String, count: Int): PluralForm = countingOf(code).pick(if (count < 0) -count else count)

// The forms a language uses, in the order a person fills them in.
fun pluralFormsOf(code: String): List<PluralForm> = countingOf(code).forms.toList()

// A number that takes the form in the language, as the same form stands for other numbers from one language to the next.
fun exampleOf(code: String, form: PluralForm): Int? {
    val pick = countingOf(code).pick
    return form.example.takeIf { pick(it) == form } ?: (0..200).firstOrNull { pick(it) == form }
        ?: 1_000_000.takeIf { pick(it) == form }
}
