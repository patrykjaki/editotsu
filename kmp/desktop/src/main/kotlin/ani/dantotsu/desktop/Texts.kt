package ani.dantotsu.desktop

import ani.dantotsu.currContext

/** The Android app's own texts, by their Android names. */
fun text(id: Int, vararg values: Any): String =
    currContext()?.let { if (values.isEmpty()) it.getString(id) else it.getString(id, *values) }.orEmpty()

/** One of the Android app's lists of texts. */
fun texts(id: Int): List<String> = currContext()?.resources?.getStringArray(id).orEmpty().toList()

/** One of its texts that change with a number. */
fun count(id: Int, number: Int): String = currContext()?.resources?.getQuantityString(id, number, number).orEmpty()
