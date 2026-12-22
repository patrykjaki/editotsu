package ani.dantotsu.settings

import androidx.core.view.isVisible
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.connections.github.Contributors
import ani.dantotsu.databinding.BottomSheetDevelopersBinding
import kotlinx.coroutines.launch

/** A titled sheet with a list of people or projects. */
abstract class DevelopersSheet : BottomSheetDialogFragment() {
    private var _binding: BottomSheetDevelopersBinding? = null
    protected val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetDevelopersBinding.inflate(inflater, container, false)
        return binding.root
    }

    protected fun show(developers: Array<Developer>) {
        binding.devsRecyclerView.adapter = DevelopersAdapter(developers)
        binding.devsRecyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.devsRecyclerView.isVisible = true
        binding.devsProgressBar.isVisible = false
    }

    override fun onDestroy() {
        _binding = null
        super.onDestroy()
    }
}

class DevelopersDialogFragment : DevelopersSheet() {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.devsProgressBar.visibility = View.VISIBLE
        binding.devsRecyclerView.visibility = View.GONE

        lifecycleScope.launch {
            try {
                show(Contributors().getContributors())
            } catch (e: Exception) {
                e.printStackTrace()
                binding.devsProgressBar.visibility = View.GONE
            }
        }
    }
}
