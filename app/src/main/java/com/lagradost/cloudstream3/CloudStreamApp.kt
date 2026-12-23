package com.lagradost.cloudstream3

import android.app.Activity
import android.content.Context
import android.widget.Toast
import androidx.core.content.edit
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import com.lagradost.cloudstream3.utils.DataStore
import com.lagradost.cloudstream3.utils.DataStore.getFolderName
import com.lagradost.cloudstream3.utils.DataStore.getSharedPrefs
import com.lagradost.cloudstream3.utils.Event

/*
 * Classes of the Cloudstream app (not of its plugin library) that plugins call, with the same names
 * and signatures as there. A plugin doesn't load when one is missing.
 */

class CloudStreamApp {
    companion object {
        val context: Context? get() = currContext()

        fun <T> setKey(path: String, value: T) {
            context?.let { c -> getSharedPrefs(c).edit { putString(path, mapper.writeValueAsString(value)) } }
        }

        fun <T> setKey(folder: String, path: String, value: T) = setKey(getFolderName(folder, path), value)

        fun removeKey(path: String) {
            context?.let { c -> getSharedPrefs(c).edit { remove(path) } }
        }
    }
}

object CommonActivity {
    val activity: Activity? get() = currActivity()

    fun showToast(message: String?, duration: Int? = null) = showToast(activity, message, duration)

    fun showToast(act: Activity?, message: String?, duration: Int?) {
        if (act == null || message.isNullOrBlank()) return
        act.runOnUiThread { Toast.makeText(act, message, duration ?: Toast.LENGTH_SHORT).show() }
    }
}

class MainActivity {
    companion object {
        /** Plugins call it when their providers changed. */
        val afterPluginsLoadedEvent = Event<Boolean>()
    }
}
