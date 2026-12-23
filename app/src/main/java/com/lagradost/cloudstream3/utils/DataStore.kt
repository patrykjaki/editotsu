package com.lagradost.cloudstream3.utils

import android.content.Context
import android.content.SharedPreferences

/** Where plugins keep their own settings, as JSON values. */
object DataStore {
    fun getSharedPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences("cloudstream_plugins", Context.MODE_PRIVATE)

    fun getFolderName(folder: String, path: String): String = "$folder/$path"
}
