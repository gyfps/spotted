package app.spotted.ui

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

private val sym = DecimalFormatSymbols(Locale.US)
private val two = DecimalFormat("#,##0.00", sym)
private val zero = DecimalFormat("#,##0", sym)

fun money(x: Double, cur: String = "$"): String = (if (x < 0) "-" else "") + cur + (if (abs(x) >= 10_000) zero else two).format(abs(x))
fun signedMoney(x: Double): String = (if (x >= 0) "+" else "-") + "$" + two.format(abs(x))
fun pct(x: Double): String = (if (x >= 0) "+" else "-") + DecimalFormat("0.0", sym).format(abs(x)) + "%"

fun price(x: Double?): String = when {
    x == null -> "–"
    x >= 1000 -> "$" + zero.format(x)
    x >= 1 -> "$" + two.format(x)
    else -> "$" + DecimalFormat("0.0000", sym).format(x)
}

fun compact(x: Double): String = when {
    x >= 1e12 -> "$" + DecimalFormat("0.00", sym).format(x / 1e12) + "T"
    x >= 1e9 -> "$" + DecimalFormat("0.0", sym).format(x / 1e9) + "B"
    x >= 1e6 -> "$" + DecimalFormat("0.0", sym).format(x / 1e6) + "M"
    x >= 1e3 -> "$" + DecimalFormat("0.0", sym).format(x / 1e3) + "K"
    else -> "$" + zero.format(x)
}

fun tokens(x: Double): String = when {
    x == 0.0 -> "0"
    x >= 100 -> DecimalFormat("#,##0.00", sym).format(x)
    x >= 1 -> DecimalFormat("0.0000", sym).format(x)
    else -> DecimalFormat("0.000000", sym).format(x)
}
