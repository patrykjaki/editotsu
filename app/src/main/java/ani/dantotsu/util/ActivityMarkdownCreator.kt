package ani.dantotsu.util

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.addTextChangedListener
import ani.dantotsu.R
import ani.dantotsu.buildMarkwon
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.databinding.ActivityMarkdownCreatorBinding
import ani.dantotsu.initActivity
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.setIconToggleSelected
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.toast
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import io.noties.markwon.editor.MarkwonEditor
import io.noties.markwon.editor.MarkwonEditorTextWatcher
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.core.util.lang.launchIO

internal object MarkdownComposerCopy {
    data class CopySpec(
        val titleRes: Int,
        val titleArg: String? = null,
        val hintRes: Int,
    )

    fun resolve(type: String, isEdit: Boolean, recipientName: String?): CopySpec {
        val hintRes = if (type == "activity") {
            R.string.composer_hint_status
        } else {
            R.string.composer_hint_reply
        }
        val cleanRecipient = recipientName?.trim()?.takeIf { it.isNotEmpty() }
        val (titleRes, titleArg) = when {
            type == "bio" -> R.string.composer_title_edit_bio to null
            isEdit -> R.string.edit to null
            type == "activity" -> R.string.composer_title_new_status to null
            type == "replyActivity" || type == "threadComment" -> R.string.reply to null
            type == "message" && cleanRecipient != null ->
                R.string.composer_title_message_to to cleanRecipient

            type == "message" -> R.string.composer_title_message to null
            type == "review" -> R.string.composer_title_new_review to null
            type == "thread" -> R.string.composer_title_new_thread to null
            else -> R.string.reply to null
        }
        return CopySpec(titleRes = titleRes, titleArg = titleArg, hintRes = hintRes)
    }
}

class ActivityMarkdownCreator : AppCompatActivity() {
    private lateinit var binding: ActivityMarkdownCreatorBinding
    private lateinit var type: String
    private var text: String = ""
    private var ping: String? = null
    private var parentId: Int = 0
    private var isPreviewMode: Boolean = false
    private var lastBottomInset: Int = 0
    private var selectedCategoryId: Int = ani.dantotsu.forum.ForumCategories.DEFAULT_CREATE_ID
    private var isPrivate: Boolean = false
    private var bioLoaded: Boolean = false
    private val markwon by lazy { buildMarkwon(this, false, anilist = true) }

    enum class MarkdownFormat(
        val syntax: String,
        val selectionOffset: Int,
        val viewId: Int,
    ) {
        BOLD("****", 2, R.id.formatBold),
        ITALIC("**", 1, R.id.formatItalic),
        STRIKETHROUGH("~~~~", 2, R.id.formatStrikethrough),
        SPOILER("~!!~", 2, R.id.formatSpoiler),
        LINK("[Placeholder](%s)", 0, R.id.formatLink),
        IMAGE("img(%s)", 0, R.id.formatImage),
        YOUTUBE("youtube(%s)", 0, R.id.formatYoutube),
        VIDEO("webm(%s)", 0, R.id.formatVideo),
        ORDERED_LIST("1. ", 3, R.id.formatListOrdered),
        UNORDERED_LIST("- ", 2, R.id.formatListUnordered),
        HEADING("# ", 2, R.id.formatTitle),
        CENTERED("~~~~~~", 3, R.id.formatCenter),
        QUOTE("> ", 2, R.id.formatQuote),
        CODE("``", 1, R.id.formatCode),
        UNDERLINE("<u></u>", 4, 0),
    }

    companion object {
        private const val STATE_TEXT = "composerText"
        private const val STATE_CATEGORY = "composerCategory"
        private const val STATE_PRIVATE = "composerPrivate"
        private const val STATE_BIO_LOADED = "composerBioLoaded"

        /** Single source: shared verified catalog (labels drive the dropdown). */
        val FORUM_CATEGORIES: List<Pair<Int, String>> =
            ani.dantotsu.forum.ForumCategories.ENTRIES.map { it.id to it.label }
    }

