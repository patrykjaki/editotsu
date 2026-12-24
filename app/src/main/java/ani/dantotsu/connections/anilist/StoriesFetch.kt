package ani.dantotsu.connections.anilist

import ani.dantotsu.profile.User
import kotlinx.coroutines.CancellationException

/**
 * MAX MERGE M6 HOLD (Blocker 2): lenient Stories fetch seam behind
 * `AnilistHomeViewModel.initUserStatus`.
 *
 * Ordinary failure (or null) resolves to empty so the stories rail never
 * spins forever; cancellation propagates so no resolved EMPTY result is
 * posted. (A loading/null state may already have been published before —
 * the guarantee is specifically about the resolved result.)
 * Framework-free so the contract is unit-proved
 * (StoriesFetchCancellationTest).
 */
internal suspend fun fetchUserStatusLenient(
    fetcher: suspend () -> ArrayList<User>?,
): ArrayList<User> {
    return try {
        fetcher() ?: arrayListOf()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        arrayListOf()
    }
}

/**
 * Whether [fetched] replaces the stories on screen. The same ones again would only blink, and an empty
 * list means the load failed (the own story is always in it), which must not take the saved ones away.
 */
internal fun showFetchedStories(shown: List<User>?, fetched: List<User>): Boolean =
    if (shown.isNullOrEmpty()) true else fetched.isNotEmpty() && fetched != shown
