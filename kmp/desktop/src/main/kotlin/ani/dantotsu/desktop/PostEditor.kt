package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AnilistMutations.PostResult
import ani.dantotsu.util.MarkdownFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class PostDraft {
    var value by mutableStateOf(TextFieldValue())
    var sending by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
        private set

    fun format(style: MarkdownFormat, link: String? = null) {
        val body = value.text
        val range = value.selection
        val selected = body.substring(range.min, range.max)
        val inserted = style.wrap(link ?: selected)
        if (style == MarkdownFormat.LINK) {
            val label = inserted.substringAfter('[').substringBefore(']')
            value = TextFieldValue(body.replaceRange(range.min, range.max, inserted), TextRange(range.min + 1, range.min + 1 + label.length))
            return
        }
        val cursor = range.min + if (selected.isEmpty() && link == null) style.selectionOffset else inserted.length
        value = TextFieldValue(body.replaceRange(range.min, range.max, inserted), TextRange(cursor))
    }

    suspend fun send(write: suspend (String) -> PostResult): Boolean {
        val body = value.text.trim()
        if (sending || body.isEmpty()) return false
        sending = true
        problem = null
        return try {
            val result = withContext(Dispatchers.IO) { write(body) }
            if (result.ok) value = TextFieldValue()
            else problem = result.message.ifBlank { text(R.string.post_failed) }
            result.ok
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            problem = text(R.string.post_failed)
            false
        } finally {
            sending = false
        }
    }
}

@Composable
internal fun PostEditor(draft: PostDraft, hint: Int, write: suspend (String) -> PostResult, sent: () -> Unit) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    var inserting by remember(draft) { mutableStateOf<MarkdownFormat?>(null) }
    var link by remember(inserting) { mutableStateOf("") }
    Column(Modifier.card(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicTextField(draft.value, { draft.value = it }, Modifier.fillMaxWidth().heightIn(min = 60.dp),
            enabled = !draft.sending, maxLines = 6, cursorBrush = SolidColor(colors.primary),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface)) { field ->
            Box {
                if (draft.value.text.isEmpty()) Text(text(hint), color = colors.onSurfaceVariant)
                field()
            }
        }
        if (!draft.sending) {
            BoxWithConstraints {
                val columns = if (maxWidth >= 556.dp) 14 else 7
                FlowRow(maxItemsInEachRow = columns, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MarkdownFormat.entries.filter { it.icon != 0 }.forEach { style ->
                        Round(checkNotNull(Icons.of(style.icon)), text(style.label), inserting == style) {
                            if (style.syntax.contains("%s") && draft.value.selection.collapsed) {
                                inserting = if (style == inserting) null else style
                            } else {
                                inserting = null
                                draft.format(style)
                            }
                        }
                    }
                }
            }
            inserting?.let { style ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallField(link, text(R.string.composer_paste_link), Modifier.weight(1f), Icons.Link) { link = it }
                    Round(Icons.Close, text(R.string.cancel)) { inserting = null }
                    if (link.isNotBlank()) Round(Icons.Add, text(style.label)) {
                        draft.format(style, link.trim())
                        inserting = null
                    }
                }
            }
        }
        draft.problem?.let { Text(it, color = colors.error) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(text(R.string.post_to_anilist_warning), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (draft.sending) Working(28.dp)
            else if (draft.value.text.isNotBlank() && inserting == null) Round(Icons.Send, text(R.string.composer_send), true) {
                scope.launch { if (draft.send(write)) sent() }
            }
        }
    }
}
