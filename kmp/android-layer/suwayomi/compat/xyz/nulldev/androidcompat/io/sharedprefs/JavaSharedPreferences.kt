package xyz.nulldev.androidcompat.io.sharedprefs

/*
 * Copyright (C) Contributors to the Suwayomi project
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

import android.content.SharedPreferences
import com.russhwolf.settings.ExperimentalSettingsApi
import com.russhwolf.settings.PropertiesSettings
import com.russhwolf.settings.serialization.decodeValue
import com.russhwolf.settings.serialization.decodeValueOrNull
import com.russhwolf.settings.serialization.encodeValue
import io.github.oshai.kotlinlogging.KotlinLogging
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import xyz.nulldev.androidcompat.util.SafePath
import xyz.nulldev.ts.config.ApplicationRootDir
import java.util.Properties
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.io.path.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.name
import kotlin.io.path.outputStream

@OptIn(ExperimentalSerializationApi::class, ExperimentalSettingsApi::class)
class JavaSharedPreferences(
    private val key: String,
) : SharedPreferences {
    companion object {
        private val logger = KotlinLogging.logger {}

        /** Editotsu: what kind of value is saved stands beside it, as on Android. Everything is text in the file. */
        private const val KIND = "editotsu-kind/"

        /** Editotsu: the kind of a value that was saved before kinds were. */
        @Volatile
        var kindOf: (String) -> Class<*>? = { null }
    }

    sealed class Action {
        data class Add(
            val key: String,
            val value: Any,
        ) : Action()

        data class Remove(
            val key: String,
        ) : Action()

        data object Clear : Action()
    }

    private val file =
        Path(
            ApplicationRootDir,
            "settings",
            "${SafePath.buildValidFilename(key)}.xml",
        )
    private val properties =
        Properties().also { properties ->
            try {
                if (file.exists()) {
                    file.inputStream().use { properties.loadFromXML(it) }
                }
            } catch (e: Exception) {
                logger.error(e) { "Error loading settings from $key" }
            }
        }
    private val preferences = PropertiesSettings(properties)

    private val listeners = mutableMapOf<SharedPreferences.OnSharedPreferenceChangeListener, (String) -> Unit>()

    // Editotsu: with the kinds they were saved as; a set is one value, not one for each thing in it.
    override fun getAll(): MutableMap<String, *> =
        synchronized(properties) {
            val keys = preferences.keys.filter { !it.startsWith(KIND) }.toSet()
            val sets = keys.filter { it.endsWith(".size") }.map { it.removeSuffix(".size") }.filter { it !in keys && isSet(it, keys) }
            val parts = sets.flatMap { set -> keys.filter { it.startsWith("$set.") && (it.endsWith(".size") || it.substringAfterLast('.').toIntOrNull() != null) } }.toSet()
            val all = mutableMapOf<String, Any?>()
            (keys - parts).forEach { all[it] = typed(it) }
            sets.forEach { all[it] = HashSet(getStringSet(it, emptySet()).orEmpty()) }
            all
        }

    private fun isSet(key: String, keys: Set<String>): Boolean {
        val size = preferences.getStringOrNull("$key.size")?.toIntOrNull() ?: return false
        return (0 until size).all { "$key.$it" in keys }
    }

    private fun typed(key: String): Any? {
        val text = preferences.getStringOrNull(key) ?: return null
        val kind = preferences.getStringOrNull(KIND + key) ?: kindOf(key)?.simpleName?.lowercase()
        return when (kind) {
            "boolean" -> text.toBooleanStrictOrNull()
            "int", "integer" -> text.toIntOrNull()
            "long" -> text.toLongOrNull()
            "float" -> text.toFloatOrNull()
            null -> text.toBooleanStrictOrNull()
            else -> null
        } ?: text
    }

    override fun getString(
        key: String,
        defValue: String?,
    ): String? =
        if (defValue != null) {
            preferences.getString(key, defValue)
        } else {
            preferences.getStringOrNull(key)
        }

    override fun getStringSet(
        key: String,
        defValues: Set<String>?,
    ): Set<String>? {
        try {
            return if (defValues != null) {
                preferences.decodeValue(SetSerializer(String.serializer()), key, defValues)
            } else {
                preferences.decodeValueOrNull(SetSerializer(String.serializer()), key)
            }
        } catch (_: SerializationException) {
            throw ClassCastException("$key was not a StringSet")
        }
    }

    override fun getInt(
        key: String,
        defValue: Int,
    ): Int = preferences.getInt(key, defValue)

    override fun getLong(
        key: String,
        defValue: Long,
    ): Long = preferences.getLong(key, defValue)

    override fun getFloat(
        key: String,
        defValue: Float,
    ): Float = preferences.getFloat(key, defValue)

    override fun getBoolean(
        key: String,
        defValue: Boolean,
    ): Boolean = preferences.getBoolean(key, defValue)

    override fun contains(key: String): Boolean = key in preferences.keys || "$key.size" in preferences.keys

    private fun notify(key: String) {
        listeners.forEach { (_, listener) ->
            listener(key)
        }
    }

    private fun saveAction(
        action: Action,
        shouldNotify: Boolean = true,
    ) {
        when (action) {
            is Action.Add -> {
                if (action.value is Set<*>) preferences.remove(KIND + action.key)
                else preferences.putString(KIND + action.key, action.value.javaClass.simpleName.lowercase())
                when (val value = action.value) {
                    is Set<*> -> {
                        saveAction(Action.Remove(action.key), shouldNotify = false)
                        @Suppress("UNCHECKED_CAST")
                        preferences.encodeValue(SetSerializer(String.serializer()), action.key, value as Set<String>)
                    }

                    is String -> {
                        preferences.putString(action.key, value)
                    }

                    is Int -> {
                        preferences.putInt(action.key, value)
                    }

                    is Long -> {
                        preferences.putLong(action.key, value)
                    }

                    is Float -> {
                        preferences.putFloat(action.key, value)
                    }

                    is Double -> {
                        preferences.putDouble(action.key, value)
                    }

                    is Boolean -> {
                        preferences.putBoolean(action.key, value)
                    }
                }

                if (shouldNotify) notify(action.key)
            }

            is Action.Remove -> {
                preferences.remove(action.key)
                preferences.remove(KIND + action.key)
                /*
                 Set<String> are stored like
                 key.0 = value1
                 key.1 = value2
                 key.size = 2
                 */
                preferences.keys.forEach { key ->
                    if (key.startsWith(action.key + ".")) {
                        preferences.remove(key)
                    }
                }

                if (shouldNotify) notify(action.key)
            }

            Action.Clear -> {
                val keys = preferences.keys.filter { !it.startsWith(KIND) }

                preferences.clear()

                keys.forEach { key ->
                    notify(key)

                    val isSetKey = key.endsWith(".size")
                    if (isSetKey) {
                        notify(key.removeSuffix(".size"))
                    }
                }
            }
        }
    }

    private fun saveActions(actions: List<Action>) =
        synchronized(properties) {
            actions.forEach(::saveAction)
        }

    private fun getSnapshot(): Properties =
        synchronized(properties) {
            Properties().apply { putAll(properties) }
        }

    @OptIn(ExperimentalAtomicApi::class)
    private var dirty = AtomicBoolean(false)

    @OptIn(ExperimentalAtomicApi::class)
    private var pendingAsyncSave = AtomicBoolean(false)

    // Editotsu: what is still on its way when the app ends is written too.
    @OptIn(ExperimentalAtomicApi::class)
    private val lastSave = Thread { if (pendingAsyncSave.load()) save(getSnapshot()) }.also { Runtime.getRuntime().addShutdownHook(it) }

    private fun save(properties: Properties): Boolean =
        synchronized(file) {
            try {
                if (properties.isEmpty) {
                    file.deleteIfExists()
                } else {
                    file.createParentDirectories()

                    val tempFile = file.resolveSibling("${file.name}.tmp")

                    tempFile.outputStream().use {
                        properties.storeToXML(it, null)
                    }

                    // Editotsu: in one step. Deleting the old file first loses everything when the app ends right then.
                    Files.move(tempFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                }

                return true
            } catch (e: Exception) {
                logger.error(e) { "Error saving settings $key" }
                return false
            }
        }

    private fun save(actions: List<Action>): Boolean {
        val snapshot =
            synchronized(properties) {
                saveActions(actions)
                getSnapshot()
            }

        return save(snapshot)
    }

    private fun save(): Boolean = save(getSnapshot())

    @OptIn(DelicateCoroutinesApi::class, ExperimentalAtomicApi::class)
    private fun startAsyncSaver() {
        if (!pendingAsyncSave.compareAndSet(false, true)) {
            return
        }

        GlobalScope.launch(Dispatchers.IO) {
            while (true) {
                dirty.store(false)

                save(getSnapshot())

                if (!dirty.load()) {
                    pendingAsyncSave.store(false)

                    if (dirty.load() && pendingAsyncSave.compareAndSet(false, true)) {
                        continue
                    }

                    break
                }
            }
        }
    }

    @OptIn(ExperimentalAtomicApi::class)
    private fun saveAsync(actions: List<Action>) {
        saveActions(actions)

        dirty.store(true)

        startAsyncSaver()
    }

    override fun edit(): SharedPreferences.Editor = Editor(::save, ::saveAsync)

    class Editor(
        private val save: (actions: List<Action>) -> Boolean,
        private val saveAsync: (actions: List<Action>) -> Unit,
    ) : SharedPreferences.Editor {
        private val actions = mutableListOf<Action>()

        override fun putString(
            key: String,
            value: String?,
        ): SharedPreferences.Editor {
            actions +=
                if (value != null) {
                    Action.Add(key, value)
                } else {
                    Action.Remove(key)
                }
            return this
        }

        override fun putStringSet(
            key: String,
            values: MutableSet<String>?,
        ): SharedPreferences.Editor {
            actions +=
                if (values != null) {
                    Action.Add(key, values)
                } else {
                    Action.Remove(key)
                }
            return this
        }

        override fun putInt(
            key: String,
            value: Int,
        ): SharedPreferences.Editor {
            actions += Action.Add(key, value)
            return this
        }

        override fun putLong(
            key: String,
            value: Long,
        ): SharedPreferences.Editor {
            actions += Action.Add(key, value)
            return this
        }

        override fun putFloat(
            key: String,
            value: Float,
        ): SharedPreferences.Editor {
            actions += Action.Add(key, value)
            return this
        }

        override fun putBoolean(
            key: String,
            value: Boolean,
        ): SharedPreferences.Editor {
            actions += Action.Add(key, value)
            return this
        }

        override fun remove(key: String): SharedPreferences.Editor {
            actions += Action.Remove(key)
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            actions.add(Action.Clear)
            return this
        }

        override fun commit(): Boolean = save(actions)

        override fun apply() {
            saveAsync(actions)
        }
    }

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        val javaListener: (String) -> Unit = {
            listener.onSharedPreferenceChanged(this, it)
        }
        listeners[listener] = javaListener
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners.remove(listener)
    }

    fun deleteAll(): Boolean {
        save(listOf(Action.Clear))
        return true
    }
}
