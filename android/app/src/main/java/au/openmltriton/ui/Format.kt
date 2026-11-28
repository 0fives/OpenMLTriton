package au.openmltriton.ui

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun num(v: Double?, decimals: Int = 0) = if (v == null) "–" else String.format(Locale.US, "%,.${decimals}f", v)
fun date(ms: Long): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
fun dayTime(ms: Long): String = SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault()).format(Date(ms))
fun duration(ms: Long): String {
    val minutes = ms / 60000
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else if (minutes > 0) "$minutes min" else "${ms / 1000} s"
}

/** A typed number, or null when blank; throws nothing. Commas are accepted as thousands separators. */
fun parse(text: String): Double? = text.trim().replace(",", "").toDoubleOrNull()?.takeIf { !it.isNaN() && !it.isInfinite() && it >= 0 }
