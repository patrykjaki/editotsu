package ani.dantotsu.settings

import ani.dantotsu.others.IconTile
import com.google.android.material.button.MaterialButton
import ani.dantotsu.others.NavTab
import ani.dantotsu.databinding.ItemSheetRowBinding
import ani.dantotsu.bottomBarOrNull
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Switch
import androidx.core.view.isVisible
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.BottomSheetSettingsBinding
import ani.dantotsu.download.anime.OfflineAnimeFragment
import ani.dantotsu.download.manga.OfflineMangaFragment
import ani.dantotsu.home.AnimeFragment
import ani.dantotsu.home.HomeFragment
import ani.dantotsu.home.LoginFragment
import ani.dantotsu.home.MangaFragment
import ani.dantotsu.home.NoInternet
import ani.dantotsu.incognitoNotification
import ani.dantotsu.loadImage
import ani.dantotsu.offline.LocalFragment
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import eu.kanade.tachiyomi.util.system.getSerializableCompat

class SettingsDialogFragment : BottomSheetDialogFragment() {
    private var _binding: BottomSheetSettingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var pageType: PageType
    // what the pages below were built for; they follow when the sheet closes
    private var shownRescue = false
    private var shownOffline = false
    private var leaving = false
    private var modeTiles: List<IconTile> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pageType = arguments?.getSerializableCompat("pageType") as? PageType ?: PageType.HOME
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val isRescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        val isOfflineMode: Boolean = PrefManager.getVal(PrefName.OfflineMode)
        shownRescue = savedInstanceState?.getBoolean(STATE_RESCUE) ?: isRescueMode
        shownOffline = savedInstanceState?.getBoolean(STATE_OFFLINE) ?: isOfflineMode

        // what is in the navigation bar right below isn't listed here again
        val bar = if (onMainScreen) NavTab.shown() else emptyList()
        binding.settingsActivity.isVisible = NavTab.FEED !in bar
        binding.settingsThemes.isVisible = NavTab.THEMES !in bar
        binding.settingsDownloadQueue.isVisible = NavTab.DOWNLOADS !in bar
        (removedTabRows() + listOf(
            binding.settingsActivity,
            binding.settingsExtensionSettings,
            binding.settingsThemes,
            binding.settingsDownloadQueue,
            binding.settingsSettings,
        )).filter { it.isVisible }.let { rows ->
            rows.forEachIndexed { i, row ->
                SettingsCards.applyToButton(row, i == 0, i == rows.lastIndex, topMarginDp = 12)
            }
        }

        binding.settingsLogout.setOnClickListener {
            val hostActivity = requireActivity()
            val fm = parentFragmentManager
            val inRescue: Boolean = PrefManager.getVal(PrefName.RescueMode)
            ani.dantotsu.others.CustomBottomDialog.newInstance().apply {
                setTitleText(hostActivity.getString(R.string.logout))
                setMessage(hostActivity.getString(R.string.logout_confirm))
                setNegativeButton(hostActivity.getString(R.string.cancel)) { dismiss() }
                setPositiveButton(hostActivity.getString(R.string.logout)) {
                    dismiss()
                    leaving = true
                    if (inRescue) MAL.removeSavedToken() else Anilist.removeSavedToken()
                    startMainActivity(hostActivity)
                }
                show(fm, "logout_confirm")
            }
        }
        binding.settingsLogin.setText(R.string.account_login)
        binding.settingsLogin.setOnClickListener {
            val host = activity ?: return@setOnClickListener
            if (PrefManager.getVal(PrefName.RescueMode)) {
                if (!MAL.isLoginAvailable()) {
                    snackString(getString(R.string.mal_login_unavailable))
                    return@setOnClickListener
                }
                leaving = true
                dismiss()
                MAL.loginIntent(host)
            } else {
                leaving = true
                dismiss()
                Anilist.loginIntent(host)
            }
        }
        bindService(isRescueMode, isOfflineMode)

        binding.settingsProfileArea.setOnClickListener {
            if (PrefManager.getVal(PrefName.RescueMode)) {
                val malUsername = MAL.username
                if (!malUsername.isNullOrBlank()) {
                    openLinkInCustomTab("https://myanimelist.net/profile/$malUsername")
                } else if (MAL.token == null) {
                    binding.settingsLogin.performClick()
                } else {
                    snackString(getString(R.string.rescue_mode_active))
                }
                return@setOnClickListener
            }
            if (Anilist.token == null) binding.settingsLogin.performClick()
            else open(Intent(requireContext(), ProfileActivity::class.java).putExtra("userId", Anilist.userid))
        }

