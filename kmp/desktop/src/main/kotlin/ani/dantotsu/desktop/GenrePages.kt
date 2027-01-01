package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import coil3.compose.AsyncImage

/** Empty until the genres are there; a page doesn't fail because of them. */
@Composable
fun GenreRow(state: AppState, kind: Kind) {
    LaunchedEffect(Unit) { state.loadGenres() }
    val names = (state.genres as? Load.Done)?.value ?: return
    Column {
        Heading(text(R.string.genres))
        ArrowRow(TILE_HEIGHT) { itemsIndexed(names, key = { _, it -> it }) { index, it -> GenreTile(it, state.genrePictures[it], Modifier.arrives(index)) { state.openGenre(it, kind) } } }
    }
}

private val TILE_HEIGHT = 104.dp

@Composable
private fun GenreTile(name: String, address: String?, modifier: Modifier, open: () -> Unit) {
    val mouse = remember { MutableInteractionSource() }
    Box(
        modifier.lifts(mouse).size(208.dp, TILE_HEIGHT).clip(cardShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(mouse, indication = null, role = Role.Button, onClick = open),
        Alignment.Center,
    ) {
        AsyncImage(picture(address, 800, 800), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        // White on any picture, so the shade is the same in the light theme.
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.5f)))
        Text(name, Modifier.padding(12.dp), color = Color.White, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
fun GenrePage(state: AppState, genre: Opened.Genre) = Column(Modifier.fillMaxSize()) {
    var kind by rememberSaveable { mutableStateOf(genre.kind) }
    val picture = state.genrePictures[genre.name]
    LaunchedEffect(picture) { picture?.let { state.artwork = it } }
    PageHeading(genre.name)
    if (genre.rank == null) KindChips(kind) { kind = it }
    MediaGrid(state.titlesOf(genre.copy(kind = kind)), "genre ${genre.name}", state::open)
}
