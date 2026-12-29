package ani.dantotsu.media

import android.os.Bundle
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.DatePickerFragment
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.PendingProgressRules
import ani.dantotsu.connections.PendingProgressStore
import ani.dantotsu.connections.PendingProgressUpdate
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.FuzzyDate
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.BottomSheetMediaListBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toPx
import ani.dantotsu.tryWith
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar


class MediaListDialogFragment : BottomSheetDialogFragment() {

    private var _binding: BottomSheetMediaListBinding? = null
    private val binding get() = _binding!!

    private var progressWatcher: TextWatcher? = null
    private var volumeWatcher: TextWatcher? = null

    // unsaved edits: the media observer refills every field after the views' own state restore
    private var restoredEdits: Bundle? = null
    private var captureEdits: (() -> Bundle)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        restoredEdits = savedInstanceState?.getBundle(STATE_EDITS)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        (captureEdits?.invoke() ?: restoredEdits)?.let { outState.putBundle(STATE_EDITS, it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetMediaListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.mediaListContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin += navBarHeight }
        var media: Media?
        val model: MediaDetailsViewModel by activityViewModels()
        val scope = viewLifecycleOwner.lifecycleScope

        model.getMedia().observe(this) { it ->
            media = it
            if (media != null) {
                binding.mediaListProgressBar.visibility = View.GONE
                binding.mediaListLayout.visibility = View.VISIBLE

                // Header: small cover + media title
                binding.mediaTitle.text = media!!.userPreferredName.ifBlank {
                    getString(R.string.list_editor)
                }
                binding.mediaListCover.loadImage(media!!.cover)

                // Hide delete when title is not on the user's list
                val onList = isMediaOnUserList(media!!.userStatus, media!!.userListId)
                binding.mediaListDelete.isVisible = onList
                binding.mediaListSave.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    marginStart = if (onList) 12.toPx else 0
                }

                val statuses: Array<String> = resources.getStringArray(R.array.status)
                val statusStrings =
                    if (media?.manga == null) resources.getStringArray(R.array.status_anime) else resources.getStringArray(
                        R.array.status_manga
                    )
                val initialStatus =
                    if (media!!.userStatus != null) statuses.indexOf(media!!.userStatus).coerceAtLeast(0) else 0

                val total = media!!.totalProgress()
                binding.mediaListProgress.setText(if (media!!.userProgress != null) media!!.userProgress.toString() else "")
                binding.mediaListProgressTotal.text = "/ ${total ?: '?'}"
                binding.mediaListProgressCard.setOnClickListener {
                    focusEditableField(binding.mediaListProgress)
                }

                val stepper = ProgressStepper(
                    binding.mediaListProgress, binding.mediaListDecrement, binding.mediaListIncrement, total
                )

                val volumeTotal = media?.manga?.totalVolumes

                if (media?.manga != null) {
                    binding.mediaListVolumeProgressLayout.visibility = View.VISIBLE
                    binding.mediaListVolumeProgress.setText(
                        media?.userProgressVolumes?.toString() ?: ""
                    )
                    binding.mediaListVolumeTotal.text = "/ ${volumeTotal ?: "?"}"
                    binding.mediaListVolumeCard.setOnClickListener {
                        focusEditableField(binding.mediaListVolumeProgress)
                    }
                    val volumeStepper = ProgressStepper(
                        binding.mediaListVolumeProgress,
                        binding.mediaListVolumeDecrement,
                        binding.mediaListVolumeIncrement,
                        volumeTotal,
                    )
                    volumeWatcher?.let { binding.mediaListVolumeProgress.removeTextChangedListener(it) }
                    volumeWatcher = binding.mediaListVolumeProgress.doAfterTextChanged {
                        volumeStepper.refresh()
                    }
                } else {
                    binding.mediaListVolumeProgressLayout.visibility = View.GONE
                }

                val scoreField = ScoreFieldBinder(
                    binding.mediaListScore,
                    binding.mediaListScoreLayout,
                    media!!.userScore
                ).also { it.bind() }

                val start = DatePickerFragment(requireActivity(), media!!.userStartedAt)
                val end = DatePickerFragment(requireActivity(), media!!.userCompletedAt)

                fun syncDatePicker(picker: DatePickerFragment) {
                    val c = Calendar.getInstance()
                    val y = picker.date.year ?: c.get(Calendar.YEAR)
                    val m = picker.date.month?.let { it - 1 } ?: c.get(Calendar.MONTH)
                    val d = picker.date.day ?: c.get(Calendar.DAY_OF_MONTH)
                    picker.dialog.updateDate(y, m, d)
                }

                fun renderDates() {
                    val b = _binding ?: return
                    val startText = formatListEditorDate(start.date)
                    b.mediaListStart.text = startText
                    b.mediaListStartClear.isVisible = startText.isNotEmpty()
                    val endText = formatListEditorDate(end.date)
                    b.mediaListEnd.text = endText
                    b.mediaListEndClear.isVisible = endText.isNotEmpty()
                }

                renderDates()
                binding.mediaListStartLayout.setOnClickListener {
                    tryWith(false) {
                        if (!start.dialog.isShowing) {
                            syncDatePicker(start)
                            start.dialog.show()
                        }
                    }
                }
                binding.mediaListStartClear.setOnClickListener {
                    start.date = FuzzyDate()
                    renderDates()
                }
                binding.mediaListEndLayout.setOnClickListener {
                    tryWith(false) {
                        if (!end.dialog.isShowing) {
                            syncDatePicker(end)
                            end.dialog.show()
                        }
                    }
                }
                binding.mediaListEndClear.setOnClickListener {
                    end.date = FuzzyDate()
                    renderDates()
                }
                start.dialog.setOnDismissListener { renderDates() }
                end.dialog.setOnDismissListener { renderDates() }

                fun onComplete() {
                    if (total != null) binding.mediaListProgress.setText(total.toString())
                    if (volumeTotal != null) {
                        binding.mediaListVolumeProgress.setText(volumeTotal.toString())
                    }
                    if (start.date.year == null) {
                        start.date = FuzzyDate().getToday()
                    }
                    // The day it was finished first stays, like the start date.
                    if (end.date.year == null) {
                        end.date = FuzzyDate().getToday()
                    }
                    renderDates()
                }

                var startBackupDate: FuzzyDate? = null
                var endBackupDate: FuzzyDate? = null
                var progressBackup: String? = null
                val statusChips = StatusChips(
                    binding.mediaListStatus, binding.mediaListStatusScroll, statusStrings, initialStatus,
                ) { i ->
                    if (i == 2 && total != null) {
                        startBackupDate = start.date
                        endBackupDate = end.date
                        progressBackup = binding.mediaListProgress.text.toString()
                        onComplete()
                    } else {
                        progressBackup?.let { binding.mediaListProgress.setText(it) }
                        startBackupDate?.let { start.date = it }
                        endBackupDate?.let { end.date = it }
                        progressBackup = null
                        startBackupDate = null
                        endBackupDate = null
                        renderDates()
                    }
                }

                progressWatcher?.let { binding.mediaListProgress.removeTextChangedListener(it) }
                progressWatcher = binding.mediaListProgress.doAfterTextChanged { editable ->
                    stepper.refresh()
                    val entered = editable?.toString()?.toIntOrNull()
                    if (total != null && entered == total && statusChips.index != 2) {
                        statusChips.select(2)
                    }
                }
                stepper.refresh()

                binding.mediaListIncrement.setOnClickListener {
                    if (statusChips.index == 0) statusChips.select(1)
                    if (stepper.step(1) && stepper.value == total) {
                        statusChips.select(2)
                        onComplete()
                    }
                }

                val isRescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
                if (isRescueMode) {
                    binding.mediaListPrivate.apply { (parent as? ViewGroup)?.removeView(this) }
                } else {
                    binding.mediaListPrivate.visibility = View.VISIBLE
                }
                binding.mediaListPrivate.isChecked = media?.isListPrivate ?: false
                binding.mediaListPrivate.setOnCheckedChangeListener { _, checked ->
                    media?.isListPrivate = checked
                }
                val removeList = PrefManager.getCustomVal<Set<String>>("removeList", emptySet())
                var remove: Boolean? = null
                binding.mediaListShow.isChecked = media?.id?.toString() in removeList
                binding.mediaListShow.setOnCheckedChangeListener { _, checked ->
                    remove = checked
                }
                media?.userRepeat?.apply {
                    binding.mediaListRewatch.setText(this.toString())
                }

                media?.notes?.apply {
                    binding.mediaListNotes.setText(this)
                }

                if (media?.inCustomListsOf?.isEmpty() != false || isRescueMode)
                    binding.mediaListAddCustomList.apply {
                        (parent as? ViewGroup)?.removeView(this)
                    }

                binding.mediaListCustomListContainer.removeAllViews()
                if (!isRescueMode) {
                    val switchFont = ResourcesCompat.getFont(requireContext(), R.font.poppins_semi_bold)
                    val onSurface = requireContext().getThemeColor(com.google.android.material.R.attr.colorOnSurface)
                    val thumbTint = ContextCompat.getColorStateList(requireContext(), R.color.button_switch_track)
                    media?.inCustomListsOf?.forEach {
                        MaterialSwitch(requireContext()).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                            )
                            minHeight = 56.toPx
                            textSize = 16f
                            typeface = switchFont
                            setTextColor(onSurface)
                            thumbTintList = thumbTint
                            isChecked = it.value
                            text = it.key
                            setOnCheckedChangeListener { _, isChecked ->
                                media?.inCustomListsOf?.put(it.key, isChecked)
                            }
                            binding.mediaListCustomListContainer.addView(this)
                        }
                    }
                }

