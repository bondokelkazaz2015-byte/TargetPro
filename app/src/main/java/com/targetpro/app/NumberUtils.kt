package com.targetpro.app

fun normalizeDigits(value: String): String {
    val arabic = "٠١٢٣٤٥٦٧٨٩"
    val persian = "۰۱۲۳۴۵۶۷۸۹"
    return value.map { ch ->
        when {
            ch in arabic -> ('0'.code + arabic.indexOf(ch)).toChar()
            ch in persian -> ('0'.code + persian.indexOf(ch)).toChar()
            ch == '٫' -> '.'
            ch == '٬' -> ','
            else -> ch
        }
    }.joinToString("").replace(",", "").trim()
}

fun parseLocalizedDouble(value: String): Double? = normalizeDigits(value).toDoubleOrNull()
fun parseLocalizedInt(value: String): Int? = normalizeDigits(value).toIntOrNull()
fun englishNumber(value: Double): String = String.format(java.util.Locale.US, "%,.0f", value)
