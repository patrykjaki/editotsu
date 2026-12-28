package ani.dantotsu.home

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.FragmentLoginBinding
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.settings.data.BackupRestore
import ani.dantotsu.settings.data.BetaMigrationClient
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    private val openDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val act = activity ?: return@registerForActivityResult
            if (uri != null) BackupRestore.restoreFromUriAsync(act, uri)
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentLoginBinding.inflate(layoutInflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val baseTop = binding.loginContent.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            binding.loginContent.updatePadding(top = baseTop + top)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        if (rescueMode) {
            binding.loginButton.setIconResource(R.drawable.ic_myanimelist)
            if (MAL.isLoginAvailable()) {
                binding.loginButton.isEnabled = true
                binding.loginButton.setText(R.string.onboarding_sign_in_mal)
                binding.loginButton.setOnClickListener { MAL.loginIntent(requireActivity()) }
            } else {
                binding.loginButton.isEnabled = false
                binding.loginButton.setText(R.string.mal_login_unavailable)
                binding.loginButton.setOnClickListener(null)
            }
        } else {
            binding.loginButton.isEnabled = true
            binding.loginButton.setText(R.string.login_with_anilist)
            binding.loginButton.setIconResource(R.drawable.ic_anilist)
            binding.loginButton.setOnClickListener { Anilist.loginIntent(requireActivity()) }
        }
        binding.loginGithub.setOnClickListener { openLinkInBrowser(getString(R.string.github)) }
        binding.loginDiscord.setOnClickListener { openLinkInBrowser(getString(R.string.discord_invite)) }
        binding.importSettingsButton.setOnClickListener {
            openDocumentLauncher.launch(arrayOf("*/*"))
        }
        binding.loginOnboardingButton.setOnClickListener {
            startActivity(
                Intent(requireContext(), OnboardingActivity::class.java)
                    .putExtra(OnboardingActivity.EXTRA_MANUAL_REPLAY, true)
            )
        }
        binding.loginBetaImportButton.setOnClickListener {
            binding.loginBetaImportButton.isEnabled = false
            BetaMigrationClient.importFromBetaAsync(requireActivity()) {
                _binding?.loginBetaImportButton?.isEnabled = true
            }
        }
        val appContext = view.context.applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val hasBeta = withContext(Dispatchers.IO) {
                BetaMigrationClient.hasMigratableBeta(appContext)
            }
            _binding?.loginBetaMigrationCard?.isVisible = hasBeta
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
