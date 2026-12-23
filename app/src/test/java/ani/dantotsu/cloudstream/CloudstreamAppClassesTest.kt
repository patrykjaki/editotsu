package ani.dantotsu.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Test

/** Plugins are compiled against these names; one that is missing stops a plugin from loading or playing. */
class CloudstreamAppClassesTest {

    private val used = mapOf(
        "plugins.Plugin" to listOf("\$stable", "load", "getOpenSettings", "setOpenSettings", "getResources"),
        "CloudStreamApp" to listOf("Companion"),
        "CloudStreamApp\$Companion" to listOf("getContext", "setKey", "removeKey"),
        "CommonActivity" to listOf("INSTANCE", "getActivity", "showToast", "showToast\$default"),
        "MainActivity\$Companion" to listOf("getAfterPluginsLoadedEvent"),
        "network.CloudflareKiller" to listOf("intercept", "getCookieHeaders"),
        "plugins.PluginManager" to listOf("INSTANCE", "getPluginsOnline", "unloadPlugin"),
        "plugins.PluginData" to listOf("getInternalName", "getFilePath"),
        "utils.DataStore" to listOf("INSTANCE", "getSharedPrefs", "getFolderName"),
        "utils.Event" to listOf("invoke", "plusAssign", "minusAssign"),
        "utils.UiText" to listOf("asString"),
        "syncproviders.AccountManager\$Companion" to listOf("getAniListApi"),
        "syncproviders.SyncRepo" to listOf("authUser", "library-IoAF18A"),
        "syncproviders.SyncAPI\$LibraryMetadata" to listOf("getAllLibraryLists"),
        "syncproviders.SyncAPI\$LibraryList" to listOf("getName", "getItems"),
        "syncproviders.providers.AniListApi\$Title" to listOf("\$stable", "getEnglish", "getRomaji"),
        "syncproviders.providers.AniListApi\$CoverImage" to listOf("\$stable", "getMedium", "getLarge", "getExtraLarge"),
        "syncproviders.providers.AniListApi\$LikePageInfo" to listOf("\$stable", "getHasNextPage"),
        "syncproviders.providers.AniListApi\$SeasonNextAiringEpisode" to listOf("\$stable", "getEpisode"),
        "syncproviders.providers.AniListApi\$RecommendationConnection" to listOf("\$stable", "getEdges"),
    )

    @Test
    fun `the parts of the Cloudstream app that plugins call are there`() {
        val missing = used.flatMap { (name, members) ->
            val type = Class.forName("com.lagradost.cloudstream3.$name", false, javaClass.classLoader)
            val own = (type.declaredMethods.map { it.name } + type.declaredFields.map { it.name }).toSet()
            members.filterNot { it in own }.map { "$name.$it" }
        }
        assertEquals(emptyList<String>(), missing)
    }
}