                restoredEdits?.let { edits ->
                    restoredEdits = null
                    binding.mediaListProgress.setText(edits.getString("progress"))
                    binding.mediaListVolumeProgress.setText(edits.getString("volumes"))
                    binding.mediaListScore.setText(edits.getString("score"), false)
                    binding.mediaListRewatch.setText(edits.getString("rewatch"))
                    binding.mediaListNotes.setText(edits.getString("notes"))
                    binding.mediaListShow.isChecked = edits.getBoolean("hide")
                    statusChips.select(edits.getInt("status"), smooth = false)
                    start.date = edits.getSerializable("start") as? FuzzyDate ?: FuzzyDate()
                    end.date = edits.getSerializable("end") as? FuzzyDate ?: FuzzyDate()
                    progressBackup = edits.getString("progressBackup")
                    startBackupDate = edits.getSerializable("startBackup") as? FuzzyDate
                    endBackupDate = edits.getSerializable("endBackup") as? FuzzyDate
                    renderDates()
                }
                captureEdits = {
                    Bundle().also { edits ->
                        edits.putString("progress", binding.mediaListProgress.text.toString())
                        edits.putString("volumes", binding.mediaListVolumeProgress.text.toString())
                        edits.putString("score", binding.mediaListScore.text.toString())
                        edits.putString("rewatch", binding.mediaListRewatch.text?.toString())
                        edits.putString("notes", binding.mediaListNotes.text?.toString())
                        edits.putBoolean("hide", binding.mediaListShow.isChecked)
                        edits.putInt("status", statusChips.index)
                        edits.putSerializable("start", start.date)
                        edits.putSerializable("end", end.date)
                        edits.putString("progressBackup", progressBackup)
                        edits.putSerializable("startBackup", startBackupDate)
                        edits.putSerializable("endBackup", endBackupDate)
                    }
                }

