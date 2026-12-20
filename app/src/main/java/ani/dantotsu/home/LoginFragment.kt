package ani.dantotsu.home

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.documentfile.provider.DocumentFile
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
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LoginFragment : Fragment() {

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    private val openDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val act = activity ?: return@registerForActivityResult
            if (uri != null) {
                try {
                    val jsonString =
                        act.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw Exception("Error reading file")
                    val name =
                        DocumentFile.fromSingleUri(act, uri)?.name ?: "settings"
                    BackupRestore.restore(act, jsonString, name)
                } catch (e: Exception) {
                    Logger.log(e)
                    toast(R.string.error_importing_settings)
                }
            }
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
        val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        if (rescueMode) {
            binding.loginButton.setText(R.string.onboarding_sign_in_mal)
            binding.loginButton.setIconResource(R.drawable.ic_myanimelist)
            binding.loginButton.setOnClickListener { MAL.loginIntent(requireActivity()) }
        } else {
            binding.loginButton.setText(R.string.onboarding_sign_in_anilist)
            binding.loginButton.setIconResource(R.drawable.ic_anilist)
            binding.loginButton.setOnClickListener { Anilist.loginIntent(requireActivity()) }
        }
        binding.loginGithub.setOnClickListener { openLinkInBrowser(getString(R.string.github)) }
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