    @OptIn(DelicateCoroutinesApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        binding = ActivityMarkdownCreatorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val topInset = if (systemBars.top > 0) systemBars.top else statusBarHeight
            lastBottomInset = maxOf(systemBars.bottom, ime.bottom)

            binding.markdownCreatorHeader.updatePadding(
                left = systemBars.left,
                top = topInset,
                right = systemBars.right,
            )
            binding.markdownScrollView.updatePadding(
                left = systemBars.left,
                right = systemBars.right,
                bottom = if (isPreviewMode) lastBottomInset else 0,
            )
            binding.markdownOptionsContainer.updatePadding(
                left = systemBars.left,
                right = systemBars.right,
                bottom = lastBottomInset,
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        if (intent.hasExtra("type")) {
            type = intent.getStringExtra("type")!!
        } else {
            toast("Error: No type")
            finish()
            return
        }
        val editId = intent.getIntExtra("edit", -1)
        val userId = intent.getIntExtra("userId", -1)
        val mediaId = intent.getIntExtra("mediaId", -1)
        val recipientName = intent.getStringExtra("recipientName")
            ?: intent.getStringExtra("username")
        val initialSummary = intent.getStringExtra("summary") ?: ""
        val initialScore = intent.getIntExtra("score", 0)
        val initialTitle = intent.getStringExtra("title") ?: ""
        val initialCategories = intent.getIntegerArrayListExtra("categories")
        selectedCategoryId = initialCategories?.firstOrNull()
            ?: ani.dantotsu.forum.ForumCategories.DEFAULT_CREATE_ID
        isPrivate = intent.getBooleanExtra("private", false)
        savedInstanceState?.let {
            selectedCategoryId = it.getInt(STATE_CATEGORY, selectedCategoryId)
            isPrivate = it.getBoolean(STATE_PRIVATE, isPrivate)
            bioLoaded = it.getBoolean(STATE_BIO_LOADED, false)
        }
        parentId = intent.getIntExtra("parentId", -1)

        val copy = MarkdownComposerCopy.resolve(
            type = type,
            isEdit = editId != -1,
            recipientName = recipientName,
        )
        binding.markdownCreatorTitle.text = if (copy.titleArg != null) {
            getString(copy.titleRes, copy.titleArg)
        } else {
            getString(copy.titleRes)
        }
        val hintText = getString(copy.hintRes)
        binding.editText.hint = hintText
        binding.markdownPreview.hint = hintText

        ping = intent.getStringExtra("other")
        // the views restore themselves after onCreate, but Preview may do so before the editor
        text = savedInstanceState?.getString(STATE_TEXT) ?: ping ?: ""
        binding.editText.setText(text)
        updateSendEnabled()

        val markwonEditor = MarkwonEditor.create(markwon)
        binding.editText.addTextChangedListener(
            MarkwonEditorTextWatcher.withProcess(markwonEditor)
        )
        binding.editText.addTextChangedListener {
            if (!isPreviewMode) {
                text = it.toString()
            }
            updateSendEnabled()
            if (type == "review") {
                binding.reviewBodyCountText.text =
                    "Review body: ${it?.length ?: 0} / 2200 min characters"
            }
        }

        fun renderPrivateToggle(checked: Boolean) {
            binding.privateButton.setIconResource(
                if (checked) R.drawable.ic_round_lock_24 else R.drawable.ic_round_lock_open_24
            )
            binding.privateButton.setIconToggleSelected(checked)
        }

        when (type) {
            "replyActivity" -> if (parentId == -1) {
                toast("Error: No parent ID")
                finish()
                return
            }

            "activity" -> {
                binding.privateButton.isVisible = false
            }

            "message" -> {
                if (editId == -1) {
                    binding.privateButton.isVisible = true
                    binding.privateButton.isChecked = isPrivate
                    renderPrivateToggle(isPrivate)
                }
            }

            "review" -> {
                binding.reviewInputsContainer.isVisible = true
                binding.privateButton.isVisible = true
                if (initialSummary.isNotEmpty()) binding.reviewSummaryEditText.setText(initialSummary)
                if (initialScore > 0) binding.reviewScoreEditText.setText(initialScore.toString())
                binding.privateButton.isChecked = isPrivate
                renderPrivateToggle(isPrivate)
                binding.reviewBodyCountText.text =
                    "Review body: ${text.length} / 2200 min characters"
            }

            "thread" -> {
                binding.threadTitleLayout.isVisible = true
                binding.threadCategoryLayout.isVisible = true
                if (initialTitle.isNotEmpty()) binding.threadTitleEditText.setText(initialTitle)
                // set below from the saved id; a restored text would filter the dropdown to one row
                binding.threadCategoryAutoComplete.isSaveEnabled = false
                val categoryNames = FORUM_CATEGORIES.map { it.second }
                val categoryAdapter = ArrayAdapter(
                    this,
                    android.R.layout.simple_dropdown_item_1line,
                    categoryNames,
                )
                binding.threadCategoryAutoComplete.setAdapter(categoryAdapter)
                val defaultCategory = FORUM_CATEGORIES.find { it.first == selectedCategoryId }
                    ?: FORUM_CATEGORIES.first()
                binding.threadCategoryAutoComplete.setText(defaultCategory.second, false)
                binding.threadCategoryAutoComplete.setOnItemClickListener { _, _, position, _ ->
                    selectedCategoryId = FORUM_CATEGORIES.getOrNull(position)?.first
                        ?: ani.dantotsu.forum.ForumCategories.DEFAULT_CREATE_ID
                }
            }
        }

        binding.privateButton.addOnCheckedChangeListener { _, isChecked ->
            isPrivate = isChecked
            renderPrivateToggle(isChecked)
        }

        val fetchBio = if (savedInstanceState != null) !bioLoaded && ping.isNullOrBlank() else text.isBlank()
        if (type == "bio" && fetchBio) {
            launchIO {
                val currentBio = Anilist.userid?.let { Anilist.query.getUserRawBio(it) } ?: ""
                withContext(Dispatchers.Main) {
                    bioLoaded = true
                    if (currentBio.isNotBlank() && !isFinishing) {
                        text = currentBio
                        binding.editText.setText(currentBio)
                        binding.editText.setSelection(currentBio.length)
                        updateSendEnabled()
                    }
                }
            }
        }

        binding.previewButton.setIconToggleSelected(false)
        binding.previewButton.addOnCheckedChangeListener { button, isChecked ->
            isPreviewMode = isChecked
            button.setIconToggleSelected(isChecked)
            previewMarkdown(isChecked)
        }
        previewMarkdown(false)

        binding.markdownCreatorBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.createButton.setOnClickListener {
            if (text.isBlank()) {
                toast(getString(R.string.cannot_be_empty))
                return@setOnClickListener
            }

            val summary = binding.reviewSummaryEditText.text.toString().trim()
            val scoreText = binding.reviewScoreEditText.text.toString().trim()
            val titleText = binding.threadTitleEditText.text.toString().trim()

            if (type == "review") {
                if (text.length < 2200) {
                    toast(getString(R.string.review_body_min_length_error, text.length))
                    return@setOnClickListener
                }
                if (summary.length < 20 || summary.length > 120) {
                    toast(getString(R.string.review_summary_length_error))
                    return@setOnClickListener
                }
                val score = scoreText.toIntOrNull()
                if (score == null || score < 0 || score > 100) {
                    toast("Please enter a valid score between 0 and 100")
                    return@setOnClickListener
                }
            } else if (type == "thread") {
                if (titleText.length < 6) {
                    toast(getString(R.string.thread_title_length_error))
                    return@setOnClickListener
                }
            }

            customAlertDialog().apply {
                setTitle(R.string.warning)
                setMessage(R.string.post_to_anilist_warning)
                setPosButton(R.string.ok) {
                    launchIO {
                        val isEdit = editId != -1
                        val outcome = when (type) {
                            "activity" -> if (isEdit) {
                                Anilist.mutation.postActivity(text, editId)
                            } else {
                                Anilist.mutation.postActivity(text)
                            }

                            "review" -> {
                                val score = scoreText.toIntOrNull() ?: 0
                                Anilist.mutation.postReview(
                                    summary = summary,
                                    body = text,
                                    mediaId = mediaId,
                                    score = score,
                                    edit = if (isEdit) editId else null,
                                    isPrivate = isPrivate,
                                )
                            }

                            "bio" -> {
                                val ok = Anilist.mutation.updateUserBio(text)
                                AnilistMutations.PostResult(
                                    ok,
                                    if (ok) "Profile bio updated" else "Failed to update bio",
                                )
                            }

                            "thread" -> {
                                val mediaCategories =
                                    intent.getIntegerArrayListExtra("mediaCategories")
                                Anilist.mutation.saveThread(
                                    title = titleText,
                                    body = text,
                                    categories = arrayListOf(selectedCategoryId),
                                    mediaCategories = mediaCategories,
                                    edit = if (isEdit) editId else null,
                                )
                            }

                            "threadComment" -> {
                                val parentCommentId = if (parentId != -1) parentId else null
                                val threadId = intent.getIntExtra("threadId", -1)
                                Anilist.mutation.saveThreadComment(
                                    threadId = threadId,
                                    comment = text,
                                    parentCommentId = parentCommentId,
                                    edit = if (isEdit) editId else null,
                                )
                            }

                            "replyActivity" -> if (isEdit) {
                                Anilist.mutation.postReply(parentId, text, editId)
                            } else {
                                Anilist.mutation.postReply(parentId, text)
                            }

                            "message" -> if (isEdit) {
                                Anilist.mutation.postMessage(userId, text, editId)
                            } else {
                                Anilist.mutation.postMessage(userId, text, isPrivate = isPrivate)
                            }

                            else -> AnilistMutations.PostResult(false, "Error: Unknown type")
                        }
                        withContext(Dispatchers.Main) {
                            toast(outcome.message)
                            // On failure the editor and its text stay open for a retry.
                            if (outcome.ok) {
                                finish()
                            }
                        }
                    }
                }
                setNeutralButton(R.string.open_rules) {
                    openLinkInBrowser("https://anilist.co/forum/thread/14")
                }
                setNegButton(R.string.cancel)
                show()
            }
        }

        binding.editText.requestFocus()
        setupMarkdownButtons()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_TEXT, text)
        outState.putInt(STATE_CATEGORY, selectedCategoryId)
        outState.putBoolean(STATE_PRIVATE, isPrivate)
        outState.putBoolean(STATE_BIO_LOADED, bioLoaded)
    }