        val incognitoTile = IconTile(binding.settingsIncognito, R.drawable.ic_incognito_24, R.string.tile_incognito, R.string.incognito_mode)
        val rescueTile = IconTile(binding.settingsRescueMode, R.drawable.ic_myanimelist, R.string.tile_rescue, R.string.rescue_mode)
        val offlineTile = IconTile(binding.settingsDownloads, R.drawable.ic_round_cloud_off_24, R.string.tile_offline, R.string.offline_mode)
        modeTiles = listOf(incognitoTile, rescueTile, offlineTile)

        incognitoTile.show(PrefManager.getVal(PrefName.Incognito), animate = false)
        rescueTile.show(isRescueMode, animate = false)
        offlineTile.show(isOfflineMode, animate = false)

        fun applyModeToggle(toggled: Mode, clickedView: View) {
            clickedView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val prev = ModeState(
                incognito = incognitoTile.checked,
                rescue = rescueTile.checked,
                offline = offlineTile.checked,
            )
            val next = nextModeState(prev, toggled)
            if (next.incognito != prev.incognito) {
                incognitoTile.show(next.incognito, animate = true)
                PrefManager.setVal(PrefName.Incognito, next.incognito)
                if (isAdded) incognitoNotification(requireContext())
            }
            if (next.rescue != prev.rescue) {
                rescueTile.show(next.rescue, animate = true)
                PrefManager.setVal(PrefName.RescueMode, next.rescue)
            }
            if (next.offline != prev.offline) {
                offlineTile.show(next.offline, animate = true)
                PrefManager.setVal(PrefName.OfflineMode, next.offline)
            }
            bindService(next.rescue, next.offline)
            // Switch tabs live in the background behind the open sheet when hosted in MainActivity.
            val main = activity as? MainActivity
            if (main != null && (next.rescue != shownRescue || next.offline != shownOffline)) {
                shownRescue = next.rescue
                shownOffline = next.offline
                main.serviceChanged()
            }
        }

        binding.settingsIncognito.root.setOnClickListener { v ->
            applyModeToggle(Mode.INCOGNITO, v)
        }

        // Works signed out: browsing uses public MAL data, a MAL account only adds lists and tracking.
        binding.settingsRescueMode.root.setOnClickListener { v ->
            applyModeToggle(Mode.RESCUE, v)
        }

        binding.settingsDownloads.root.setOnClickListener { v ->
            applyModeToggle(Mode.OFFLINE, v)
        }

        binding.settingsExtensionSettings.setSafeOnClickListener {
            open(Intent(activity, ExtensionsActivity::class.java))
        }

        binding.settingsThemes.setSafeOnClickListener {
            open(NavTab.THEMES)
        }

        binding.settingsDownloadQueue.setSafeOnClickListener {
            open(NavTab.DOWNLOADS)
        }

        binding.settingsSettings.setSafeOnClickListener {
            open(Intent(activity, SettingsActivity::class.java))
        }