                binding.mediaListSave.setOnClickListener {
                    val progress = binding.mediaListProgress.text.toString().toIntOrNull()
                    val progressVolumes = binding.mediaListVolumeProgress.text.toString().toIntOrNull()
                    val score = scoreField.rawToSave()
                    val malScore = scoreField.rawForMal()
                    val status = statuses[statusChips.index.coerceIn(0, statuses.lastIndex)]
                    val rewatchText = binding.mediaListRewatch.text?.toString()
                    val notesText = binding.mediaListNotes.text?.toString()
                    val startD = start.date
                    val endD = end.date
                    scope.launch {
                        var saveSucceeded = true
                        withContext(Dispatchers.IO) {
                            if (media != null) {
                                val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
                                // In rescue mode the page comes from MAL and doesn't know AniList's notes,
                                // rewatches and dates: what wasn't changed here must not erase them.
                                fun <T> T.ifEdited(shown: T): T? = takeIf { !rescueMode || it != shown }
                                val rewatch = rewatchText?.toIntOrNull()?.ifEdited(media!!.userRepeat)
                                val notes = notesText?.ifEdited(media!!.notes.orEmpty())
                                val startDate = startD.ifEdited(media!!.userStartedAt)
                                val endDate = endD.ifEdited(media!!.userCompletedAt)
                                var anilistOk = true
                                var malOk = true
                                var anilistAttempted = false
                                var malAttempted = false
                                if (rescueMode) {
                                    val pending = PendingProgressUpdate(
                                        mediaId = media!!.id,
                                        idMAL = media!!.idMAL,
                                        isAnime = media!!.anime != null,
                                        progress = progress ?: 0,
                                        status = status,
                                        score = score,
                                        rewatch = rewatch,
                                        notes = notes,
                                        isPrivate = media?.isListPrivate ?: false,
                                        startDate = startDate,
                                        endDate = endDate,
                                        customLists = media?.inCustomListsOf
                                            ?.mapNotNull { if (it.value) it.key else null },
                                    )
                                    PendingProgressStore.update { PendingProgressRules.editByHand(it, pending) }
                                } else {
                                    anilistAttempted = true
                                    anilistOk = Anilist.mutation.editList(
                                        mediaID = media!!.id,
                                        progress = progress,
                                        progressVolumes = progressVolumes,
                                        score = score,
                                        repeat = rewatch,
                                        notes = notes,
                                        status = status,
                                        private = media?.isListPrivate ?: false,
                                        startedAt = startDate,
                                        completedAt = endDate,
                                        customList = media?.inCustomListsOf?.mapNotNull { if (it.value) it.key else null }
                                    )
                                }
                                if (ani.dantotsu.connections.malUpdatesEnabled() && MAL.token != null && media?.idMAL != null) {
                                    malAttempted = true
                                    malOk = MAL.query.editList(
                                        media!!.idMAL,
                                        media!!.anime != null,
                                        progress,
                                        malScore,
                                        status,
                                        rewatch,
                                        startDate,
                                        endDate
                                    )
                                }
                                saveSucceeded = (!anilistAttempted && !malAttempted) ||
                                    (anilistAttempted && anilistOk) ||
                                    (malAttempted && malOk)
                            }
                        }
                        if (!saveSucceeded) {
                            snackString(getString(R.string.list_update_failed))
                            return@launch
                        }
                        if (remove == true) {
                            PrefManager.setCustomVal("removeList", removeList.plus(media!!.id.toString()))
                        } else if (remove == false) {
                            PrefManager.setCustomVal("removeList", removeList.minus(media!!.id.toString()))
                        }
                        Refresh.all()
                        snackString(getString(R.string.list_updated))
                        dismissAllowingStateLoss()
                    }
                }

                binding.mediaListDelete.setOnClickListener {
                    confirmDeleteMediaFromList(requireContext(), scope, media) {
                        dismissAllowingStateLoss()
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        captureEdits = null
        progressWatcher?.let { _binding?.mediaListProgress?.removeTextChangedListener(it) }
        volumeWatcher?.let { _binding?.mediaListVolumeProgress?.removeTextChangedListener(it) }
        progressWatcher = null
        volumeWatcher = null
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val STATE_EDITS = "list_edits"
    }
}
