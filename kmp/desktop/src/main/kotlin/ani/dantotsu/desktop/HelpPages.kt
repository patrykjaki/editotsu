package ani.dantotsu.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.github.Contributors

private val answers = listOf(
    R.string.faq_section_start to listOf(
        R.string.question_1 to R.string.desktop_faq_intro,
        R.string.question_21 to R.string.desktop_faq_sources,
        R.string.question_17 to R.string.desktop_faq_keys,
    ),
    R.string.faq_section_move to listOf(R.string.desktop_faq_backup_question to R.string.desktop_faq_backup),
    R.string.faq_section_watch to listOf(
        R.string.question_13 to R.string.desktop_faq_match,
        R.string.question_7 to R.string.desktop_faq_download,
        R.string.question_15 to R.string.desktop_faq_skip,
        R.string.question_20 to R.string.desktop_faq_songs,
    ),
    R.string.faq_section_accounts to listOf(R.string.question_18 to R.string.desktop_faq_login),
)

@Composable
internal fun DesktopFaq(initialQuery: String = "") {
    var query by remember { mutableStateOf(initialQuery) }
    val expanded = remember(query) { mutableStateMapOf<Int, Boolean>() }
    SmallField(query, text(R.string.search), Modifier.fillMaxWidth(), Icons.Search) { query = it }
    val words = query.trim()
    val sections = answers.mapNotNull { (heading, rows) ->
        val matches = rows.filter { (q, a) -> listOf(heading, q, a).any { text(it).contains(words, ignoreCase = true) } }
        if (matches.isEmpty()) null else heading to matches
    }
    if (sections.isEmpty()) Text(text(R.string.nothing_here), color = MaterialTheme.colorScheme.onSurfaceVariant)
    sections.forEach { (heading, questions) ->
        RowsHeading(text(heading))
        Group {
            questions.forEachIndexed { index, (question, answer) ->
                if (index > 0) Divider()
                val open = expanded[question] ?: words.isNotEmpty()
                Column(Modifier.fillMaxWidth().semantics {
                    stateDescription = text(if (open) R.string.faq_open else R.string.faq_closed)
                }.clickable(role = Role.Button) { expanded[question] = !open }) {
                    Line(text(question)) { Icon(Icons.Down, null, Modifier.size(20.dp).rotate(if (open) 180f else 0f)) }
                    if (open) Text(text(answer), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun ContributorList() {
    val browser = LocalUriHandler.current
    val people = remember { Contributors().getContributors() }
    Group {
        people.forEachIndexed { index, person ->
            if (index > 0) Divider()
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { browser.openUri(person.url) }.padding(14.dp),
                Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
                    var loaded by remember(person.pfp) { mutableStateOf(false) }
                    if (!loaded) Text(person.name.take(1).uppercase(), style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer)
                    AsyncImage(picture(person.pfp, 84, 84), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                        onSuccess = { loaded = true }, onError = { loaded = false })
                }
                Column(Modifier.weight(1f)) {
                    Text(person.name, style = MaterialTheme.typography.titleSmall)
                    Text(person.role, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Browser, text(R.string.open_in_browser), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
