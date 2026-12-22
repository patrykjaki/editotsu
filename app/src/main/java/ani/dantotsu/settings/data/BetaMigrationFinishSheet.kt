package ani.dantotsu.settings.data

import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.databinding.SheetBetaMigrationFinishBinding
import ani.dantotsu.download.hasStoredDownloads
import ani.dantotsu.others.ShapeMorphView
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.shape.MaterialShapes

class BetaMigrationFinishSheet : BottomSheetDialogFragment() {

    private var _binding: SheetBetaMigrationFinishBinding? = null
    private val binding get() = _binding!!

    private val folderPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) return@registerForActivityResult
            val ctx = context ?: return@registerForActivityResult
            if (ani.dantotsu.util.StoragePermissions.adoptDownloadsDir(ctx, uri)) {
                _binding?.migrationChooseFolderButton?.apply {
                    isEnabled = false
                    setText(R.string.beta_migration_folder_connected)
                    setIconResource(R.drawable.ic_round_check_circle_24)
                }
            } else {
                ani.dantotsu.toast(ctx.getString(R.string.dir_error))
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = SheetBetaMigrationFinishBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val baseBottom = binding.migrationContent.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.migrationContent) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = baseBottom + nav)
            insets
        }
        ViewCompat.requestApplyInsets(binding.migrationContent)

        if (!refreshCards()) return
        binding.migrationShape.springOpen(
            ShapeMorphView.Step(MaterialShapes.SOFT_BURST, R.drawable.ic_check)
        )

        binding.migrationChooseFolderButton.setOnClickListener {
            folderPicker.launch(null)
        }
        binding.migrationUninstallButton.setOnClickListener {
            runCatching {
                startActivity(
                    Intent(Intent.ACTION_DELETE, Uri.parse("package:${BetaMigrationProvider.BETA_PACKAGE}"))
                )
            }
        }
        binding.migrationDoneButton.setOnClickListener {
            PrefManager.setVal(PrefName.BetaMigrationPostStepsPending, false)
            dismiss()
        }
    }

    override fun onResume() {
        super.onResume()
        if (_binding != null) refreshCards()
    }

    private fun refreshCards(): Boolean {
        val ctx = context ?: return false
        val needsFolder = needsFolder()
        val betaInstalled = BetaMigrationClient.isBetaInstalled(ctx)

        if (!needsFolder && !betaInstalled) {
            PrefManager.setVal(PrefName.BetaMigrationPostStepsPending, false)
            dismissAllowingStateLoss()
            return false
        }

        binding.migrationFolderCard.isVisible = needsFolder
        binding.migrationUninstallCard.isVisible = betaInstalled
        val copiedAll = PrefManager.getVal<Boolean>(PrefName.BetaMigrationFilesCopied)
        binding.migrationUninstallDesc.setText(
            if (copiedAll) R.string.beta_migration_uninstall_desc
            else R.string.beta_migration_uninstall_desc_partial
        )
        binding.migrationSubtitle.setText(
            if (copiedAll) R.string.beta_migration_finish_subtitle
            else R.string.beta_migration_finish_subtitle_partial
        )
        return true
    }

    override fun onDismiss(dialog: DialogInterface) {
        PrefManager.setVal(PrefName.BetaMigrationPostStepsPending, false)
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "beta_migration_finish"

        fun needsFolder(): Boolean =
            hasStoredDownloads(PrefManager.getVal(PrefName.DownloadsKeys)) &&
                PrefManager.getVal<String>(PrefName.DownloadsDir).isBlank()

        fun hasPendingSteps(context: android.content.Context): Boolean =
            needsFolder() || BetaMigrationClient.isBetaInstalled(context)
    }
}