    private fun updateSendEnabled() {
        binding.createButton.isEnabled = text.isNotBlank()
    }

    private fun setupMarkdownButtons() {
        MarkdownFormat.entries.forEach { format ->
            if (format.viewId != 0) {
                findViewById<View>(format.viewId)?.setOnClickListener {
                    applyMarkdownFormat(format)
                }
            }
        }
    }

    private fun applyMarkdownFormat(format: MarkdownFormat) {
        val rawStart = binding.editText.selectionStart.coerceAtLeast(0)
        val rawEnd = binding.editText.selectionEnd.coerceAtLeast(0)
        val start = minOf(rawStart, rawEnd)
        val end = maxOf(rawStart, rawEnd)

        if (start != end) {
            val selectedText = binding.editText.text?.substring(start, end) ?: ""
            val lines = selectedText.split("\n")

            val newText = when (format) {
                MarkdownFormat.UNORDERED_LIST -> {
                    lines.joinToString("\n") { "- $it" }
                }

                MarkdownFormat.ORDERED_LIST -> {
                    lines.mapIndexed { index, line -> "${index + 1}. $line" }.joinToString("\n")
                }

                else -> {
                    if (format.syntax.contains("%s")) {
                        String.format(format.syntax, selectedText)
                    } else {
                        format.syntax.substring(0, format.selectionOffset) +
                            selectedText +
                            format.syntax.substring(format.selectionOffset)
                    }
                }
            }

            binding.editText.text?.replace(start, end, newText)
            binding.editText.setSelection(start + newText.length)
        } else {
            if (format.syntax.contains("%s")) {
                showInputDialog(format, start)
            } else {
                val newText = format.syntax
                binding.editText.text?.insert(start, newText)
                binding.editText.setSelection(start + format.selectionOffset)
            }
        }
    }

