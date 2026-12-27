package ani.dantotsu.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/** The page this context belongs to: views in sheets and dialogs have a themed wrapper around it, not the page itself. */
inline fun <reified T : Activity> Context.findActivity(): T? =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<T>().firstOrNull()
