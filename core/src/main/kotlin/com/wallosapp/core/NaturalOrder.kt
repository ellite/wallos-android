package com.wallosapp.core

/** Runs of digits compare as numbers, so "Plan 9" comes before "Plan 10". Ignores case. */
val naturalOrder: Comparator<String> = Comparator { first, second ->
    val chunk = Regex("\\d+|\\D+")
    val a = chunk.findAll(first.lowercase()).map { it.value }.iterator()
    val b = chunk.findAll(second.lowercase()).map { it.value }.iterator()
    var result = 0
    while (result == 0 && a.hasNext() && b.hasNext()) {
        val x = a.next()
        val y = b.next()
        result = if (x[0].isDigit() && y[0].isDigit()) x.toBigInteger().compareTo(y.toBigInteger()) else x.compareTo(y)
    }
    if (result != 0) result else a.hasNext().compareTo(b.hasNext())
}
