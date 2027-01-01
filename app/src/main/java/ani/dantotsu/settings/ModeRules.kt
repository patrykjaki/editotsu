package ani.dantotsu.settings

enum class AppMode { INCOGNITO, RESCUE, OFFLINE }

data class AppModeState(
    val incognito: Boolean,
    val rescue: Boolean,
    val offline: Boolean,
)

/**
 * Offline mode is mutually exclusive with Rescue and Incognito (no network or tracking).
 * Rescue and Incognito can coexist (browse MAL without syncing progress).
 */
fun nextModeState(current: AppModeState, toggled: AppMode): AppModeState = when (toggled) {
    AppMode.OFFLINE -> if (!current.offline) {
        AppModeState(incognito = false, rescue = false, offline = true)
    } else {
        current.copy(offline = false)
    }
    AppMode.RESCUE -> if (!current.rescue) {
        current.copy(rescue = true, offline = false)
    } else {
        current.copy(rescue = false)
    }
    AppMode.INCOGNITO -> if (!current.incognito) {
        current.copy(incognito = true, offline = false)
    } else {
        current.copy(incognito = false)
    }
}
