package ani.dantotsu.media

import android.os.Bundle
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.BottomSheetMediaListSmallBinding
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.getSerialized
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toPx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable


class MediaListDialogSmallFragment : BottomSheetDialogFragment() {

    private lateinit var media: Media
    private var progressWatcher: TextWatcher? = null

    companion object {
        private const val STATE_STATUS = "list_status"

        fun newInstance(m: Media): MediaListDialogSmallFragment =
            MediaListDialogSmallFragment().apply {
                arguments = Bundle().apply {
                    putSerializable("media", m as Serializable)
                }
            }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            media = it.getSerialized("media")!!
        }
    }

    private var _binding: BottomSheetMediaListSmallBinding? = null
    private var currentStatus: (() -> Int)? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetMediaListSmallBinding.inflate(inflater, container, false)
        return binding.root
    }


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.mediaListContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin += navBarHeight }
        val scope = viewLifecycleOwner.lifecycleScope

        // Header: small cover + media title
        binding.mediaTitle.text = media.userPreferredName.ifBlank {
            getString(R.string.list_editor)
        }
        binding.mediaListCover.loadImage(media.cover)

        // Hide delete when title is not on the user's list
        val onList = isMediaOnUserList(media.userStatus, media.userListId)
        binding.mediaListDelete.isVisible = onList
        binding.mediaListSave.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            marginStart = if (onList) 12.toPx else 0
        }

        binding.mediaListDelete.setOnClickListener {
            confirmDeleteMediaFromList(requireContext(), scope, media) {
                dismissAllowingStateLoss()
            }
        }

        binding.mediaListProgressBar.visibility = View.GONE
        binding.mediaListLayout.visibility = View.VISIBLE
        val statuses: Array<String> = resources.getStringArray(R.array.status)
        val statusStrings =
            if (media.manga == null) resources.getStringArray(R.array.status_anime) else resources.getStringArray(
                R.array.status_manga
            )
        val initialStatus =
            savedInstanceState?.takeIf { it.containsKey(STATE_STATUS) }?.getInt(STATE_STATUS)
                ?: if (media.userStatus != null) statuses.indexOf(media.userStatus).coerceAtLeast(0) else 0
        val statusChips = StatusChips(
            binding.mediaListStatus, binding.mediaListStatusScroll, statusStrings, initialStatus,
        )
        currentStatus = { statusChips.index }

        val total = media.totalProgress()
        binding.mediaListProgress.setText(if (media.userProgress != null) media.userProgress.toString() else "")
        binding.mediaListProgressTotal.text = "/ ${total ?: '?'}"
        binding.mediaListProgressCard.setOnClickListener {
            focusEditableField(binding.mediaListProgress)
        }

        val stepper = ProgressStepper(
            binding.mediaListProgress, binding.mediaListDecrement, binding.mediaListIncrement, total
        )

        progressWatcher = binding.mediaListProgress.doAfterTextChanged { editable ->
            stepper.refresh()
            val entered = editable?.toString()?.toIntOrNull()
            if (total != null && entered == total && statusChips.index != 2) {
                statusChips.select(2)
            }
        }
        stepper.refresh()

        val scoreField = ScoreFieldBinder(
            binding.mediaListScore,
            binding.mediaListScoreLayout,
            media.userScore
        ).also { it.bind() }

        binding.mediaListIncrement.setOnClickListener {
            if (statusChips.index == 0) statusChips.select(1)
            if (stepper.step(1) && stepper.value == (total ?: DEFAULT_PROGRESS_MAX)) statusChips.select(2)
        }

        val isRescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        if (isRescueMode) {
            binding.mediaListPrivate.apply { (parent as? ViewGroup)?.removeView(this) }
        } else {
            binding.mediaListPrivate.visibility = View.VISIBLE
        }
        binding.mediaListPrivate.isChecked = media.isListPrivate
        binding.mediaListPrivate.setOnCheckedChangeListener { _, checked ->
            media.isListPrivate = checked
        }
        val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
        var remove: Boolean? = null
        binding.mediaListShow.isChecked = media.id.toString() in removeList
        binding.mediaListShow.setOnCheckedChangeListener { _, checked ->
            remove = checked
        }
        binding.mediaListSave.setOnClickListener {
            val progress = binding.mediaListProgress.text.toString().toIntOrNull()
            val score = scoreField.rawToSave()
            val malScore = scoreField.rawForMal()
            val status = statuses[statusChips.index.coerceIn(0, statuses.lastIndex)]
            scope.launch {
                var saveSucceeded = true
                withContext(Dispatchers.IO) {
                    val progressVolumes = media.userProgressVolumes
                    val startD = media.userStartedAt
                    val endD = media.userCompletedAt
                    val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
                    var anilistOk = true
                    var malOk = true
                    var anilistAttempted = false
                    var malAttempted = false
                    if (rescueMode) {
                        val pending = PendingProgressUpdate(
                            mediaId = media.id,
                            idMAL = media.idMAL,
                            isAnime = media.anime != null,
                            progress = progress ?: 0,
                            status = status,
                            score = score,
                            isPrivate = media.isListPrivate,
                        )
                        val existing: List<PendingProgressUpdate> =
                            PrefManager.getVal(PrefName.PendingProgressUpdates, listOf())
                        val updated = existing.filterNot { it.mediaId == media.id } + pending
                        PrefManager.setVal(PrefName.PendingProgressUpdates, updated)
                    } else {
                        anilistAttempted = true
                        anilistOk = Anilist.mutation.editList(
                            mediaID = media.id,
                            progress = progress,
                            progressVolumes = progressVolumes,
                            score = score,
                            status = status,
                            private = media.isListPrivate
                        )
                    }
                    if (ani.dantotsu.connections.malUpdatesEnabled() && MAL.token != null && media.idMAL != null) {
                        malAttempted = true
                        malOk = MAL.query.editList(
                            media.idMAL,
                            media.anime != null,
                            progress,
                            malScore,
                            status,
                            start = startD,
                            end = endD
                        )
                    }
                    saveSucceeded = (!anilistAttempted && !malAttempted) ||
                        (anilistAttempted && anilistOk) ||
                        (malAttempted && malOk)
                }
                if (!saveSucceeded) {
                    snackString(getString(R.string.list_update_failed))
                    return@launch
                }
                if (remove == true) {
                    PrefManager.setCustomVal("removeList", removeList.plus(media.id.toString()))
                } else if (remove == false) {
                    PrefManager.setCustomVal("removeList", removeList.minus(media.id.toString()))
                }
                Refresh.all()
                snackString(getString(R.string.list_updated))
                dismissAllowingStateLoss()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        currentStatus?.let { outState.putInt(STATE_STATUS, it()) }
    }

    override fun onDestroyView() {
        currentStatus = null
        progressWatcher?.let { _binding?.mediaListProgress?.removeTextChangedListener(it) }
        progressWatcher = null
        super.onDestroyView()
        _binding = null
    }
}
