package ani.dantotsu.desktop

import ani.dantotsu.currContext

/** The Android app's own texts, by their Android names. */
fun text(id: Int, vararg values: Any): String =
    currContext()?.let { if (values.isEmpty()) it.getString(id) else it.getString(id, *values) }.orEmpty()
