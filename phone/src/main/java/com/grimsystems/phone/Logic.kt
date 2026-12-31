package com.grimsystems.phone

/** Pure functions, covered by unit tests. */
data class Entry(val id: Long, val number: String, val type: Int, val date: Long, val seconds: Long)
data class Group(val number: String, val missed: Boolean, val entries: List<Entry>)

const val MISSED = 3   // CallLog.Calls.MISSED_TYPE
const val REJECTED = 5

/** iPhone folds back-to-back calls with the same number into one row, keeping missed calls apart. */
fun group(entries: List<Entry>): List<Group> {
    val out = ArrayList<Group>()
    for (e in entries) {
        val missed = e.type == MISSED
        val last = out.lastOrNull()
        if (last != null && last.number == e.number && last.missed == missed)
            out[out.lastIndex] = last.copy(entries = last.entries + e)
        else out.add(Group(e.number, missed, listOf(e)))
    }
    return out
}

fun clock(seconds: Long): String {
    val h = seconds / 3600; val m = seconds / 60 % 60; val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

fun matches(name: String, numbers: List<String>, query: String): Boolean {
    if (query.isBlank()) return true
    val digits = query.filter { it.isDigit() }
    return name.contains(query.trim(), true) ||
        (digits.isNotEmpty() && numbers.any { n -> n.filter { it.isDigit() }.contains(digits) })
}
