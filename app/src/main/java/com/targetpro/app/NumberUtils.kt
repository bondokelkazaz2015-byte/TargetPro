package com.targetpro.app

fun normalizeDigits(value: String): String {
    val arabic = "٠١٢٣٤٥٦٧٨٩"
    val persian = "۰۱۲۳۴۵۶۷۸۹"
    return value.map { ch ->
        when {
            ch in arabic -> ('0'.code + arabic.indexOf(ch)).toChar()
            ch in persian -> ('0'.code + persian.indexOf(ch)).toChar()
            ch == '٫' -> '.'
            ch == '٬' || ch == ',' || ch == '،' || ch == ' ' -> ','
            else -> ch
        }
    }.joinToString("").replace(",", "").trim()
}

fun parseLocalizedDouble(value: String): Double? {
    val normalized = normalizeDigits(value).replace("٬", "").replace(",", "")
    return normalized.toDoubleOrNull()
}
fun parseLocalizedInt(value: String): Int? = normalizeDigits(value).toDoubleOrNull()?.takeIf { it % 1.0 == 0.0 }?.toInt()

fun englishNumber(value: Double): String {
    if (!value.isFinite()) return "0"
    val pattern = if (kotlin.math.abs(value % 1.0) < 0.0000001) "%,.0f" else "%,.2f"
    return String.format(java.util.Locale.US, pattern, value)
}

fun phoneMatchesSearch(phone: String, query: String): Boolean {
    val digits = normalizeDigits(query).filter { it.isDigit() }
    return digits.isNotBlank() && normalizeDigits(phone).filter { it.isDigit() }.contains(digits)
}