    private fun showInputDialog(format: MarkdownFormat, position: Int) {
        val inputLayout = TextInputLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            isHintEnabled = true
        }

        val inputEditText = TextInputEditText(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        inputLayout.addView(inputEditText)

        val container = FrameLayout(this).apply {
            addView(inputLayout)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setPadding(0, 0, 0, 0)
        }
        customAlertDialog().apply {
            setTitle(getString(R.string.composer_paste_link))
            setCustomView(container)
            setPosButton(getString(R.string.ok)) {
                val input = inputEditText.text.toString()
                val formattedText = String.format(format.syntax, input)
                binding.editText.text?.insert(position, formattedText)
                binding.editText.setSelection(position + formattedText.length)
            }
            setNegButton(getString(R.string.cancel))
        }.show()

        inputEditText.requestFocus()
    }

    private fun previewMarkdown(preview: Boolean) {
        binding.markdownOptionsContainer.isVisible = !preview
        binding.markdownScrollView.updatePadding(
            bottom = if (preview) lastBottomInset else 0,
        )
        if (preview) {
            WindowInsetsControllerCompat(window, binding.root).hide(WindowInsetsCompat.Type.ime())
            binding.editText.isVisible = false
            binding.editText.isEnabled = false
            binding.markdownPreview.isVisible = true
            markwon.setMarkdown(binding.markdownPreview, AniMarkdown.getBasicAniHTML(text))
        } else {
            binding.editText.isVisible = true
            binding.markdownPreview.isVisible = false
            if (binding.editText.text.toString() != text) {
                binding.editText.setText(text)
            }
            binding.editText.isEnabled = true
        }
    }
}
