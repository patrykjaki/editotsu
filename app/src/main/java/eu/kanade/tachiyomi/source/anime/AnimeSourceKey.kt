package eu.kanade.tachiyomi.source.anime

import eu.kanade.tachiyomi.animesource.AnimeSource

fun AnimeSource.getPreferenceKey(): String = "source_$id"
