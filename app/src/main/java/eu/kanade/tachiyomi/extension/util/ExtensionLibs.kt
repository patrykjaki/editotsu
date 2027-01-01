package eu.kanade.tachiyomi.extension.util

/** The versions of the extension interface that the app speaks. */
object ExtensionLibs {
    const val ANIME_LIB_VERSION_MIN = 12
    // the adapter bridges extensions-lib up to 16; 17+ extensions would load and then fail on missing APIs
    const val ANIME_LIB_VERSION_MAX = 16

    const val MANGA_LIB_VERSION_MIN = 1.2
    const val MANGA_LIB_VERSION_MAX = 2.0
}
