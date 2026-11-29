package ani.dantotsu.profile

import android.content.DialogInterface
import ani.dantotsu.others.labelWithCount
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.databinding.BottomSheetUsersBinding
import ani.dantotsu.others.hide
import ani.dantotsu.others.showEmpty
import ani.dantotsu.px

class UsersDialogFragment : BottomSheetDialogFragment() {
    private var _binding: BottomSheetUsersBinding? = null
    private val binding get() = _binding!!

    private var userList = arrayListOf<User>()
    private var didNotifyClose = false
    var onDialogClosed: (() -> Unit)? = null

    fun userList(user: ArrayList<User>) {
        userList = user
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetUsersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = bottom + 16f.px)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.usersSheetTitle.text = if (userList.isNotEmpty()) {
            requireContext().labelWithCount(getString(R.string.liked_by), userList.size)
        } else {
            getString(R.string.liked_by)
        }

        if (userList.isEmpty()) {
            binding.usersRecyclerView.isVisible = false
            binding.emptyState.showEmpty(R.string.liked_by_empty)
        } else {
            binding.emptyState.hide()
            binding.usersRecyclerView.isVisible = true
            binding.usersRecyclerView.layoutManager = LinearLayoutManager(requireContext())
            binding.usersRecyclerView.adapter = UsersAdapter(userList)
        }
    }

    private fun notifyClosed() {
        if (!didNotifyClose) {
            didNotifyClose = true
            onDialogClosed?.invoke()
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        notifyClosed()
    }

    override fun onCancel(dialog: DialogInterface) {
        super.onCancel(dialog)
        notifyClosed()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
