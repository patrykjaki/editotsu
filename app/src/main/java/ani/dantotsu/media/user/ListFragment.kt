package ani.dantotsu.media.user

import ani.dantotsu.media.attach
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.GridLayoutManager
import ani.dantotsu.R
import ani.dantotsu.scrollUnderNavBar
import ani.dantotsu.databinding.FragmentListBinding
import ani.dantotsu.media.CoverSize
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.OtherDetailsViewModel

class ListFragment : Fragment() {
    private var _binding: FragmentListBinding? = null
    private val binding get() = _binding!!
    private var pos: Int? = null
    private var calendar = false
    private var isOtherUser = false
    private var grid: Boolean? = null
    private var list: MutableList<Media>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            pos = it.getInt("list")
            calendar = it.getBoolean("calendar")
            isOtherUser = it.getBoolean("isOtherUser", false)
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val screenWidth = resources.displayMetrics.run { widthPixels / density }
        val listModel: ListViewModel by activityViewModels()

        binding.listRecyclerView.scrollUnderNavBar()
        binding.listEmptyReset.setOnClickListener {
            listModel.resetFilters(keepQuery = false)
        }

        fun update() {
            val g = grid ?: return
            val items = list ?: return
            if (items.isEmpty()) {
                binding.listRecyclerView.adapter = null
                binding.listRecyclerView.isVisible = false
                binding.listEmptyState.isVisible = true
                val filtered = !calendar && listModel.hasActiveFilters()
                binding.listEmptyText.setText(
                    if (filtered) R.string.list_empty_filtered else R.string.nothing_here,
                )
                binding.listEmptyReset.isVisible = filtered
                return
            }
            binding.listEmptyState.isVisible = false
            binding.listRecyclerView.isVisible = true
            val shown = binding.listRecyclerView.adapter as? MediaAdaptor
            if (shown != null && shown.mediaList === items && shown.type == (if (g) 0 else 1)) {
                shown.notifyDataSetChanged()
                return
            }
            val adapter = MediaAdaptor(
                type = if (g) 0 else 1,
                mediaList = items,
                activity = requireActivity(),
                matchParent = true,
                isOtherUser = isOtherUser,
                resizable = true,
            )
            binding.listRecyclerView.layoutManager = GridLayoutManager(
                requireContext(),
                if (g) CoverSize.chosen().columns(screenWidth) else 1,
            )
            binding.listRecyclerView.adapter = adapter
        }

        CoverSize.attach(binding.listRecyclerView, viewLifecycleOwner, isGrid = { grid == true }) {
            (binding.listRecyclerView.layoutManager as? GridLayoutManager)?.let {
                if (grid == true) it.spanCount = CoverSize.chosen().columns(screenWidth)
            }
            binding.listRecyclerView.adapter?.notifyDataSetChanged()
        }

        if (calendar) {
            val model: OtherDetailsViewModel by activityViewModels()
            model.getCalendar().observe(viewLifecycleOwner) {
                if (it != null) {
                    list = it.values.toList().getOrNull(pos!!)
                    update()
                }
            }
            grid = true
        } else {
            listModel.getLists().observe(viewLifecycleOwner) {
                if (it != null) {
                    list = it.values.toList().getOrNull(pos!!)
                    update()
                }
            }
            listModel.grid.observe(viewLifecycleOwner) {
                grid = it
                update()
            }
        }
    }

    fun randomOptionClick() {
        val adapter = binding.listRecyclerView.adapter as? MediaAdaptor ?: return
        if (adapter.itemCount > 0) adapter.randomOptionClick()
    }

    companion object {
        fun newInstance(
            pos: Int,
            calendar: Boolean = false,
            isOtherUser: Boolean = false,
        ): ListFragment = ListFragment().apply {
            arguments = Bundle().apply {
                putInt("list", pos)
                putBoolean("calendar", calendar)
                putBoolean("isOtherUser", isOtherUser)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
