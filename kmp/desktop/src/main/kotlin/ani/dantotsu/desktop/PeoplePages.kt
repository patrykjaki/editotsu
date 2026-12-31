package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.media.AnilistBioParser
import ani.dantotsu.media.Author
import ani.dantotsu.media.BioFact
import ani.dantotsu.media.Character
import ani.dantotsu.media.Media
import ani.dantotsu.media.Studio
import ani.dantotsu.media.facts
import ani.dantotsu.profile.User
import ani.dantotsu.shared.plainText
import coil3.compose.AsyncImage

/** Somebody in a row: a picture, a name and what they are there. */
class Face(val id: Int, val name: String?, val picture: String?, val role: String?, private val place: String, val open: () -> Unit) {
    val link get() = "https://anilist.co/$place/$id"
}

fun Character.face(state: AppState) = Face(id, name, image, role.takeIf { it.isNotBlank() }?.let(::words), "character") { state.open(this) }

fun Author.face(state: AppState) = Face(id, name, image, role, "staff") { state.open(this) }

fun Studio.face(state: AppState) = Face(id.toInt(), name, imageUrl, null, "studio") { state.open(this) }

fun User.face(state: AppState) = Face(id, name, pfp, null, "user") { state.openProfile(id, name, pfp) }

/** People or studios, page after page. */
@Composable
fun FaceGrid(listing: Listing<Face>) = Loaded(listing.load, listing::next) { faces ->
    if (faces.isEmpty()) return@Loaded Middle { Text("No results", style = MaterialTheme.typography.titleMedium) }
    val grid = rememberLazyGridState()
    LazyVerticalGrid(
        GridCells.Adaptive(FACE_WIDTH), Modifier.fillMaxSize(), grid,
        contentPadding = PaddingValues(start = pageStart, end = pageEnd, top = 8.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) { itemsIndexed(faces, key = { _, it -> it.id }) { index, it -> FaceCard(it, Modifier.arrives(if (index < 20) index else 0)) } }
    AsksForMore(listing, grid)
}

private val FACE_WIDTH = 104.dp
private const val FACE_RATIO = 0.75f

@Composable
fun FaceRow(heading: String, faces: List<Face>) {
    if (faces.isEmpty()) return
    Heading(heading)
    ArrowRow(FACE_WIDTH / FACE_RATIO) {
        itemsIndexed(faces.distinctBy { it.id }, key = { _, it -> it.id }) { index, it -> FaceCard(it, Modifier.arrives(index)) }
    }
}

@Composable
private fun FaceCard(face: Face, modifier: Modifier) = LinkMenu(face.name, face.link, face.open) {
    val mouse = remember { MutableInteractionSource() }
    Column(modifier.lifts(mouse).width(FACE_WIDTH).clickable(mouse, indication = null, role = Role.Button, onClick = face.open)) {
        Portrait(face.picture, Modifier.width(FACE_WIDTH))
        Text(face.name.orEmpty(), Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        face.role?.let {
            Text(it, Modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Portrait(address: String?, modifier: Modifier) = AsyncImage(
    picture(address, 460, 613), contentDescription = null, // the name is written next to it
    modifier.aspectRatio(FACE_RATIO).clip(COVER_SHAPE).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentScale = ContentScale.Crop,
)

@Composable
fun CharacterPage(state: AppState, character: Character) {
    LaunchedEffect(character) { state.artwork = character.banner ?: character.image }
    PersonPage(character.name, character.image, state.characters[character.id], { state.loadCharacter(character) }, { it.image }, { it.facts(checkNotNull(currContext())) }, { it.description }) {
        item("voices") { FaceRow(text(R.string.voice_actors), it.voiceActor.orEmpty().map { voice -> voice.face(state) }) }
        item("roles") { Works(text(R.string.roles), it.roles.orEmpty(), "character ${it.id}", state) }
    }
}

@Composable
fun StaffPage(state: AppState, author: Author) {
    LaunchedEffect(author) { state.artwork = author.image }
    PersonPage(author.name, author.image, state.authors[author.id], { state.loadAuthor(author) }, { it.image }, { it.facts(checkNotNull(currContext())) }, { it.about }) {
        item("characters") { FaceRow(text(R.string.characters), it.character.orEmpty().map { voiced -> voiced.face(state) }) }
        item("works") {
            Works(text(R.string.works_title), it.yearMedia.orEmpty().values.flatten().sortedByDescending { media -> media.popularity ?: 0 }, "staff ${it.id}", state)
        }
    }
}

/** One title with several jobs is there once, with all of them. */
@Composable
private fun Works(heading: String, media: List<Media>, place: String, state: AppState) {
    val jobs = remember(media) { media.groupBy({ it.id }, { it.relation }).mapValues { (_, all) -> all.filterNotNull().distinct().joinToString(", ") } }
    CoverRow(heading, media, place, state::open) { title ->
        jobs[title.id]?.takeIf { it.isNotEmpty() }?.let { Note(if (title.manga != null) Icons.Manga else Icons.Anime, it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> PersonPage(
    name: String?, picture: String?, load: Load<T>?, retry: () -> Unit,
    larger: (T) -> String?, facts: (T) -> List<BioFact>, about: (T) -> String?,
    rows: androidx.compose.foundation.lazy.LazyListScope.(T) -> Unit,
) = Column(Modifier.fillMaxSize()) {
    Loaded(load, retry) { person ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = PAGE_TOP, bottom = 24.dp)) {
            item("person") {
                val bio = remember(person) { AnilistBioParser.parse(facts(person), about(person)) }
                Row(Modifier.padding(start = pageStart, end = pageEnd), Arrangement.spacedBy(24.dp)) {
                    Portrait(larger(person) ?: picture, Modifier.arrives().width(184.dp))
                    Column(Modifier.widthIn(max = 720.dp), Arrangement.spacedBy(16.dp)) {
                        Text(name.orEmpty(), Modifier.arrives(1), style = MaterialTheme.typography.headlineMedium)
                        FlowRow(Modifier.arrives(2), Arrangement.spacedBy(24.dp), Arrangement.spacedBy(8.dp)) {
                            bio.facts.forEach { (label, value) ->
                                Column {
                                    Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                                    Text(plainText(value), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                        val words = readable(bio.body)
                        if (words.isNotEmpty()) SelectionContainer { Text(words, Modifier.arrives(3), style = MaterialTheme.typography.bodyLarge) }
                    }
                }
            }
            rows(person)
        }
    }
}

private val links = Regex("""\[([^\]]+)]\([^)]*\)""")
private val spoilers = Regex("""~!.*?!~""", RegexOption.DOT_MATCHES_ALL)
private val marks = Regex("""(\*\*|__|~~~)""")

/** What people write on AniList without its marks. What gives away the story is left out. */
private fun readable(words: String) = plainText(words.replace(spoilers, "").replace(links, "$1").replace(marks, ""))

@Composable
fun StudioPage(state: AppState, opened: Opened.House) = Column(Modifier.fillMaxSize()) {
    PageHeading(opened.studio.name)
    Loaded(state.studios[opened.studio.id], { state.loadStudio(opened.studio) }) { studio ->
        val works = studio.yearMedia.orEmpty().flatMap { (year, media) -> media.map { it to year } }.distinctBy { it.first.id }
        LaunchedEffect(Unit) { state.artwork = works.maxByOrNull { it.first.popularity ?: 0 }?.first?.run { banner ?: cover } }
        CoverGrid {
            itemsIndexed(works, key = { _, it -> it.first.id }) { index, (media, year) ->
                CoverCard(media, "studio ${studio.id}", state::open, Modifier.arrives(if (index < 20) index else 0), Note(Icons.Calendar, words(year)))
            }
        }
    }
}
