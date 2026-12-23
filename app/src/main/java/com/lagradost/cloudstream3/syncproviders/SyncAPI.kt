package com.lagradost.cloudstream3.syncproviders

import com.lagradost.cloudstream3.syncproviders.providers.AniListApi
import com.lagradost.cloudstream3.utils.UiText

/*
 * Cloudstream's own accounts. Plugins ask them for the user's lists; here nobody is signed in to them,
 * so a plugin never sees the accounts of this app.
 */

class AuthUser(val name: String?, val id: Int)

abstract class SyncAPI {
    class LibraryMetadata(val allLibraryLists: List<LibraryList>)
    class LibraryList(val name: UiText, val items: List<Any>)
}

class SyncRepo(@Suppress("unused") val api: SyncAPI) {
    fun authUser(): AuthUser? = null

    suspend fun library(): Result<SyncAPI.LibraryMetadata?> = Result.success(null)
}

abstract class AccountManager {
    companion object {
        val aniListApi = AniListApi()
    }
}
