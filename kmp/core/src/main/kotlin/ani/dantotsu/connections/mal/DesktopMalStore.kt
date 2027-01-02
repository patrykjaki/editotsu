package ani.dantotsu.connections.mal

import ani.dantotsu.Mapper
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger

/**
 * Desktop bridge for MAL OAuth and token storage inside `:core`.
 * Keeps tokens in the platform secret store (split into access, refresh and metadata so each
 * entry stays well below Windows Credential Manager's 2560-byte limit) and OAuth PKCE sessions
 * strictly in memory, never invoking AndroidKeyStore or logging secret values.
 */
object DesktopMalStore {
    const val KEY_ACCESS = "mal_access_token"
    const val KEY_REFRESH = "mal_refresh_token"
    const val KEY_META = "mal_token_meta"

    fun install(
        hasStore: () -> Boolean,
        get: (String) -> String?,
        set: (String, String) -> Boolean,
        delete: (String) -> Unit,
    ) {
        MALOAuth.SessionStore.storage = MALOAuth.InMemorySessionStorage()
        MAL.tokenStore = SecretMalTokenStore(hasStore, get, set, delete)
    }

    /** Test hook for `:desktop` checks so tests can exercise MAL flows without real credentials. */
    fun setTestClientId(id: String?) {
        MAL.testClientId = id
    }

    /** Test hook for `:desktop` checks so token exchange and refresh run against fakes only. */
    fun setTestNetworkClient(handler: (suspend (url: String, data: Map<String, String>) -> MAL.MALNetworkResponse)?) {
        MAL.networkClient = if (handler == null) {
            MAL.DefaultMALNetworkClient()
        } else {
            object : MAL.MALNetworkClient {
                override suspend fun post(url: String, data: Map<String, String>) = handler(url, data)
            }
        }
    }

    private class SecretMalTokenStore(
        private val hasStore: () -> Boolean,
        private val get: (String) -> String?,
        private val set: (String, String) -> Boolean,
        private val delete: (String) -> Unit,
    ) : MAL.MALTokenStore {
        override fun getSavedToken(): MAL.ResponseToken? {
            if (hasStore()) {
                migrateFallbackToSecretStore()
                val access = get(KEY_ACCESS)?.takeIf { it.isNotBlank() } ?: return null
                val refresh = get(KEY_REFRESH)?.takeIf { it.isNotBlank() } ?: return null
                val meta = get(KEY_META)?.takeIf { it.isNotBlank() } ?: return null
                return decodeMeta(meta, access, refresh)
            }
            return readFallback()
        }

        override fun saveToken(token: MAL.ResponseToken): Boolean {
            if (hasStore()) {
                val meta = "${token.tokenType}\n${token.expiresIn}"
                val ok = set(KEY_ACCESS, token.accessToken) &&
                    set(KEY_REFRESH, token.refreshToken) &&
                    set(KEY_META, meta)
                if (!ok) {
                    clearSecretStore()
                    Logger.log("MAL: Secret store rejected token, fail-closed without plaintext fallback")
                    return false
                }
                clearPrefToken()
                return true
            }
            return try {
                // Linux / headless runs have no platform keychain; dataFolder() is mode 0700 and
                // MALEncryptedToken is excluded from plaintext backups.
                val encoded = Mapper.json.encodeToString(MAL.ResponseToken.serializer(), token)
                PrefManager.setVal(PrefName.MALEncryptedToken, encoded)
                runCatching { PrefManager.removeVal(PrefName.MALToken) }
                true
            } catch (e: Throwable) {
                Logger.log("MAL: Token save failed (${e.javaClass.simpleName})")
                false
            }
        }

        override fun removeToken() {
            if (hasStore()) clearSecretStore()
            clearPrefToken()
            runCatching {
                PrefManager.removeVal(PrefName.MALUserName)
                PrefManager.removeVal(PrefName.MALAvatar)
                PrefManager.removeVal(PrefName.MALCodeChallenge)
                PrefManager.removeVal(PrefName.MALAuthSession)
            }
        }

        override var username: String?
            get() = runCatching { PrefManager.getVal(PrefName.MALUserName, null as String?) }.getOrNull()?.ifBlank { null }
            set(value) {
                runCatching {
                    if (value.isNullOrBlank()) PrefManager.removeVal(PrefName.MALUserName)
                    else PrefManager.setVal(PrefName.MALUserName, value)
                }
            }

        override var avatar: String?
            get() = runCatching { PrefManager.getVal(PrefName.MALAvatar, null as String?) }.getOrNull()?.ifBlank { null }
            set(value) {
                runCatching {
                    if (value.isNullOrBlank()) PrefManager.removeVal(PrefName.MALAvatar)
                    else PrefManager.setVal(PrefName.MALAvatar, value)
                }
            }

        private fun migrateFallbackToSecretStore() {
            val fallback = readFallback() ?: return
            if (saveToken(fallback)) clearPrefToken()
        }

        private fun readFallback(): MAL.ResponseToken? {
            val raw = runCatching { PrefManager.getVal<String>(PrefName.MALEncryptedToken, "") }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: return null
            if (!raw.startsWith("{")) return null
            return try {
                Mapper.json.decodeFromString(MAL.ResponseToken.serializer(), raw)
            } catch (e: Throwable) {
                Logger.log("MAL: Stored token unreadable (${e.javaClass.simpleName})")
                null
            }
        }

        private fun decodeMeta(meta: String, access: String, refresh: String): MAL.ResponseToken? {
            val lines = meta.split('\n')
            val type = lines.getOrNull(0)?.takeIf { it.isNotBlank() } ?: return null
            val expires = lines.getOrNull(1)?.toLongOrNull() ?: return null
            return MAL.ResponseToken(type, expires, access, refresh)
        }

        private fun clearSecretStore() {
            runCatching { delete(KEY_ACCESS) }
            runCatching { delete(KEY_REFRESH) }
            runCatching { delete(KEY_META) }
        }

        private fun clearPrefToken() {
            runCatching { PrefManager.removeVal(PrefName.MALEncryptedToken) }
            runCatching { PrefManager.removeVal(PrefName.MALToken) }
        }
    }
}
