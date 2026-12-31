package ani.dantotsu.home

import ani.dantotsu.others.keepPages
import ani.dantotsu.others.NavTab
import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.viewpager2.adapter.FragmentStateAdapter
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.ZoomOutPageTransformer
import ani.dantotsu.databinding.ActivityNoInternetBinding
import ani.dantotsu.download.anime.OfflineAnimeFragment
import ani.dantotsu.download.manga.OfflineMangaFragment
import ani.dantotsu.initActivity
import ani.dantotsu.isOnline
import ani.dantotsu.navBarHeight
import ani.dantotsu.offline.LocalFragment
import ani.dantotsu.selectedOption
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager

class NoInternet : AppCompatActivity() {
    private lateinit var binding: ActivityNoInternetBinding
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        MainActivity.noInternet.known()

        binding = ActivityNoInternetBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.offlineGoOnline.setOnClickListener {
            PrefManager.setVal(PrefName.OfflineMode, false)
            goOnline()
        }

        binding.offlineBanner.updatePadding(top = statusBarHeight)
        ViewCompat.setOnApplyWindowInsetsListener(binding.offlineBanner) { v, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top
            if (v.paddingTop < topInset) v.updatePadding(top = topInset)
            insets
        }


        // First back shows "back again to exit" and turns this off for 2 s; the second
        // back is the system's, so it gets the predictive back-to-home preview.
        onBackPressedDispatcher.addCallback(this) {
            if (selectedOption > 3 || !ani.dantotsu.others.ExpressiveNavPill.isTabShown(selectedOption)) {
                binding.includedNavbar.navbar.selectTabAt(1)
                return@addCallback
            }
            isEnabled = false
            val callback = this
            snackString(this@NoInternet.getString(R.string.back_to_exit))
            Handler(Looper.getMainLooper()).postDelayed({ callback.isEnabled = true }, 2000)
        }

        binding.root.doOnAttach {
            initActivity(this)
            if (binding.offlineBanner.paddingTop < statusBarHeight) {
                binding.offlineBanner.updatePadding(top = statusBarHeight)
            }
            binding.includedNavbar.navbarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = navBarHeight
            }
        }
        selectedOption = savedInstanceState?.getInt(STATE_TAB) ?: OfflinePages.startPage(
            intent.getStringExtra("FRAGMENT_CLASS_NAME"),
            NavTab.startPage()
        )
        if (savedInstanceState == null && !ani.dantotsu.others.ExpressiveNavPill.isTabShown(selectedOption)) selectedOption = 1
        val navbar = binding.includedNavbar.navbar
        ani.dantotsu.bottomBar = navbar
        navbar.visibility = View.VISIBLE
        navbar.setOffline(true)
        navbar.setIncognito(PrefManager.getVal(PrefName.Incognito))
        val mainViewPager = binding.viewpager
        mainViewPager.isUserInputEnabled = false
        mainViewPager.adapter = ViewPagerAdapter(supportFragmentManager, lifecycle)
        mainViewPager.setPageTransformer(null)
        mainViewPager.keepPages()
        navbar.onTabSelected = { newIndex ->
            navbar.animate().translationZ(12f).setDuration(200).start()
            selectedOption = newIndex
            mainViewPager.setCurrentItem(newIndex, false)
            if (ani.dantotsu.others.animatorsEnabled(this)) {
                mainViewPager.animate().cancel()
                mainViewPager.alpha = 0.86f
                mainViewPager.translationY = 6f * resources.displayMetrics.density
                mainViewPager.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(160L)
                    .setInterpolator(androidx.interpolator.view.animation.FastOutSlowInInterpolator())
                    .start()
            }
        }
        navbar.onTabReselected = { pagerIndex ->
            (supportFragmentManager.findFragmentByTag("f$pagerIndex") as? ani.dantotsu.others.TabScrollable)?.scrollToTop()
        }
        navbar.onProfileClicked = {
            val pageType = when (selectedOption) {
                0 -> SettingsDialogFragment.Companion.PageType.OfflineANIME
                2 -> SettingsDialogFragment.Companion.PageType.OfflineMANGA
                else -> SettingsDialogFragment.Companion.PageType.OfflineHOME
            }
            SettingsDialogFragment.newInstance(pageType).show(supportFragmentManager, "dialog")
        }
        navbar.setSelectedPagerIndex(selectedOption, animate = false)
        mainViewPager.setCurrentItem(selectedOption, false)
        if (savedInstanceState == null && intent.getBooleanExtra(EXTRA_DROPPED, false)) {
            binding.root.post { if (!isFinishing) snackString(getString(R.string.no_internet_connection), this) }
        }
    }

    override fun onStart() {
        super.onStart()
        binding.includedNavbar.navbar.applyTabs()
        watchNetwork()
        updateOfflineBanner()
    }

    override fun onStop() {
        super.onStop()
        networkCallback?.let {
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) }
        }
        networkCallback = null
        binding.offlineBanner.isVisible = false
    }

    /**
     * When a network with internet is up: without offline mode chosen, go straight back
     * to the online app; with it chosen, show the slim "Go online" banner.
     */
    private fun watchNetwork() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runOnUiThread { updateOfflineBanner() }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                runOnUiThread { updateOfflineBanner() }
            }

            override fun onLost(network: Network) {
                runOnUiThread { updateOfflineBanner() }
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { cm.registerNetworkCallback(request, callback) }
            .onSuccess { networkCallback = callback }
    }

    private fun updateOfflineBanner() {
        // Same test MainActivity uses, so going back can't bounce straight here again.
        if (isFinishing || isDestroyed) return
        val online = isOnline(this)
        if (!online) {
            binding.offlineBanner.isVisible = false
            return
        }
        if (!PrefManager.getVal<Boolean>(PrefName.OfflineMode)) {
            // turned off in the account menu, still open: closing it switches
            if (supportFragmentManager.findFragmentByTag("dialog") is SettingsDialogFragment) return
            goOnline()
            return
        }
        binding.offlineBanner.isVisible = true
    }

    private fun goOnline() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        binding.viewpager.adapter = null
        ani.dantotsu.clearBottomBar(binding.includedNavbar.navbar)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, selectedOption)
    }

    companion object {
        private const val STATE_TAB = "tab"

        /** The app was asked for a title that can't be opened without internet: say so. */
        const val EXTRA_DROPPED = "dropped"

        /** To the offline pages; the online task is replaced, so toggling doesn't stack pages. */
        fun switchTo(activity: Activity, page: Class<out Fragment>) = activity.startActivity(
            Intent(activity, NoInternet::class.java)
                .putExtra("FRAGMENT_CLASS_NAME", page.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
    }

    private class ViewPagerAdapter(fragmentManager: FragmentManager, lifecycle: Lifecycle) :
        FragmentStateAdapter(fragmentManager, lifecycle) {

        override fun getItemCount(): Int = NavTab.PAGES

        override fun createFragment(position: Int): Fragment {
            return when (position) {
                0 -> OfflineAnimeFragment()
                1 -> LocalFragment()
                2 -> OfflineMangaFragment()
                else -> NavTab.newPage(position, offline = true)
            }
        }
    }
}