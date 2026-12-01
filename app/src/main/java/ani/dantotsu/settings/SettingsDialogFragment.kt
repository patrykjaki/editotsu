package ani.dantotsu.settings

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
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
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import eu.kanade.tachiyomi.util.system.getSerializableCompat

internal fun formatActiveModeSummary(
    incognito: Boolean,
    rescue: Boolean,
    offline: Boolean,
    incognitoHint: String,
    rescueHint: String,
    offlineHint: String,
): String? {
    val active = buildList {
        if (incognito) add(incognitoHint)
        if (rescue) add(rescueHint)
        if (offline) add(offlineHint)
    }
    return active.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

class SettingsDialogFragment : BottomSheetDialogFragment() {
    private var _binding: BottomSheetSettingsBinding? = null
    private val binding get() = _binding!!

    private lateinit var pageType: PageType
    private var switchingOffline = false
    private val tileAnimators = HashMap<View, ValueAnimator>()

    private class ModeTile(
        val card: MaterialCardView,
        val icon: ImageView,
        val label: TextView,
        var checked: Boolean = false,
    )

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
        if (isRescueMode) {
            binding.settingsActivity.visibility = View.GONE
        }

        // Apply grouped card look to visible destination shortcuts (handles hidden Activity in rescue mode)
        listOf(
            binding.settingsActivity,
            binding.settingsExtensionSettings,
            binding.settingsThemes,
            binding.settingsDownloadQueue,
            binding.settingsSettings,
        ).filter { it.isVisible }.let { rows ->
            rows.forEachIndexed { i, row ->
                SettingsCards.applyToButton(row, i == 0, i == rows.lastIndex, topMarginDp = 12)
            }
        }

        val notificationIcon = if (!isRescueMode && Anilist.unreadNotificationCount > 0) {
            R.drawable.ic_round_notifications_active_24
        } else {
            R.drawable.ic_round_notifications_none_24
        }
        binding.settingsNotification.setIconResource(notificationIcon)
        binding.settingsNotificationContainer.isVisible = !isRescueMode
        binding.settingsNotificationCount.isVisible = !isRescueMode && Anilist.unreadNotificationCount > 0
        binding.settingsNotificationCount.text = Anilist.unreadNotificationCount.toString()

        if (Anilist.token != null) {
            binding.settingsLogin.visibility = View.GONE
            binding.settingsLogout.visibility = View.VISIBLE
            binding.settingsLogout.setOnClickListener {
                requireContext().customAlertDialog().apply {
                    setTitle(R.string.logout)
                    setMessage(R.string.logout_confirm)
                    setPosButton(R.string.yes) {
                        Anilist.removeSavedToken()
                        startMainActivity(requireActivity())
                    }
                    setNegButton(R.string.no)
                    show()
                }
            }
            binding.settingsUsername.text = if (isRescueMode) MAL.username ?: "MAL User" else Anilist.username
            binding.settingsUserAvatar.loadImage(if (isRescueMode) MAL.avatar else Anilist.avatar)
        } else {
            binding.settingsUsername.visibility = View.GONE
            binding.settingsLogin.setText(R.string.account_login)
            binding.settingsLogin.setOnClickListener {
                dismiss()
                Anilist.loginIntent(requireActivity())
            }
        }

        binding.settingsUserAvatar.setOnClickListener {
            if (isRescueMode) {
                val malUsername = MAL.username
                if (!malUsername.isNullOrBlank()) {
                    openLinkInCustomTab("https://myanimelist.net/profile/$malUsername")
                } else {
                    snackString(getString(R.string.rescue_mode_active))
                }
                return@setOnClickListener
            }
            ContextCompat.startActivity(
                requireContext(), Intent(requireContext(), ProfileActivity::class.java)
                    .putExtra("userId", Anilist.userid), null
            )
            // like every other entry: the menu closes, so coming back lands on a clean page
            dismiss()
        }

        val incognitoTile = ModeTile(
            binding.settingsIncognito,
            binding.settingsIncognitoIcon,
            binding.settingsIncognitoLabel,
        )
        val rescueTile = ModeTile(
            binding.settingsRescueMode,
            binding.settingsRescueIcon,
            binding.settingsRescueLabel,
        )
        val offlineTile = ModeTile(
            binding.settingsDownloads,
            binding.settingsOfflineIcon,
            binding.settingsOfflineLabel,
        )

        fun updateModeHint() {
            val summary = formatActiveModeSummary(
                incognito = incognitoTile.checked,
                rescue = rescueTile.checked,
                offline = offlineTile.checked,
                incognitoHint = getString(R.string.mode_hint_incognito),
                rescueHint = getString(R.string.mode_hint_rescue),
                offlineHint = getString(R.string.mode_hint_offline),
            )
            binding.settingsModeHint.isVisible = summary != null
            binding.settingsModeHint.text = summary.orEmpty()
        }

        applyTileState(incognitoTile, PrefManager.getVal(PrefName.Incognito), animate = false)
        applyTileState(rescueTile, isRescueMode, animate = false)
        applyTileState(offlineTile, PrefManager.getVal(PrefName.OfflineMode), animate = false)
        updateModeHint()

        binding.settingsIncognito.setOnClickListener { v ->
            val next = !incognitoTile.checked
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            applyTileState(incognitoTile, next, animate = true)
            updateModeHint()
            if (isAdded) {
                PrefManager.setVal(PrefName.Incognito, next)
                incognitoNotification(requireContext())
            }
        }

        // Works signed out: browsing uses public MAL data, a MAL account only adds lists and tracking.
        binding.settingsRescueMode.setOnClickListener { v ->
            val next = !rescueTile.checked
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            applyTileState(rescueTile, next, animate = true)
            updateModeHint()
            PrefManager.setVal(PrefName.RescueMode, next)
            val main = activity as? MainActivity
            dismiss()
            main?.serviceChanged() ?: MainActivity.accountChanged()
        }

        binding.settingsDownloads.setOnClickListener { v ->
            if (switchingOffline) return@setOnClickListener
            switchingOffline = true
            val next = !offlineTile.checked
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            applyTileState(offlineTile, next, animate = true)
            updateModeHint()
            binding.root.postDelayed({
                val currentActivity = activity
                // Ensure fragment is added and activity is not null
                if (currentActivity != null && isAdded) {
                    // Set first: the started activity reads it in onCreate.
                    PrefManager.setVal(PrefName.OfflineMode, next)
                    // Replace the task so repeated toggles don't stack activities.
                    val switchFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    when (pageType) {
                        PageType.MANGA -> {
                            val intent = Intent(currentActivity, NoInternet::class.java)
                            intent.putExtra(
                                "FRAGMENT_CLASS_NAME",
                                OfflineMangaFragment::class.java.name
                            )
                            startActivity(intent.addFlags(switchFlags))
                        }

                        PageType.ANIME -> {
                            val intent = Intent(currentActivity, NoInternet::class.java)
                            intent.putExtra(
                                "FRAGMENT_CLASS_NAME",
                                OfflineAnimeFragment::class.java.name
                            )
                            startActivity(intent.addFlags(switchFlags))
                        }

                        PageType.HOME -> {
                            val intent = Intent(currentActivity, NoInternet::class.java)
                            intent.putExtra("FRAGMENT_CLASS_NAME", LocalFragment::class.java.name)
                            startActivity(intent.addFlags(switchFlags))
                        }

                        PageType.OfflineMANGA -> {
                            val intent = Intent(currentActivity, MainActivity::class.java)
                            intent.putExtra("FRAGMENT_CLASS_NAME", MangaFragment::class.java.name)
                            startActivity(intent.addFlags(switchFlags))
                        }

                        PageType.OfflineHOME -> {
                            val intent = Intent(currentActivity, MainActivity::class.java)
                            intent.putExtra(
                                "FRAGMENT_CLASS_NAME",
                                if (Anilist.token != null) HomeFragment::class.java.name else LoginFragment::class.java.name
                            )
                            startActivity(intent.addFlags(switchFlags))
                        }

                        PageType.OfflineANIME -> {
                            val intent = Intent(currentActivity, MainActivity::class.java)
                            intent.putExtra("FRAGMENT_CLASS_NAME", AnimeFragment::class.java.name)
                            startActivity(intent.addFlags(switchFlags))
                        }
                    }

                    dismiss()
                } else {
                    switchingOffline = false
                }
            }, 300)
        }

        binding.settingsExtensionSettings.setSafeOnClickListener {
            startActivity(Intent(activity, ExtensionsActivity::class.java))
            dismiss()
        }

        binding.settingsThemes.setSafeOnClickListener {
            startActivity(Intent(activity, ani.dantotsu.animethemes.ThemesActivity::class.java))
            dismiss()
        }

        binding.settingsDownloadQueue.setSafeOnClickListener {
            startActivity(Intent(activity, DownloadQueueActivity::class.java))
            dismiss()
        }

        binding.settingsSettings.setSafeOnClickListener {
            startActivity(Intent(activity, SettingsActivity::class.java))
            dismiss()
        }

        binding.settingsActivity.setSafeOnClickListener {
            if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                snackString(getString(R.string.rescue_mode_active))
                return@setSafeOnClickListener
            }
            startActivity(Intent(activity, FeedActivity::class.java))
            dismiss()
        }

        binding.settingsNotification.setOnClickListener {
            if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                snackString(getString(R.string.rescue_mode_active))
                return@setOnClickListener
            }
            startActivity(Intent(activity, NotificationActivity::class.java))
            dismiss()
        }
    }

    private fun applyTileState(tile: ModeTile, checked: Boolean, animate: Boolean) {
        tile.checked = checked
        ViewCompat.setAccessibilityDelegate(tile.card, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(
                host: View,
                info: AccessibilityNodeInfoCompat
            ) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                info.isChecked = tile.checked
            }
        })

        val d = resources.displayMetrics.density
        val targetRadius = (if (checked) TILE_ON_CORNER_DP else TILE_OFF_CORNER_DP) * d
        val targetBg = MaterialColors.getColor(
            tile.card,
            if (checked) com.google.android.material.R.attr.colorSecondaryContainer
            else com.google.android.material.R.attr.colorSurfaceContainerHigh
        )
        val targetFg = MaterialColors.getColor(
            tile.card,
            if (checked) com.google.android.material.R.attr.colorOnSecondaryContainer
            else com.google.android.material.R.attr.colorOnSurfaceVariant
        )

        tileAnimators.remove(tile.card)?.cancel()
        if (!animate || !tile.card.isLaidOut || !tile.card.isShown) {
            tile.card.radius = targetRadius
            tile.card.setCardBackgroundColor(targetBg)
            tile.icon.imageTintList = ColorStateList.valueOf(targetFg)
            tile.label.setTextColor(targetFg)
            return
        }

        val startRadius = tile.card.radius
        val startBg = tile.card.cardBackgroundColor.defaultColor
        val startFg = tile.label.currentTextColor
        val blend = ArgbEvaluator()
        tileAnimators[tile.card] = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = TILE_ANIM_MS
            addUpdateListener { anim ->
                val f = anim.animatedFraction
                tile.card.radius = startRadius + (targetRadius - startRadius) * f
                tile.card.setCardBackgroundColor(blend.evaluate(f, startBg, targetBg) as Int)
                val fg = blend.evaluate(f, startFg, targetFg) as Int
                tile.icon.imageTintList = ColorStateList.valueOf(fg)
                tile.label.setTextColor(fg)
            }
            start()
        }
    }

    override fun onDestroyView() {
        tileAnimators.values.forEach { it.cancel() }
        tileAnimators.clear()
        switchingOffline = false
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val TILE_OFF_CORNER_DP = 28f
        private const val TILE_ON_CORNER_DP = 16f
        private const val TILE_ANIM_MS = 150L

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
