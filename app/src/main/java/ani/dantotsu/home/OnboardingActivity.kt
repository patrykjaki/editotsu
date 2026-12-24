package ani.dantotsu.home

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.cloudstream.CloudstreamExtensionManager
import ani.dantotsu.cloudstream.CloudstreamRepositoryManager
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.ActivityOnboardingBinding
import ani.dantotsu.databinding.ItemOnboardingRowBinding
import ani.dantotsu.databinding.PageOnboardingAccountBinding
import ani.dantotsu.databinding.PageOnboardingDoneBinding
import ani.dantotsu.databinding.PageOnboardingPermissionsBinding
import ani.dantotsu.databinding.PageOnboardingReposBinding
import ani.dantotsu.databinding.PageOnboardingStorageBinding
import ani.dantotsu.databinding.PageOnboardingThemeBinding
import ani.dantotsu.databinding.PageOnboardingWelcomeBinding
import ani.dantotsu.databinding.ViewOnboardingHeaderBinding
import ani.dantotsu.hasNotificationPermission
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaType
import ani.dantotsu.others.ShapeMorphView
import ani.dantotsu.settings.AddRepositoryBottomSheet
import ani.dantotsu.settings.AppearanceScreen
import ani.dantotsu.settings.FAQActivity
import ani.dantotsu.settings.data.BackupRestore
import ani.dantotsu.settings.data.BetaMigrationClient
import ani.dantotsu.settings.data.DataScreen
import ani.dantotsu.settings.rows.RowAdapter
import ani.dantotsu.settings.rows.ScreenItems
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.screens.PlayerScreen
import ani.dantotsu.settings.screens.ReaderScreen
import ani.dantotsu.settings.screens.SourcesScreen
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.followThemeStatusBarIcons
import ani.dantotsu.util.LauncherWrapper
import ani.dantotsu.util.LinkHandling
import com.google.android.material.shape.MaterialShapes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OnboardingActivity : AppCompatActivity(), SettingsHost {

    override val activity: AppCompatActivity get() = this

    private lateinit var binding: ActivityOnboardingBinding
    private lateinit var folderPicker: LauncherWrapper
    private var themeRows: RowAdapter? = null
    private var styleRows: RowAdapter? = null
    private var storageRows: RowAdapter? = null
    private var welcomeBinding: PageOnboardingWelcomeBinding? = null
    private var permissionsBinding: PageOnboardingPermissionsBinding? = null
    private var accountBinding: PageOnboardingAccountBinding? = null
    private var currentPage = 0
    private val pageScrolls = mutableMapOf<Int, Int>()
    private var betaAvailable = false
    private var isManualReplay = false
    private var fromSplash = false
    private var splashIntroPlayed = false
    /** The page may be bound again while the intro moves its views, e.g. once the beta is found. */
    private var splashIntroRunning = false
    private var splashExited = false
    private var splashIntroStart: (() -> Unit)? = null
    private var logoAnimated = false
    private var pendingAuthProvider: String? = null
    private var savedRepoCloudstream = false
    private var savedRepoMediaIndex = 0
    private var savedRepoInput = ""
    private var cloudstreamJob: Job? = null

    private val openBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@registerForActivityResult
            BackupRestore.restoreFromUriAsync(
                activity = this,
                uri = uri,
                onBeforeRestart = { PrefManager.setVal(PrefName.OnboardingDone, true) },
            )
        }

    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // After two refusals Android stops asking and answers at once; settings is the way left.
            if (!granted && !notifRationaleBefore && !canExplainNotifications()) openNotificationSettings()
            permissionsBinding?.let(::bindPermissions)
        }
    private var notifRationaleBefore = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        enableEdgeToEdge()
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)
        followThemeStatusBarIcons()

        folderPicker = LauncherWrapper(this, ActivityResultContracts.OpenDocumentTree())
        folderPicker.registerForCallback { refresh() }

        isManualReplay = intent.getBooleanExtra(EXTRA_MANUAL_REPLAY, false)
        fromSplash = intent.getBooleanExtra(EXTRA_FROM_SPLASH, false)
        splashIntroPlayed = savedInstanceState?.getBoolean(STATE_SPLASH_INTRO_PLAYED, false) ?: false
        val animationsEnabled = runCatching {
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        }.getOrDefault(true)
        if (!animationsEnabled) splashIntroPlayed = true
        if (fromSplash && !splashIntroPlayed) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            }
            binding.onboardingTopBar.alpha = 0f
            binding.onboardingBottomBar.alpha = 0f
        }
        currentPage = savedInstanceState?.getInt(STATE_PAGE, 0)?.coerceIn(0, PAGE_COUNT - 1) ?: 0
        if (fromSplash && !splashIntroPlayed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android asks for this when the activity resumes, before the first page is bound.
            // Set later, it plays its own fade and the logo blinks.
            splashScreen.setOnExitAnimationListener { view ->
                view.remove()
                splashExited = true
                splashIntroStart?.invoke()
            }
        }
        logoAnimated = savedInstanceState?.getBoolean(STATE_LOGO_ANIMATED, false) ?: false
        pendingAuthProvider = savedInstanceState?.getString(STATE_PENDING_AUTH)
        savedRepoCloudstream = savedInstanceState?.getBoolean(STATE_REPO_CLOUDSTREAM, false) ?: false
        savedRepoMediaIndex = savedInstanceState?.getInt(STATE_REPO_MEDIA, 0) ?: 0
        savedRepoInput = savedInstanceState?.getString(STATE_REPO_INPUT).orEmpty()

        setupInsets()
        setupPager()
        setupNavigation()
        updateChrome(currentPage)

        lifecycleScope.launch {
            val hasBeta = withContext(Dispatchers.IO) {
                BetaMigrationClient.hasMigratableBeta(applicationContext)
            }
            if (isFinishing || isDestroyed) return@launch
            if (hasBeta != betaAvailable) {
                betaAvailable = hasBeta
                welcomeBinding?.let(::bindWelcome)
            }
        }

        onBackPressedDispatcher.addCallback(this) {
            if (binding.onboardingPager.currentItem > 0) {
                binding.onboardingPager.currentItem -= 1
            } else {
                finish()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePendingAuthReturn()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        permissionsBinding?.let(::bindPermissions)
        accountBinding?.let(::bindAccount)
        handlePendingAuthReturn()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PAGE, binding.onboardingPager.currentItem)
        outState.putBoolean(STATE_LOGO_ANIMATED, logoAnimated)
        outState.putBoolean(STATE_SPLASH_INTRO_PLAYED, splashIntroPlayed)
        outState.putString(STATE_PENDING_AUTH, pendingAuthProvider)
        outState.putBoolean(STATE_REPO_CLOUDSTREAM, savedRepoCloudstream)
        outState.putInt(STATE_REPO_MEDIA, savedRepoMediaIndex)
        outState.putString(STATE_REPO_INPUT, savedRepoInput)
    }

    override fun refresh() {
        themeRows?.submitList(ScreenItems.build(listOf(AppearanceScreen.onboardingThemeSection()), emptySet()))
        styleRows?.submitList(ScreenItems.build(listOf(onboardingStyleSection()), emptySet()))
        storageRows?.submitList(
            ScreenItems.build(
                listOf(
                    DataScreen.onboardingStorageBackupSection { folderPicker.launch() }
                ),
                emptySet(),
            )
        )
    }

    private fun handlePendingAuthReturn() {
        val pending = pendingAuthProvider ?: return
        pendingAuthProvider = null
        val anilistSignedIn = !Anilist.token.isNullOrBlank() || Anilist.userid != null
        val malSignedIn = !MAL.token.isNullOrBlank()
        when {
            pending == AUTH_ANILIST && anilistSignedIn -> {
                PrefManager.setVal(PrefName.RescueMode, false)
                accountBinding?.let(::bindAccount)
                if (currentPage != PAGE_ACCOUNT) {
                    binding.onboardingPager.setCurrentItem(PAGE_ACCOUNT, false)
                }
            }
            pending == AUTH_MAL && malSignedIn -> {
                binding.onboardingPager.setCurrentItem(PAGE_REPOS, true)
            }
            else -> {
                if (binding.onboardingPager.currentItem != PAGE_ACCOUNT) {
                    binding.onboardingPager.setCurrentItem(PAGE_ACCOUNT, false)
                }
            }
        }
    }

    private fun setupInsets() {
        val topPadBase = binding.onboardingTopBar.paddingTop
        val bottomPadBase = binding.onboardingBottomBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardingRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val imeVisible = ime.bottom > bars.bottom
            binding.onboardingTopBar.updatePadding(top = topPadBase + bars.top)
            binding.onboardingBottomBar.isVisible = !imeVisible
            binding.onboardingBottomBar.updatePadding(bottom = bottomPadBase + bars.bottom)
            binding.onboardingPager.updatePadding(bottom = if (imeVisible) ime.bottom else 0)
            insets
        }
        ViewCompat.requestApplyInsets(binding.onboardingRoot)
    }

    private fun setupPager() {
        binding.onboardingSteps.steps = PAGE_COUNT
        binding.onboardingBadge.setSteps(BADGES)
        binding.onboardingPager.adapter = OnboardingPagerAdapter()
        binding.onboardingPager.offscreenPageLimit = 1
        ((binding.onboardingPager.getChildAt(0) as? RecyclerView)?.itemAnimator as? SimpleItemAnimator)
            ?.supportsChangeAnimations = false
        binding.onboardingPager.setCurrentItem(currentPage, false)
        showProgress(currentPage.toFloat())
        binding.onboardingPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                showProgress(position + positionOffset)
            }

            override fun onPageSelected(position: Int) {
                currentPage = position
                updateChrome(position)
                if (position != PAGE_REPOS) hideKeyboard()
            }
        })
    }

    private fun showProgress(progress: Float) {
        binding.onboardingSteps.progress = progress
        binding.onboardingBadge.progress = progress
        placeBadge()
    }

    /** The badge scrolls away with the page it belongs to, and between two pages while they slide. */
    private fun placeBadge() {
        val progress = binding.onboardingBadge.progress
        val page = progress.toInt()
        val from = pageScrolls[page] ?: 0
        val to = pageScrolls[page + 1] ?: from
        binding.onboardingBadge.translationY = -(from + (to - from) * (progress - page))
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        currentFocus?.windowToken?.let { imm.hideSoftInputFromWindow(it, 0) }
    }

    private fun setupNavigation() {
        binding.onboardingBackButton.setOnClickListener {
            currentFocus?.clearFocus()
            if (currentPage == PAGE_WELCOME) {
                openBackupLauncher.launch(arrayOf("*/*"))
            } else {
                binding.onboardingPager.setCurrentItem((currentPage - 1).coerceAtLeast(0), true)
            }
        }
        binding.onboardingNextButton.setOnClickListener {
            currentFocus?.clearFocus()
            if (currentPage < PAGE_COUNT - 1) {
                binding.onboardingPager.setCurrentItem((currentPage + 1).coerceAtMost(PAGE_COUNT - 1), true)
            } else {
                finishOnboarding()
            }
        }
    }

    private fun updateChrome(position: Int) {
        binding.onboardingSteps.contentDescription =
            getString(R.string.onboarding_step, position + 1, PAGE_COUNT)
        when (position) {
            PAGE_WELCOME -> {
                binding.onboardingBackButton.setText(R.string.onboarding_restore_backup_short)
                binding.onboardingBackButton.setIconResource(R.drawable.backup_restore)
                binding.onboardingNextButton.setText(R.string.onboarding_get_started)
            }
            PAGE_DONE -> {
                binding.onboardingBackButton.setText(R.string.onboarding_back)
                binding.onboardingBackButton.icon = null
                binding.onboardingNextButton.setText(R.string.onboarding_open_app)
            }
            else -> {
                binding.onboardingBackButton.setText(R.string.onboarding_back)
                binding.onboardingBackButton.icon = null
                binding.onboardingNextButton.setText(R.string.onboarding_next)
            }
        }
    }

    private fun finishOnboarding() {
        if (!isManualReplay) {
            PrefManager.setVal(PrefName.OnboardingDone, true)
            // The permissions step offered this already.
            PrefManager.setVal(PrefName.AllowOpeningLinks, true)
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            )
        }
        finish()
    }

    private inner class OnboardingPagerAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount(): Int = PAGE_COUNT
        override fun getItemViewType(position: Int): Int = position

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                PAGE_WELCOME -> WelcomeHolder(PageOnboardingWelcomeBinding.inflate(inflater, parent, false))
                PAGE_THEME, PAGE_STYLE -> ThemeHolder(PageOnboardingThemeBinding.inflate(inflater, parent, false))
                PAGE_PERMISSIONS -> PermissionsHolder(PageOnboardingPermissionsBinding.inflate(inflater, parent, false))
                PAGE_STORAGE -> StorageHolder(PageOnboardingStorageBinding.inflate(inflater, parent, false))
                PAGE_ACCOUNT -> AccountHolder(PageOnboardingAccountBinding.inflate(inflater, parent, false))
                PAGE_REPOS -> RepoHolder(PageOnboardingReposBinding.inflate(inflater, parent, false))
                else -> DoneHolder(PageOnboardingDoneBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            (holder.itemView as NestedScrollView).let { page ->
                pageScrolls[position] = page.scrollY
                page.setOnScrollChangeListener(
                    NestedScrollView.OnScrollChangeListener { _, _, y, _, _ ->
                        pageScrolls[position] = y
                        placeBadge()
                    }
                )
            }
            when (holder) {
                is WelcomeHolder -> bindWelcome(holder.binding)
                is ThemeHolder -> if (position == PAGE_THEME) bindTheme(holder.binding) else bindStyle(holder.binding)
                is PermissionsHolder -> bindPermissions(holder.binding)
                is StorageHolder -> bindStorage(holder.binding)
                is AccountHolder -> bindAccount(holder.binding)
                is RepoHolder -> bindRepos(holder.binding)
                is DoneHolder -> bindDone(holder.binding)
            }
        }
    }

    private fun bindHeader(b: ViewOnboardingHeaderBinding, @StringRes title: Int, @StringRes subtitle: Int) {
        b.onboardingHeaderTitle.setText(title)
        b.onboardingHeaderSubtitle.setText(subtitle)
    }

    /** Fills a row; [onAction] null leaves the action visible but disabled. */
    private fun bindRow(
        b: ItemOnboardingRowBinding,
        @DrawableRes icon: Int,
        @StringRes title: Int,
        desc: CharSequence,
        done: Boolean,
        @StringRes action: Int = R.string.onboarding_perm_grant,
        onAction: (() -> Unit)?,
    ) {
        b.onboardingRowIcon.setImageResource(icon)
        b.onboardingRowTitle.setText(title)
        b.onboardingRowDesc.text = desc
        b.onboardingRowDone.isVisible = done
        b.onboardingRowAction.isVisible = !done && onAction != null
        b.onboardingRowAction.setText(action)
        // Every row's button reads the same; name what it is for.
        b.onboardingRowAction.contentDescription = "${getString(action)}, ${getString(title)}"
        b.onboardingRowAction.setOnClickListener { onAction?.invoke() }
    }

    private fun applyCards(rows: List<ItemOnboardingRowBinding>) = rows.forEachIndexed { index, row ->
        SettingsCards.apply(row.root, first = index == 0, last = index == rows.lastIndex)
    }

    private fun canExplainNotifications(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)

    private fun openNotificationSettings() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
        }
    }

    /** Moves the logo from where the splash screen left it to its place, then brings in the rest. */
    private fun startSplashIntro(b: PageOnboardingWelcomeBinding, delay: Long) {
        val ease = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
        b.onboardingLogo.animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(delay)
            .setDuration(560L)
            .setInterpolator(ease)
            .withEndAction { splashIntroRunning = false }
            .start()
        b.onboardingWelcomeTitle.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delay + 140L)
            .setDuration(440L)
            .setInterpolator(ease)
            .start()
        b.onboardingWelcomeSubtitle.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delay + 240L)
            .setDuration(400L)
            .setInterpolator(ease)
            .start()
        binding.onboardingTopBar.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delay + 300L)
            .setDuration(420L)
            .setInterpolator(ease)
            .start()
        binding.onboardingBottomBar.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delay + 300L)
            .setDuration(420L)
            .setInterpolator(ease)
            .start()
        b.onboardingBetaCard.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delay + 340L)
            .setDuration(420L)
            .setInterpolator(ease)
            .start()
    }

    private fun bindWelcome(b: PageOnboardingWelcomeBinding) {
        welcomeBinding = b
        if (fromSplash && !splashIntroPlayed) {
            splashIntroPlayed = true
            splashIntroRunning = true
            logoAnimated = true
            b.onboardingWelcomeTitle.alpha = 0f
            b.onboardingWelcomeSubtitle.alpha = 0f
            b.onboardingBetaCard.alpha = 0f
            b.onboardingLogo.doOnPreDraw {
                val rootLoc = IntArray(2)
                val logoLoc = IntArray(2)
                binding.onboardingRoot.getLocationInWindow(rootLoc)
                b.onboardingLogo.getLocationInWindow(logoLoc)
                val dy = (rootLoc[1] + binding.onboardingRoot.height / 2f) -
                    (logoLoc[1] + b.onboardingLogo.height / 2f)
                val density = resources.displayMetrics.density

                b.onboardingLogo.translationY = dy
                b.onboardingLogo.scaleX = SPLASH_LOGO_SCALE
                b.onboardingLogo.scaleY = SPLASH_LOGO_SCALE

                binding.onboardingTopBar.translationY = -16f * density
                binding.onboardingBottomBar.translationY = 24f * density
                b.onboardingWelcomeTitle.translationY = 24f * density
                b.onboardingWelcomeSubtitle.translationY = 18f * density
                b.onboardingBetaCard.translationY = 24f * density

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    // the splash screen already drew this logo at this spot: swap without a fade
                    b.onboardingLogo.showFinished()
                    val start = {
                        if (splashIntroStart != null) {
                            splashIntroStart = null
                            startSplashIntro(b, 0L)
                        }
                    }
                    splashIntroStart = start
                    // no splash screen was shown, e.g. the app was opened from another app
                    if (splashExited) start() else b.onboardingLogo.postDelayed(start, SPLASH_WAIT_MS)
                } else {
                    b.onboardingLogo.play()
                    startSplashIntro(b, 620L)
                }
            }
        } else if (!splashIntroRunning) {
            binding.onboardingTopBar.alpha = 1f
            binding.onboardingTopBar.translationY = 0f
            binding.onboardingBottomBar.alpha = 1f
            binding.onboardingBottomBar.translationY = 0f
            b.onboardingWelcomeTitle.alpha = 1f
            b.onboardingWelcomeTitle.translationY = 0f
            b.onboardingWelcomeSubtitle.alpha = 1f
            b.onboardingWelcomeSubtitle.translationY = 0f
            b.onboardingBetaCard.alpha = 1f
            b.onboardingBetaCard.translationY = 0f
            b.onboardingLogo.translationY = 0f
            b.onboardingLogo.scaleX = 1f
            b.onboardingLogo.scaleY = 1f
            if (!logoAnimated) {
                logoAnimated = true
                b.onboardingLogo.play()
            }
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
    }

    private fun bindSettingsList(list: RecyclerView): RowAdapter {
        if (list.layoutManager == null) {
            list.layoutManager = LinearLayoutManager(this)
            (list.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        }
        return (list.adapter as? RowAdapter) ?: RowAdapter(this).also { list.adapter = it }
    }

    private fun bindTheme(b: PageOnboardingThemeBinding) {
        bindHeader(b.onboardingHeader, R.string.onboarding_theme_title, R.string.onboarding_theme_subtitle)
        themeRows = bindSettingsList(b.onboardingThemeSettingsList)
        refresh()
    }

    private fun bindStyle(b: PageOnboardingThemeBinding) {
        bindHeader(b.onboardingHeader, R.string.onboarding_style_title, R.string.onboarding_style_subtitle)
        styleRows = bindSettingsList(b.onboardingThemeSettingsList)
        refresh()
    }

    private fun bindStorage(b: PageOnboardingStorageBinding) {
        bindHeader(b.onboardingHeader, R.string.onboarding_storage_title, R.string.onboarding_storage_subtitle)
        storageRows = bindSettingsList(b.onboardingStorageSettingsList)
        refresh()
    }

    @SuppressLint("BatteryLife")
    private fun bindPermissions(b: PageOnboardingPermissionsBinding) {
        permissionsBinding = b
        bindHeader(b.onboardingHeader, R.string.onboarding_permissions_title, R.string.onboarding_permissions_subtitle)
        val asksNotifications = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val asksLinks = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        b.onboardingPermNotif.root.isVisible = asksNotifications
        b.onboardingPermLinks.root.isVisible = asksLinks
        applyCards(
            listOfNotNull(
                b.onboardingPermNotif.takeIf { asksNotifications },
                b.onboardingPermInstall,
                b.onboardingPermLinks.takeIf { asksLinks },
                b.onboardingPermBattery,
            )
        )

        if (asksNotifications) {
            bindRow(
                b.onboardingPermNotif,
                R.drawable.ic_round_notifications_active_24,
                R.string.onboarding_perm_notif_title,
                getString(R.string.onboarding_perm_notif_desc),
                done = hasNotificationPermission(this),
            ) {
                notifRationaleBefore = canExplainNotifications()
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        bindRow(
            b.onboardingPermInstall,
            R.drawable.ic_extension,
            R.string.onboarding_perm_install_title,
            getString(R.string.onboarding_perm_install_desc),
            done = packageManager.canRequestPackageInstalls(),
        ) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                )
            }
        }
        if (asksLinks) {
            bindRow(
                b.onboardingPermLinks,
                R.drawable.format_link_24,
                R.string.onboarding_perm_links_title,
                getString(R.string.onboarding_perm_links_desc),
                done = LinkHandling.isOn(this),
            ) { LinkHandling.openSettings(this) }
        }
        val power = getSystemService(Context.POWER_SERVICE) as? PowerManager
        bindRow(
            b.onboardingPermBattery,
            R.drawable.ic_round_sync_24,
            R.string.onboarding_perm_battery_title,
            getString(R.string.onboarding_perm_battery_desc),
            done = power?.isIgnoringBatteryOptimizations(packageName) == true,
        ) {
            val launched = runCatching {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
                )
            }.isSuccess
            if (!launched) {
                runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            }
        }
    }

    private fun bindAccount(b: PageOnboardingAccountBinding) {
        accountBinding = b
        bindHeader(b.onboardingHeader, R.string.onboarding_account_title, R.string.onboarding_account_subtitle)
        applyCards(listOf(b.onboardingAnilist, b.onboardingMal))
        val anilistConnected = !Anilist.token.isNullOrBlank() || Anilist.userid != null
        val malConnected = !MAL.token.isNullOrBlank()

        bindRow(
            b.onboardingAnilist,
            R.drawable.ic_anilist,
            R.string.anilist,
            if (anilistConnected) Anilist.username ?: getString(R.string.onboarding_account_connected)
            else getString(R.string.onboarding_account_anilist_desc),
            done = anilistConnected,
            action = R.string.account_login,
        ) {
            pendingAuthProvider = AUTH_ANILIST
            Anilist.loginIntent(this)
        }

        val signInToMal = {
            pendingAuthProvider = AUTH_MAL
            MAL.loginIntent(this)
        }
        bindRow(
            b.onboardingMal,
            R.drawable.ic_myanimelist,
            R.string.myanimelist,
            when {
                !MAL.isLoginAvailable() -> getString(R.string.mal_login_unavailable)
                malConnected -> MAL.username ?: getString(R.string.onboarding_account_connected)
                !anilistConnected -> getString(R.string.onboarding_account_mal_locked)
                else -> getString(R.string.onboarding_account_mal_desc)
            },
            done = malConnected,
            action = R.string.account_login,
            onAction = signInToMal.takeIf { MAL.isLoginAvailable() && anilistConnected },
        )
    }

    private fun bindDone(b: PageOnboardingDoneBinding) {
        bindHeader(b.onboardingHeader, R.string.onboarding_done_title, R.string.onboarding_done_subtitle)
        val adapter = bindSettingsList(b.onboardingDoneList)
        adapter.submitList(
            ScreenItems.build(
                listOf(
                    Section(
                        0,
                        listOf(
                            actionRow(
                                "done_home",
                                R.string.onboarding_next_home_title,
                                R.string.onboarding_next_home_desc,
                                R.drawable.ic_round_grid_view_24,
                                opensScreen = true,
                            ) { host, _ ->
                                host.activity.startActivity(
                                    SettingsScreenActivity.intent(host.activity, AppearanceScreen)
                                )
                            },
                            actionRow(
                                "done_player",
                                R.string.onboarding_next_player_title,
                                R.string.onboarding_next_player_desc,
                                R.drawable.ic_round_high_quality_24,
                                opensScreen = true,
                            ) { host, _ ->
                                host.activity.startActivity(
                                    SettingsScreenActivity.intent(host.activity, PlayerScreen)
                                )
                            },
                            actionRow(
                                "done_reader",
                                R.string.onboarding_next_reader_title,
                                R.string.onboarding_next_reader_desc,
                                R.drawable.ic_round_reader_settings,
                                opensScreen = true,
                            ) { host, _ ->
                                host.activity.startActivity(
                                    SettingsScreenActivity.intent(host.activity, ReaderScreen)
                                )
                            },
                            actionRow(
                                "done_sources",
                                R.string.onboarding_next_sources_title,
                                R.string.onboarding_next_sources_desc,
                                R.drawable.ic_extension,
                                opensScreen = true,
                            ) { host, _ ->
                                host.activity.startActivity(
                                    SettingsScreenActivity.intent(host.activity, SourcesScreen)
                                )
                            },
                            actionRow(
                                "done_faq",
                                R.string.onboarding_next_faq_title,
                                R.string.onboarding_next_faq_desc,
                                R.drawable.ic_round_help_24,
                                opensScreen = true,
                            ) { host, _ ->
                                host.activity.startActivity(Intent(host.activity, FAQActivity::class.java))
                            },
                        ),
                    )
                ),
                emptySet(),
            )
        )
    }

    private fun bindRepos(b: PageOnboardingReposBinding) {
        bindHeader(b.onboardingHeader, R.string.onboarding_repo_title, R.string.onboarding_repo_subtitle)

        fun isCloudstream(): Boolean =
            b.onboardingRepoPlatformGroup.checkedButtonId == b.onboardingRepoCloudstream.id

        fun selectedMediaType(): MediaType = when (b.onboardingRepoMediaGroup.checkedButtonId) {
            b.onboardingRepoManga.id -> MediaType.MANGA
            b.onboardingRepoNovel.id -> MediaType.NOVEL
            else -> MediaType.ANIME
        }

        fun updateHelperText(clearStatus: Boolean = true) {
            val cloud = isCloudstream()
            savedRepoCloudstream = cloud
            savedRepoMediaIndex = when (selectedMediaType()) {
                MediaType.MANGA -> 1
                MediaType.NOVEL -> 2
                MediaType.ANIME -> 0
            }
            b.onboardingRepoMediaGroup.isVisible = !cloud
            b.onboardingRepoInputLayout.error = null
            b.onboardingRepoInputLayout.isErrorEnabled = false
            if (clearStatus) b.onboardingRepoStatus.isVisible = false
            b.onboardingRepoInputLayout.helperText = getString(
                when {
                    cloud -> R.string.onboarding_repo_helper_cloudstream
                    selectedMediaType() == MediaType.NOVEL -> R.string.onboarding_repo_helper_novel
                    else -> R.string.onboarding_repo_helper
                }
            )
        }

        b.onboardingRepoPlatformGroup.clearOnButtonCheckedListeners()
        b.onboardingRepoMediaGroup.clearOnButtonCheckedListeners()
        b.onboardingRepoPlatformGroup.check(
            if (savedRepoCloudstream) b.onboardingRepoCloudstream.id else b.onboardingRepoAniyomi.id
        )
        b.onboardingRepoMediaGroup.check(
            when (savedRepoMediaIndex) {
                1 -> b.onboardingRepoManga.id
                2 -> b.onboardingRepoNovel.id
                else -> b.onboardingRepoAnime.id
            }
        )
        if (b.onboardingRepoInput.text.isNullOrEmpty() && savedRepoInput.isNotEmpty()) {
            b.onboardingRepoInput.setText(savedRepoInput)
            b.onboardingRepoInput.setSelection(savedRepoInput.length)
        }
        updateHelperText(clearStatus = false)

        // Nothing to add while the field is empty or a Cloudstream repository is still loading.
        fun updateAddButton() {
            b.onboardingRepoAddButton.isEnabled =
                cloudstreamJob == null && !b.onboardingRepoInput.text.isNullOrBlank()
        }
        updateAddButton()

        b.onboardingRepoPlatformGroup.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked) {
                cloudstreamJob?.cancel()
                cloudstreamJob = null
                updateAddButton()
                updateHelperText(clearStatus = true)
            }
        }
        b.onboardingRepoMediaGroup.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked) updateHelperText(clearStatus = true)
        }
        b.onboardingRepoInput.doAfterTextChanged { text ->
            savedRepoInput = text?.toString().orEmpty()
            updateAddButton()
            if (b.onboardingRepoInputLayout.error != null) {
                b.onboardingRepoInputLayout.error = null
                b.onboardingRepoInputLayout.isErrorEnabled = false
            }
        }

        fun submitRepo() {
            if (!b.onboardingRepoAddButton.isEnabled) return
            val raw = b.onboardingRepoInput.text?.toString()?.trim().orEmpty()

            if (isCloudstream()) {
                if (CloudstreamRepositoryManager.resolveUrl(raw) == null) {
                    b.onboardingRepoInputLayout.isErrorEnabled = true
                    b.onboardingRepoInputLayout.error = getString(R.string.cloudstream_repository_invalid)
                    return
                }
                if (CloudstreamRepositoryManager.hasRepository(raw)) {
                    b.onboardingRepoInputLayout.error = null
                    b.onboardingRepoInputLayout.isErrorEnabled = false
                    b.onboardingRepoStatus.isVisible = true
                    b.onboardingRepoStatusText.setText(R.string.onboarding_repo_already_added)
                    return
                }
                b.onboardingRepoInputLayout.error = null
                b.onboardingRepoInputLayout.isErrorEnabled = false
                AddRepositoryBottomSheet.addRepoWarning(this) {
                    val expectedRaw = raw
                    cloudstreamJob?.cancel()
                    cloudstreamJob = lifecycleScope.launch {
                        val repo = withContext(Dispatchers.IO) {
                            CloudstreamRepositoryManager.addRepository(expectedRaw)
                        }
                        if (isFinishing || isDestroyed) return@launch
                        cloudstreamJob = null
                        updateAddButton()
                        val currentRaw = b.onboardingRepoInput.text?.toString()?.trim().orEmpty()
                        if (!isCloudstream() || currentRaw != expectedRaw) return@launch
                        if (repo != null) {
                            CloudstreamExtensionManager.requestRefresh()
                            b.onboardingRepoInput.text?.clear()
                            b.onboardingRepoStatus.isVisible = true
                            b.onboardingRepoStatusText.setText(R.string.onboarding_repo_added)
                        } else {
                            b.onboardingRepoInputLayout.isErrorEnabled = true
                            b.onboardingRepoInputLayout.error = getString(R.string.onboarding_repo_cloudstream_error)
                        }
                    }
                    updateAddButton()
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
            if (AddRepositoryBottomSheet.hasRepo(finalUrl, mediaType)) {
                b.onboardingRepoStatus.isVisible = true
                b.onboardingRepoStatusText.setText(R.string.onboarding_repo_already_added)
                return
            }
            AddRepositoryBottomSheet.addRepoWarning(this) {
                AddRepositoryBottomSheet.addRepo(finalUrl, mediaType)
                bindOwnRepository(b)
                b.onboardingRepoInput.text?.clear()
                b.onboardingRepoStatus.isVisible = true
                b.onboardingRepoStatusText.setText(R.string.onboarding_repo_added)
            }
        }

        bindOwnRepository(b)

        b.onboardingRepoInputLayout.setEndIconOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = cm?.primaryClip
            val clipText = if (clip != null && clip.itemCount > 0) {
                runCatching { clip.getItemAt(0)?.coerceToText(this)?.toString()?.trim() }.getOrNull().orEmpty()
            } else {
                ""
            }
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

    private fun bindOwnRepository(b: PageOnboardingReposBinding) {
        val added = AddRepositoryBottomSheet.ownRepositoryAdded(this)
        bindRow(
            b.onboardingRepoOwn,
            R.drawable.ic_github,
            R.string.onboarding_torrents_title,
            getString(if (added) R.string.onboarding_torrents_added else R.string.onboarding_torrents_desc),
            done = added,
            action = R.string.onboarding_torrents_get,
        ) { AddRepositoryBottomSheet.openOwnRepositories(this) }
        applyCards(listOf(b.onboardingRepoOwn))
    }

    private class WelcomeHolder(val binding: PageOnboardingWelcomeBinding) : RecyclerView.ViewHolder(binding.root)
    private class ThemeHolder(val binding: PageOnboardingThemeBinding) : RecyclerView.ViewHolder(binding.root)
    private class PermissionsHolder(val binding: PageOnboardingPermissionsBinding) : RecyclerView.ViewHolder(binding.root)
    private class StorageHolder(val binding: PageOnboardingStorageBinding) : RecyclerView.ViewHolder(binding.root)
    private class AccountHolder(val binding: PageOnboardingAccountBinding) : RecyclerView.ViewHolder(binding.root)
    private class RepoHolder(val binding: PageOnboardingReposBinding) : RecyclerView.ViewHolder(binding.root)
    private class DoneHolder(val binding: PageOnboardingDoneBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        const val EXTRA_MANUAL_REPLAY = "manual_replay"
        const val EXTRA_FROM_SPLASH = "from_splash"

        /** The system splash screen draws its icon at 288dp, the page at 144dp. */
        private const val SPLASH_LOGO_SCALE = 2f
        private const val SPLASH_WAIT_MS = 600L
        private const val STATE_PAGE = "onboarding_page"
        private const val STATE_LOGO_ANIMATED = "onboarding_logo_animated"
        private const val STATE_SPLASH_INTRO_PLAYED = "onboarding_splash_intro_played"
        private const val STATE_PENDING_AUTH = "onboarding_pending_auth"
        private const val STATE_REPO_CLOUDSTREAM = "onboarding_repo_cloudstream"
        private const val STATE_REPO_MEDIA = "onboarding_repo_media"
        private const val STATE_REPO_INPUT = "onboarding_repo_input"
        private const val AUTH_ANILIST = "anilist"
        private const val AUTH_MAL = "mal"
        private const val PAGE_COUNT = 8
        private const val PAGE_WELCOME = 0
        private const val PAGE_THEME = 1
        private const val PAGE_STYLE = 2
        private const val PAGE_PERMISSIONS = 3
        private const val PAGE_STORAGE = 4
        private const val PAGE_ACCOUNT = 5
        private const val PAGE_REPOS = 6
        private const val PAGE_DONE = 7

        /** One per page; the welcome page shows the logo instead. */
        private val BADGES = listOf(
            ShapeMorphView.Step(MaterialShapes.CIRCLE, null),
            ShapeMorphView.Step(MaterialShapes.COOKIE_9, R.drawable.ic_palette),
            ShapeMorphView.Step(MaterialShapes.SUNNY, R.drawable.ic_round_auto_awesome_24),
            ShapeMorphView.Step(MaterialShapes.CLOVER_4, R.drawable.ic_shield),
            ShapeMorphView.Step(MaterialShapes.COOKIE_4, R.drawable.ic_round_folder_24),
            ShapeMorphView.Step(MaterialShapes.COOKIE_6, R.drawable.ic_round_person_24),
            ShapeMorphView.Step(MaterialShapes.CLOVER_8, R.drawable.ic_extension),
            ShapeMorphView.Step(MaterialShapes.SOFT_BURST, R.drawable.ic_check),
        )
    }
}

/** The choices of the "Make it yours" page: rows of Appearance and Player settings, in this order. */
internal val ONBOARDING_STYLE_ROWS = listOf(
    PrefName.CoverShape, PrefName.NavTabs, PrefName.PlayerLook, PrefName.PlayerSwipes,
).map { it.name }

internal fun onboardingStyleSection(): Section {
    val rows = (AppearanceScreen.sections() + PlayerScreen.sections()).flatMap { it.rows }.associateBy { it.id }
    return Section(0, ONBOARDING_STYLE_ROWS.map(rows::getValue))
}
