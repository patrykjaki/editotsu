package ani.dantotsu.util

import ani.dantotsu.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkdownComposerCopyTest {

    @Test
    fun `status uses new status title and status hint`() {
        val spec = MarkdownComposerCopy.resolve(type = "activity", isEdit = false, recipientName = null)
        assertEquals(R.string.composer_title_new_status, spec.titleRes)
        assertNull(spec.titleArg)
        assertEquals(R.string.composer_hint_status, spec.hintRes)
    }

    @Test
    fun `editing status keeps status hint and uses edit title`() {
        val spec = MarkdownComposerCopy.resolve(type = "activity", isEdit = true, recipientName = null)
        assertEquals(R.string.edit, spec.titleRes)
        assertEquals(R.string.composer_hint_status, spec.hintRes)
    }

    @Test
    fun `reply uses reply title and reply hint`() {
        val activityReply = MarkdownComposerCopy.resolve(type = "replyActivity", isEdit = false, recipientName = null)
        assertEquals(R.string.reply, activityReply.titleRes)
        assertEquals(R.string.composer_hint_reply, activityReply.hintRes)

        val threadReply = MarkdownComposerCopy.resolve(type = "threadComment", isEdit = false, recipientName = null)
        assertEquals(R.string.reply, threadReply.titleRes)
        assertEquals(R.string.composer_hint_reply, threadReply.hintRes)
    }

    @Test
    fun `message shows recipient name when provided`() {
        val withRecipient = MarkdownComposerCopy.resolve(type = "message", isEdit = false, recipientName = "Nonogon")
        assertEquals(R.string.composer_title_message_to, withRecipient.titleRes)
        assertEquals("Nonogon", withRecipient.titleArg)
        assertEquals(R.string.composer_hint_reply, withRecipient.hintRes)

        val withoutRecipient = MarkdownComposerCopy.resolve(type = "message", isEdit = false, recipientName = "   ")
        assertEquals(R.string.composer_title_message, withoutRecipient.titleRes)
        assertNull(withoutRecipient.titleArg)
        assertEquals(R.string.composer_hint_reply, withoutRecipient.hintRes)

        val editMessage = MarkdownComposerCopy.resolve(type = "message", isEdit = true, recipientName = "Nonogon")
        assertEquals(R.string.edit, editMessage.titleRes)
        assertNull(editMessage.titleArg)
    }

    @Test
    fun `review thread and bio resolve expected titles and reply hint`() {
        assertEquals(
            R.string.composer_title_new_review,
            MarkdownComposerCopy.resolve(type = "review", isEdit = false, recipientName = null).titleRes,
        )
        assertEquals(
            R.string.composer_title_new_thread,
            MarkdownComposerCopy.resolve(type = "thread", isEdit = false, recipientName = null).titleRes,
        )
        assertEquals(
            R.string.composer_title_edit_bio,
            MarkdownComposerCopy.resolve(type = "bio", isEdit = false, recipientName = null).titleRes,
        )
        assertEquals(
            R.string.composer_hint_reply,
            MarkdownComposerCopy.resolve(type = "review", isEdit = false, recipientName = null).hintRes,
        )
    }
}