        binding.settingsActivity.setSafeOnClickListener {
            open(NavTab.FEED)
        }
    }

    /** The account and the AniList-only entries, for the service in use. Those entries dim, so nothing moves. */
    private fun bindService(rescue: Boolean, offline: Boolean) {
        val onlineAniList = !rescue && !offline
        binding.settingsActivity.alpha = if (onlineAniList) 1f else DISABLED_ALPHA
        val signedIn = if (rescue) MAL.token != null else Anilist.token != null
        binding.settingsUsername.isVisible = signedIn
        binding.settingsProfileArrow.isVisible = signedIn
        binding.settingsLogin.isVisible = !signedIn
        binding.settingsLogout.isVisible = signedIn
        binding.settingsUsername.text = if (rescue) MAL.username ?: "MAL User" else Anilist.username
        val avatar = (if (rescue) MAL.avatar else Anilist.avatar).takeIf { signedIn }
        if (avatar.isNullOrEmpty()) {
            binding.settingsUserAvatar.scaleType = android.widget.ImageView.ScaleType.CENTER
            binding.settingsUserAvatar.setImageResource(R.drawable.ic_round_person_24)
        } else {
            binding.settingsUserAvatar.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            binding.settingsUserAvatar.loadImage(avatar)
        }
    }

    /** Whether the navigation bar and its pages are right behind this sheet. */
    private val onMainScreen get() = bottomBarOrNull?.context?.let { it === activity } == true

    /** The tabs taken out of the navigation bar that nothing else leads to. */
    private fun removedTabRows(): List<MaterialButton> {
        if (!onMainScreen) return emptyList()
        val rows = binding.settingsActivity.parent as ViewGroup
        return NavTab.homeless(NavTab.shown(), NavTab.topButton()).map { tab ->
            val row = ItemSheetRowBinding.inflate(layoutInflater, rows, false).root
            row.setText(tab.label)
            row.setIconResource(tab.icon)
            row.setSafeOnClickListener {
                if (!tab.available(requireContext())) return@setSafeOnClickListener
                dismiss()
                bottomBarOrNull?.selectTabAt(tab.page)
            }
            rows.addView(row, rows.indexOfChild(binding.settingsActivity))
            row
        }
    }

    private fun open(tab: NavTab) {
        if (!tab.open(requireContext())) return
        leaving = true
        dismiss()
    }

    private fun open(intent: Intent) {
        leaving = true
        startActivity(intent)
        dismiss()
    }

    /** Rescue and offline rebuild the pages below, so they wait until the sheet is closed. */
    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        val host = activity ?: return
        if (host.isChangingConfigurations || host.isFinishing || parentFragmentManager.isStateSaved) return
        val offline: Boolean = PrefManager.getVal(PrefName.OfflineMode)
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode) != shownRescue) {
            if (leaving || offline != shownOffline) MainActivity.accountChanged()
            else (host as? MainActivity)?.serviceChanged() ?: MainActivity.accountChanged()
        }
        // left for another page: the main page follows when it's shown again
        if (offline == shownOffline || leaving) return
        when (pageType) {
            PageType.ANIME -> NoInternet.switchTo(host, OfflineAnimeFragment::class.java)
            PageType.MANGA -> NoInternet.switchTo(host, OfflineMangaFragment::class.java)
            PageType.HOME -> NoInternet.switchTo(host, LocalFragment::class.java)
            PageType.OfflineANIME -> MainActivity.switchTo(host, AnimeFragment::class.java)
            PageType.OfflineMANGA -> MainActivity.switchTo(host, MangaFragment::class.java)
            PageType.OfflineHOME -> MainActivity.switchTo(
                host, if (Anilist.token != null) HomeFragment::class.java else LoginFragment::class.java
            )
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_RESCUE, shownRescue)
        outState.putBoolean(STATE_OFFLINE, shownOffline)
    }

    override fun onDestroyView() {
        modeTiles.forEach { it.cancelAnimation() }
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val DISABLED_ALPHA = .38f
        private const val STATE_RESCUE = "shownRescue"
        private const val STATE_OFFLINE = "shownOffline"

        enum class Mode { INCOGNITO, RESCUE, OFFLINE }

        data class ModeState(
            val incognito: Boolean,
            val rescue: Boolean,
            val offline: Boolean,
        )

        /**
         * Offline mode is mutually exclusive with Rescue and Incognito (no network or tracking).
         * Rescue and Incognito can coexist (browse MAL without syncing progress).
         */
        internal fun nextModeState(current: ModeState, toggled: Mode): ModeState = when (toggled) {
            Mode.OFFLINE -> if (!current.offline) {
                ModeState(incognito = false, rescue = false, offline = true)
            } else {
                current.copy(offline = false)
            }
            Mode.RESCUE -> if (!current.rescue) {
                current.copy(rescue = true, offline = false)
            } else {
                current.copy(rescue = false)
            }
            Mode.INCOGNITO -> if (!current.incognito) {
                current.copy(incognito = true, offline = false)
            } else {
                current.copy(incognito = false)
            }
        }

        enum class PageType {
            MANGA, ANIME, HOME, OfflineMANGA, OfflineANIME, OfflineHOME
        }

        fun newInstance(pageType: PageType): SettingsDialogFragment {
            val fragment = SettingsDialogFragment()
            val args = Bundle()
            args.putSerializable("pageType", pageType)
            fragment.arguments = args
            return fragment
        }
    }
}
