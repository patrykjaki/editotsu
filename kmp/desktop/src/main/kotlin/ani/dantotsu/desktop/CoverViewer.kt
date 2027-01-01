package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ani.dantotsu.R
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.snackString
import coil3.Image
import coil3.request.CachePolicy
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.size.Size
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun CoverLightbox(url: String, title: String, close: () -> Unit) {
    Dialog(close, DialogProperties(dismissOnBackPress = true, usePlatformDefaultWidth = false, scrimColor = Color.Transparent)) {
        CoverViewer(url, title, close)
    }
}

internal fun coverFileName(title: String) =
    title.replace(Regex("""[/\\:*?"<>|\p{Cntrl}]"""), " ").trim(' ', '.').take(100).ifBlank { "Cover" } + ".png"

internal fun coverPng(bitmap: org.jetbrains.skia.Bitmap): ByteArray = org.jetbrains.skia.Image.makeFromBitmap(bitmap).use {
    checkNotNull(it.encodeToData()).use { data -> data.bytes }
}

@Composable
internal fun CoverViewer(url: String, title: String, close: () -> Unit) {
    val context = LocalPlatformContext.current
    val scope = rememberCoroutineScope()
    var attempt by remember(url) { mutableIntStateOf(0) }
    var image by remember(url, attempt) { mutableStateOf<Image?>(null) }
    var failed by remember(url, attempt) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val request = remember(url, context, attempt) {
        ImageRequest.Builder(context).data(url).size(Size.ORIGINAL).apply {
            if (attempt > 0) {
                memoryCachePolicy(CachePolicy.WRITE_ONLY)
                diskCachePolicy(CachePolicy.WRITE_ONLY)
            }
        }.build()
    }
    Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.86f)).clickable(onClick = close).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            key(attempt) {
                AsyncImage(request, title, Modifier.fillMaxSize(), contentScale = ContentScale.Fit,
                    onSuccess = { image = it.result.image }, onError = { failed = true })
            }
            if (failed) Text(text(R.string.loading_image_failed), color = Color.White)
            else if (image == null) Working()
        }
        Row(Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, controlShape).padding(6.dp),
            Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            if (saving) Working(32.dp)
            else image?.let { loaded ->
                Round(Icons.Download, text(R.string.save)) {
                    scope.launch {
                        saving = true
                        try {
                            val file = windowSystem.saveFile(coverFileName(title)) ?: return@launch
                            withContext(Dispatchers.IO) { file.writeBytes(coverPng(loaded.toBitmap())) }
                            snackString(text(R.string.saved_to_path, file.path))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            snackString(text(R.string.error))
                        } finally {
                            saving = false
                        }
                    }
                }
            }
            Round(Icons.Refresh, text(if (failed) R.string.retry else R.string.reload)) { attempt++ }
            Round(Icons.Link, text(R.string.repo_copy_link)) {
                windowSystem.copy(url)
                snackString(text(R.string.copied_to_clipboard))
            }
            if (url.startsWith("https://")) Round(Icons.Browser, text(R.string.open_in_browser)) { openLinkInBrowser(url) }
            Round(Icons.Close, text(R.string.close), true, close)
        }
    }
}
