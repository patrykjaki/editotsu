package ani.dantotsu.home

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.cloudstream.CloudstreamRepositoryManager
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.ActivityOnboardingBinding
import ani.dantotsu.databinding.PageOnboardingAccountBinding
import ani.dantotsu.databinding.PageOnboardingReposBinding
import ani.dantotsu.databinding.PageOnboardingThemeBinding
import ani.dantotsu.databinding.PageOnboardingWelcomeBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.AddRepositoryBottomSheet
import ani.dantotsu.settings.ThemeSwatchPicker
import ani.dantotsu.settings.UserInterfaceSettingsActivity
import ani.dantotsu.settings.data.BackupRestore
import ani.dantotsu.settings.data.BetaMigrationClient
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.followThemeStatusBarIcons
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import eltos.simpledialogfragment.SimpleDialog
import eltos.simpledialogfragment.color.SimpleColorDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OnboardingActivity : AppCompatActivity(), SimpleDialog.OnDialogResultListener {

    private lateinit var binding: ActivityOnboardingBinding
    private var currentPage = 0
    private var betaAvailable = false
    private var isManualReplay = false
    private var logoAnimated = false

    private val openBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw IllegalStateException("Error reading backup file")
                val name = DocumentFile.fromSingleUri(this, uri)?.name ?: "settings.ani"
                BackupRestore.restore(
                    activity = this,
                    bytes = bytes,
                    name = name,
                    onBeforeRestart = { PrefManager.setVal(PrefName.OnboardingDone, true) },
                )
            } catch (e: Exception) {
                Logger.log(e)
                toast(R.string.error_importing_settings)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        enableEdgeToEdge()
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)
        followThemeStatusBarIcons()

        isManualReplay = intent.getBooleanExtra(EXTRA_MANUAL_REPLAY, false)
        currentPage = savedInstanceState?.getInt(STATE_PAGE, 0)?.coerceIn(0, PAGE_COUNT - 1) ?: 0

        setupInsets()
        setupPager()
        setupNavigation()
        updateChrome(currentPage)

        lifecycleScope.launch {
            val hasBeta = withContext(Dispatchers.IO) {
                BetaMigrationClient.hasMigratableBeta(applicationContext)
            }
            if (isFinishing || isDestroyed) return@launch
            betaAvailable = hasBeta
            binding.onboardingPager.adapter?.notifyItemChanged(PAGE_WELCOME)
        }

        onBackPressedDispatcher.addCallback(this) {
            if (binding.onboardingPager.currentItem > 0) {
                binding.onboardingPager.currentItem -= 1
            } else {
                finish()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PAGE, binding.onboardingPager.currentItem)
    }

    override fun onResult(dialogTag: String, which: Int, extras: Bundle): Boolean {
        if (which == SimpleDialog.OnDialogResultListener.BUTTON_POSITIVE &&
            dialogTag == UserInterfaceSettingsActivity.COLOR_PICKER
        ) {
            val color = extras.getInt(SimpleColorDialog.COLOR)
            PrefManager.setVal(PrefName.CustomThemeInt, color)
            PrefManager.setVal(PrefName.UseCustomTheme, true)
            PrefManager.setVal(PrefName.UseMaterialYou, false)
            recreateForTheme()
        }
        return true
    }

    private fun setupInsets() {
        val topPadBase = binding.onboardingTopBar.paddingTop
        val bottomPadBase = binding.onboardingBottomBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardingRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            binding.onboardingTopBar.updatePadding(top = topPadBase + bars.top)
            binding.onboardingBottomBar.updatePadding(bottom = bottomPadBase + maxOf(bars.bottom, ime.bottom))
            insets
        }
        ViewCompat.requestApplyInsets(binding.onboardingRoot)
    }

    private fun setupPager() {
        binding.onboardingPager.adapter = OnboardingPagerAdapter()
        binding.onboardingPager.offscreenPageLimit = 1
        binding.onboardingPager.setCurrentItem(currentPage, false)
        binding.onboardingPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                currentPage = position
                updateChrome(position)
            }
        })
    }

    private fun setupNavigation() {
        binding.onboardingSkipButton.setOnClickListener { finishOnboarding() }
        binding.onboardingBackButton.setOnClickListener {
            val item = binding.onboardingPager.currentItem
            if (item > 0) binding.onboardingPager.setCurrentItem(item - 1, true)
        }
        binding.onboardingNextButton.setOnClickListener {
            val item = binding.onboardingPager.currentItem
            if (item < PAGE_COUNT - 1) {
                binding.onboardingPager.setCurrentItem(item + 1, true)
            } else {
                finishOnboarding()
            }
        }
    }

    private fun updateChrome(position: Int) {
        val activeColor = ColorStateList.valueOf(getThemeColor(androidx.appcompat.R.attr.colorPrimary))
        val inactiveColor = ColorStateList.valueOf(getThemeColor(com.google.android.material.R.attr.colorSurfaceContainerHighest))
        val bars = listOf(binding.storyBar0, binding.storyBar1, binding.storyBar2, binding.storyBar3)
        bars.forEachIndexed { index, view ->
            view.backgroundTintList = if (index <= position) activeColor else inactiveColor
        }
        binding.onboardingSkipButton.visibility = if (position == PAGE_COUNT - 1) View.INVISIBLE else View.VISIBLE
        binding.onboardingBackButton.visibility = if (position == 0) View.INVISIBLE else View.VISIBLE
        binding.onboardingNextButton.setText(
            if (position == PAGE_COUNT - 1) R.string.onboarding_get_started else R.string.onboarding_next
        )
    }

    private fun finishOnboarding() {
        if (!isManualReplay) {
            PrefManager.setVal(PrefName.OnboardingDone, true)
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            )
        }
        finish()
    }

    private fun recreateForTheme() {
        recreate()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private fun openColorPicker() {
        val originalColor: Int = PrefManager.getVal(PrefName.CustomThemeInt)
        SimpleColorDialog.build().title(R.string.custom_theme)
            .colorPreset(originalColor)
            .colors(this, SimpleColorDialog.MATERIAL_COLOR_PALLET)
            .allowCustom(true).showOutline(0x46000000).gridNumColumn(5)
            .choiceMode(SimpleColorDialog.SINGLE_CHOICE).neg()
            .show(this, UserInterfaceSettingsActivity.COLOR_PICKER)
    }

    private fun isDarkModeActive(): Boolean {
        val mode: Int = PrefManager.getVal(PrefName.DarkMode)
        if (mode == 2) return true
        if (mode == 1) return false
        return (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    }

    private inner class OnboardingPagerAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount(): Int = PAGE_COUNT
        override fun getItemViewType(position: Int): Int = position

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                PAGE_WELCOME -> WelcomeHolder(PageOnboardingWelcomeBinding.inflate(inflater, parent, false))
                PAGE_THEME -> ThemeHolder(PageOnboardingThemeBinding.inflate(inflater, parent, false))
                PAGE_ACCOUNT -> AccountHolder(PageOnboardingAccountBinding.inflate(inflater, parent, false))
                else -> RepoHolder(PageOnboardingReposBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (holder) {
                is WelcomeHolder -> bindWelcome(holder.binding)
                is ThemeHolder -> bindTheme(holder.binding)
                is AccountHolder -> bindAccount(holder.binding)
                is RepoHolder -> bindRepos(holder.binding)
            }
        }
    }

    private fun bindWelcome(b: PageOnboardingWelcomeBinding) {
        if (!logoAnimated) {
            logoAnimated = true
            (b.onboardingLogo.drawable as? Animatable)?.start()
        }
        b.onboardingBetaCard.isVisible = betaAvailable
        b.onboardingBetaImportButton.setOnClickListener {
            b.onboardingBetaImportButton.isEnabled = false
            b.onboardingBetaProgress.isVisible = true
            BetaMigrationClient.importFromBetaAsync(this) {
                if (isFinishing || isDestroyed) return@importFromBetaAsync
                b.onboardingBetaImportButton.isEnabled = true
                b.onboardingBetaProgress.isVisible = false
            }
        }
        b.onboardingRestoreBackupBtn.setOnClickListener {
            openBackupLauncher.launch(arrayOf("*/*"))
        }
    }

    private fun bindTheme(b: PageOnboardingThemeBinding) {
        val currentMode: Int = PrefManager.getVal(PrefName.DarkMode)
        val initialCheck = when (currentMode) {
            1 -> b.onboardingModeLight.id
            2 -> b.onboardingModeDark.id
            else -> b.onboardingModeAuto.id
        }
        b.onboardingDarkModeGroup.check(initialCheck)
        b.onboardingDarkModeGroup.clearOnButtonCheckedListeners()
        b.onboardingDarkModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val nextMode = when (checkedId) {
                b.onboardingModeLight.id -> 1
                b.onboardingModeDark.id -> 2
                else -> 0
            }
            if (nextMode == PrefManager.getVal<Int>(PrefName.DarkMode)) return@addOnButtonCheckedListener
            if (nextMode == 1) PrefManager.setVal(PrefName.UseOLED, false)
            PrefManager.setVal(PrefName.DarkMode, nextMode)
            initActivity(this)
            recreateForTheme()
        }

        b.onboardingThemePicker.themePickerIcon.isVisible = false
        ThemeSwatchPicker.bind(
            activity = this,
            root = b.onboardingThemePicker.root,
            onPickColor = ::openColorPicker,
            onThemeChanged = ::recreateForTheme,
        )

        val darkActive = isDarkModeActive()
        b.onboardingOledRow.isEnabled = darkActive
        b.onboardingOledRow.alpha = if (darkActive) 1f else 0.5f
        b.onboardingOledSwitch.isEnabled = darkActive
        b.onboardingOledSwitch.isChecked = darkActive && PrefManager.getVal(PrefName.UseOLED)
        b.onboardingOledRow.setOnClickListener {
            if (!isDarkModeActive()) return@setOnClickListener
            val next = !b.onboardingOledSwitch.isChecked
            b.onboardingOledSwitch.isChecked = next
            PrefManager.setVal(PrefName.UseOLED, next)
            recreateForTheme()
        }
    }

    private fun bindAccount(b: PageOnboardingAccountBinding) {
        b.onboardingAnilistButton.setOnClickListener {
            PrefManager.setVal(PrefName.OnboardingDone, true)
            PrefManager.setVal(PrefName.RescueMode, false)
            Anilist.loginIntent(this)
            finish()
        }
        b.onboardingMalButton.setOnClickListener {
            PrefManager.setVal(PrefName.OnboardingDone, true)
            PrefManager.setVal(PrefName.RescueMode, true)
            MAL.loginIntent(this)
            finish()
        }
    }

    private fun bindRepos(b: PageOnboardingReposBinding) {
        fun isCloudstream(): Boolean =
            b.onboardingRepoPlatformGroup.checkedButtonId == b.onboardingRepoCloudstream.id

        fun selectedMediaType(): MediaType = when (b.onboardingRepoMediaGroup.checkedButtonId) {
            b.onboardingRepoManga.id -> MediaType.MANGA
            b.onboardingRepoNovel.id -> MediaType.NOVEL
            else -> MediaType.ANIME
        }

        fun updateHelperText() {
            val cloud = isCloudstream()
            b.onboardingRepoMediaGroup.isVisible = !cloud
            b.onboardingRepoInputLayout.error = null
            b.onboardingRepoInputLayout.isErrorEnabled = false
            b.onboardingRepoInputLayout.helperText = getString(
                when {
                    cloud -> R.string.onboarding_repo_helper_cloudstream
                    selectedMediaType() == MediaType.NOVEL -> R.string.onboarding_repo_helper_novel
                    else -> R.string.onboarding_repo_helper
                }
            )
        }

        b.onboardingRepoPlatformGroup.clearOnButtonCheckedListeners()
        b.onboardingRepoPlatformGroup.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked) updateHelperText()
        }
        b.onboardingRepoMediaGroup.clearOnButtonCheckedListeners()
        b.onboardingRepoMediaGroup.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked) updateHelperText()
        }
        updateHelperText()

        fun submitRepo() {
            val raw = b.onboardingRepoInput.text?.toString()?.trim().orEmpty()
            if (raw.isBlank()) return
            if (isCloudstream()) {
                b.onboardingRepoInputLayout.error = null
                b.onboardingRepoInputLayout.isErrorEnabled = false
                b.onboardingRepoAddButton.isEnabled = false
                lifecycleScope.launch {
                    val repo = withContext(Dispatchers.IO) {
                        CloudstreamRepositoryManager.addRepository(raw)
                    }
                    if (isFinishing || isDestroyed) return@launch
                    b.onboardingRepoAddButton.isEnabled = true
                    if (repo != null) {
                        b.onboardingRepoInput.text?.clear()
                        b.onboardingRepoStatus.isVisible = true
                        b.onboardingRepoStatusText.setText(R.string.onboarding_repo_added)
                    } else {
                        b.onboardingRepoInputLayout.isErrorEnabled = true
                        b.onboardingRepoInputLayout.error = getString(R.string.onboarding_repo_cloudstream_error)
                    }
                }
                return
            }

            val mediaType = selectedMediaType()
            val error = AddRepositoryBottomSheet.isValidUrl(raw, mediaType)
            if (error != null) {
                b.onboardingRepoInputLayout.isErrorEnabled = true
                b.onboardingRepoInputLayout.error = error
                return
            }
            b.onboardingRepoInputLayout.error = null
            b.onboardingRepoInputLayout.isErrorEnabled = false
            val finalUrl = AddRepositoryBottomSheet.getRepoUrl(raw)
            val pref = when (mediaType) {
                MediaType.MANGA -> PrefName.MangaExtensionRepos
                MediaType.NOVEL -> PrefName.NovelExtensionRepos
                MediaType.ANIME -> PrefName.AnimeExtensionRepos
            }
            AddRepositoryBottomSheet.addRepoWarning(this) {
                val existing = PrefManager.getVal<Set<String>>(pref).toMutableSet()
                val added = existing.add(finalUrl)
                if (added) PrefManager.setVal(pref, existing)
                b.onboardingRepoInput.text?.clear()
                b.onboardingRepoStatus.isVisible = true
                b.onboardingRepoStatusText.setText(
                    if (added) R.string.onboarding_repo_added else R.string.onboarding_repo_already_added
                )
            }
        }

        b.onboardingRepoInputLayout.setEndIconOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            if (clipText.isNotEmpty()) {
                b.onboardingRepoInput.setText(clipText)
                b.onboardingRepoInput.setSelection(clipText.length)
                b.onboardingRepoInputLayout.error = null
                b.onboardingRepoInputLayout.isErrorEnabled = false
            }
        }
        b.onboardingRepoInput.setOnEditorActionListener { _, action, event ->
            if (action == EditorInfo.IME_ACTION_DONE ||
                (event?.action == KeyEvent.ACTION_UP && event.keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                submitRepo()
                true
            } else {
                false
            }
        }
        b.onboardingRepoAddButton.setOnClickListener { submitRepo() }
    }

    private class WelcomeHolder(val binding: PageOnboardingWelcomeBinding) : RecyclerView.ViewHolder(binding.root)
    private class ThemeHolder(val binding: PageOnboardingThemeBinding) : RecyclerView.ViewHolder(binding.root)
    private class AccountHolder(val binding: PageOnboardingAccountBinding) : RecyclerView.ViewHolder(binding.root)
    private class RepoHolder(val binding: PageOnboardingReposBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        const val EXTRA_MANUAL_REPLAY = "manual_replay"
        private const val STATE_PAGE = "onboarding_page"
        private const val PAGE_COUNT = 4
        private const val PAGE_WELCOME = 0
        private const val PAGE_THEME = 1
        private const val PAGE_ACCOUNT = 2
    }
}
