package com.sincro.launcher.data

/** Mueve [item] a la posición [targetIndex]; el resto conserva su orden relativo. */
fun <T> List<T>.moved(item: T, targetIndex: Int): List<T> {
    if (item !in this) return this
    val result = toMutableList()
    result.remove(item)
    result.add(targetIndex.coerceIn(0, result.size), item)
    return result
}
