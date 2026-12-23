package com.lagradost.cloudstream3.plugins

import ani.dantotsu.cloudstream.CloudstreamExtensionManager

class PluginData(
    val internalName: String,
    val url: String?,
    val isOnline: Boolean,
    val filePath: String,
    val version: Int,
)

object PluginManager {
    fun getPluginsOnline(): Array<PluginData> = CloudstreamExtensionManager.installed.value
        .map { PluginData(it.internalName, it.pluginUrl, true, it.filePath, it.version) }.toTypedArray()

    fun unloadPlugin(absolutePath: String) = CloudstreamExtensionManager.unload(absolutePath)
}
