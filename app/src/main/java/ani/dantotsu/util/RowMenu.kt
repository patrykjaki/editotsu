package ani.dantotsu.util

import android.view.Gravity
import android.view.View
import androidx.appcompat.widget.PopupMenu

/** The menu of a button at the end of a row or bar: under it and flush with its end, off the screen edge. */
fun menuAt(anchor: View): PopupMenu = PopupMenu(anchor.context, anchor, Gravity.END)
