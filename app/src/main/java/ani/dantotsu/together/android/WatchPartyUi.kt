package ani.dantotsu.together.android

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDialog
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.databinding.ActivityPlayerBinding
import ani.dantotsu.databinding.ItemChoiceOptionBinding
import ani.dantotsu.databinding.SheetWatchPartyBinding
import ani.dantotsu.media.anime.player.PlayerLook
import ani.dantotsu.media.anime.player.showActive
import ani.dantotsu.others.VideoPanel
import ani.dantotsu.px
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.together.Problem
import ani.dantotsu.together.RoomMember
import ani.dantotsu.together.RoomServer
import ani.dantotsu.together.RoomStatus
import ani.dantotsu.together.WatchPartyText
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.security.SecureRandom

/** The watch party in the player: its button, the sheet beside the video and the pill over it. */
class WatchPartyUi(
    private val activity: AppCompatActivity,
    private val binding: ActivityPlayerBinding,
    val button: ImageButton,
) {
    private var watching: Job? = null
    private var shownChat = 0L
    private var wasInRoom = false
    private var inPip = false
    /** A chat line or the end of the room, shown for a moment before what lasts. */
    private var passing: String? = null
    private val endPassing = Runnable {
        passing = null
        showPill(WatchParty.status.value)
    }

    /** Follows the room from now on. Before the first room or sheet this isn't needed. */
    fun watch() {
        if (watching != null) return
        wasInRoom = WatchParty.inRoom
        shownChat = WatchParty.chat.value.lastOrNull()?.id ?: 0L
        watching = activity.lifecycleScope.launch {
            launch { WatchParty.status.collect(::onStatus) }
            launch {
                WatchParty.chat.collect { lines ->
                    val last = lines.lastOrNull()
                    if (last != null && last.id > shownChat && !last.isMe) {
                        pass(activity.getString(R.string.watch_party_chat, last.name, last.text))
                    }
                    shownChat = last?.id ?: 0L
                }
            }
        }
    }

    fun pip(on: Boolean) {
        inPip = on
        if (watching != null) showPill(WatchParty.status.value)
    }

    /** Also after the look changed: the plain one dims an icon while it is on, like the sleep timer. */
    fun markButton(on: Boolean = WatchParty.inRoom) {
        button.alpha = if (on && !PlayerLook.worn.lively) 0.6f else 1f
        button.showActive(on)
    }

    private fun onStatus(status: RoomStatus) {
        val on = status.inRoom
        markButton(on)
        button.contentDescription = activity.getString(if (on) R.string.watch_party_on else R.string.watch_party)
        if (wasInRoom && !on) status.problem?.let { pass(activity.reason(it)) }
        wasInRoom = on
        showPill(status)
    }

    private fun pass(text: String) {
        passing = text
        binding.partyPill.removeCallbacks(endPassing)
        binding.partyPill.postDelayed(endPassing, PASSING_MS)
        showPill(WatchParty.status.value)
    }

    private fun showPill(status: RoomStatus) {
        val action = binding.partyPillAction
        fun act(@DrawableRes icon: Int, @StringRes label: Int, run: () -> Unit) {
            action.setIconResource(icon)
            action.contentDescription = activity.getString(label)
            action.setOnClickListener { run() }
        }
        val text = when {
            passing != null -> passing
            status.waitingFor.isNotEmpty() -> {
                act(R.drawable.ic_round_play_arrow_24, R.string.watch_party_start) { WatchParty.startAnyway() }
                activity.getString(R.string.watch_party_waiting, status.waitingFor.joinToString())
            }
            status.behind -> {
                act(R.drawable.ic_round_sync_24, R.string.watch_party_catch_up) { WatchParty.catchUp() }
                activity.getString(R.string.watch_party_behind)
            }
            else -> null
        }
        action.isVisible = passing == null
        if (text != null) binding.partyPillText.text = text
        binding.partyPill.isVisible = text != null && !inPip
    }

    /** The room, or the form to create or join one; [invite] fills it in. */
    fun openSheet(invite: WatchPartyText.Invite? = null, onClose: () -> Unit): AppCompatDialog {
        watch()
        val dialog = VideoPanel.create(activity)
        val sheet = SheetWatchPartyBinding.inflate(LayoutInflater.from(activity))
        dialog.setContentView(sheet.root)
        dialog.setTitle(activity.getString(R.string.watch_party))
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        ViewCompat.setOnApplyWindowInsetsListener(sheet.root) { view, insets ->
            val edge = insets.getInsets(
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.ime()
            )
            view.updatePadding(right = edge.right, bottom = edge.bottom)
            insets
        }
        Form(sheet, invite)
        var rows: List<RoomMember>? = null
        val following = activity.lifecycleScope.launch {
            WatchParty.status.collect { status ->
                sheet.show(status)
                if (rows != status.members) sheet.showMembers(status.members)
                rows = status.members
            }
        }
        dialog.setOnDismissListener {
            following.cancel()
            // the reason of a failed try was read
            if (!WatchParty.inRoom) WatchParty.leave()
            onClose()
        }
        dialog.show()
        VideoPanel.fit(dialog, sheet.root, WIDTH_DP)
        ViewCompat.requestApplyInsets(sheet.root)
        return dialog
    }

    private fun SheetWatchPartyBinding.show(status: RoomStatus) {
        val inside = status.inRoom
        partyForm.isVisible = !inside
        partyMembers.isVisible = inside
        partyShare.isVisible = inside
        partyLeave.isVisible = inside
        partyTitle.text = if (inside) status.room else activity.getString(R.string.watch_party)
        partyNote.text = when (status.phase) {
            RoomStatus.Phase.NONE -> status.problem?.let { activity.reason(it) } ?: activity.getString(R.string.watch_party_new_hint)
            RoomStatus.Phase.CONNECTING -> activity.getString(R.string.watch_party_connecting)
            RoomStatus.Phase.RECONNECTING -> activity.getString(R.string.watch_party_reconnecting)
            RoomStatus.Phase.JOINED -> status.host?.let { activity.getString(R.string.watch_party_host, it) }
                ?: activity.getString(R.string.watch_party_link_note)
        }
        partyShare.setOnClickListener { status.server?.let { share(WatchPartyText.inviteLink(status.room, it)) } }
        partyLeave.setOnClickListener { WatchParty.leave() }
    }

    private fun share(link: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
        activity.startActivity(Intent.createChooser(send, activity.getString(R.string.watch_party_share)))
    }

    private fun SheetWatchPartyBinding.showMembers(members: List<RoomMember>) {
        partyMembers.removeAllViews()
        val iconPadding = 5f.px
        members.forEachIndexed { index, member ->
            val row = ItemChoiceOptionBinding.inflate(LayoutInflater.from(activity), partyMembers, false)
            row.optionLabel.text = if (member.isMe) activity.getString(R.string.watch_party_me, member.name) else member.name
            row.optionDetail.text = listOfNotNull(
                member.label ?: activity.getString(R.string.watch_party_nothing_open),
                if (member.otherCut) activity.getString(R.string.watch_party_other_cut) else null,
            ).joinToString("\n")
            row.optionDetail.isVisible = true
            row.optionIconCard.isVisible = true
            row.optionIcon.setPadding(iconPadding, iconPadding, iconPadding, iconPadding)
            row.optionIcon.setImageResource(
                when (member.ready) {
                    true -> R.drawable.ic_round_check_circle_24
                    false -> R.drawable.ic_round_timer_24
                    null -> R.drawable.ic_round_person_24
                }
            )
            row.optionIcon.setColorFilter(
                MaterialColors.getColor(
                    row.root,
                    if (member.ready == true) androidx.appcompat.R.attr.colorPrimary
                    else com.google.android.material.R.attr.colorOnSurfaceVariant,
                )
            )
            val ready = when (member.ready) {
                true -> activity.getString(R.string.watch_party_ready)
                false -> activity.getString(R.string.watch_party_not_ready)
                null -> null
            }
            row.root.contentDescription = listOfNotNull(row.optionLabel.text, ready, row.optionDetail.text).joinToString()
            ViewCompat.setScreenReaderFocusable(row.root, true)
            SettingsCards.apply(row.root, first = index == 0, last = index == members.lastIndex, onSheet = true)
            partyMembers.addView(row.root)
        }
    }

    /** Create or join. A link only fills the fields in, so its server is always seen before the tap. */
    private inner class Form(private val sheet: SheetWatchPartyBinding, invite: WatchPartyText.Invite?) {
        private val random = SecureRandom()
        private val hidden = PrefManager.getVal<Boolean>(PrefName.Incognito)
        private var invited: RoomServer? = null

        init {
            sheet.partyServer.setText(PrefManager.getVal<String>(PrefName.WatchPartyServer))
            // in incognito nothing typed before is told or kept
            sheet.partyNameLayout.isVisible = !hidden
            sheet.partyName.setText(
                PrefManager.getVal<String>(PrefName.WatchPartyName).takeIf { it.isNotEmpty() && !hidden } ?: newName()
            )
            sheet.partyRoom.doAfterTextChanged { text ->
                sheet.partyRoomLayout.error = null
                sheet.partyJoin.setText(if (text.isNullOrBlank()) R.string.watch_party_create else R.string.watch_party_join)
            }
            sheet.partyServer.doAfterTextChanged { sheet.partyServerLayout.error = null }
            sheet.partyRoomLayout.setEndIconOnClickListener { paste() }
            sheet.partyPassword.setOnEditorActionListener { _, action, _ ->
                (action == EditorInfo.IME_ACTION_DONE).also { if (it) join() }
            }
            sheet.partyJoin.setOnClickListener { join() }
            invite?.let(::fill)
        }

        private fun newName() = WatchPartyText.newUsername(random::nextInt)

        private fun fill(invite: WatchPartyText.Invite) {
            sheet.partyRoom.setText(invite.room)
            invite.server?.let {
                invited = it
                sheet.partyServer.setText(it.toString())
            }
        }

        private fun paste() {
            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(activity)?.toString()?.trim()
            if (text.isNullOrEmpty()) return
            val invite = WatchPartyText.parseInvite(text)
            if (invite != null) fill(invite) else sheet.partyRoomLayout.fail(R.string.watch_party_bad_room)
        }

        private fun join() {
            val typed = sheet.partyRoom.text?.toString()?.trim().orEmpty()
            val invite = WatchPartyText.parseInvite(typed)
            if (typed.isNotEmpty() && invite == null) return sheet.partyRoomLayout.fail(R.string.watch_party_bad_room)
            if (invite?.server != null) return fill(invite)
            val server = RoomServer.parse(sheet.partyServer.text?.toString())
                ?: return sheet.partyServerLayout.fail(R.string.watch_party_bad_server)
            val name = WatchPartyText.cleanText(sheet.partyName.text?.toString().orEmpty(), WatchPartyText.MAX_USERNAME)
                .ifEmpty { newName() }
            if (!hidden) {
                PrefManager.setVal(PrefName.WatchPartyServer, server.toString())
                PrefManager.setVal(PrefName.WatchPartyName, name)
            }
            WatchParty.join(
                server, invite?.room ?: WatchPartyText.newRoomName(random::nextInt), name,
                sheet.partyPassword.text?.toString().orEmpty(), fromInvite = server == invited,
            )
        }

        private fun TextInputLayout.fail(@StringRes why: Int) {
            error = activity.getString(why)
            requestFocus()
        }
    }

    private companion object {
        const val WIDTH_DP = 360
        const val PASSING_MS = 3_000L

        fun Context.reason(problem: Problem): String = when (problem) {
            Problem.CannotConnect -> getString(R.string.watch_party_no_connection)
            Problem.ConnectionLost -> getString(R.string.watch_party_lost)
            Problem.NoEncryption -> getString(R.string.watch_party_no_encryption)
            Problem.BadCertificate -> getString(R.string.watch_party_bad_certificate)
            Problem.PrivateAddress -> getString(R.string.watch_party_private)
            is Problem.Refused ->
                if (problem.message.isEmpty()) getString(R.string.watch_party_refused)
                else getString(R.string.watch_party_refused_why, problem.message)
        }
    }
}
