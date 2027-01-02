package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.currContext
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Local screen lock. The verifier stays outside settings backups and the download library. */
internal class DesktopLock(private val file: File = File(checkNotNull(currContext()).filesDir, "desktop-lock")) {
    val enabled get() = file.exists()
    private fun derive(value: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(value.toCharArray(), salt, 600000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded }
        finally { spec.clearPassword() }
    }

    fun matches(value: String): Boolean = runCatching {
        val bytes = Base64.getDecoder().decode(file.readText())
        bytes.size == 48 && MessageDigest.isEqual(bytes.copyOfRange(16, 48), derive(value, bytes.copyOf(16)))
    }.getOrDefault(false)

    fun set(value: String) {
        require(value.trim().length >= 4)
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Files.writeString(file.toPath(), Base64.getEncoder().encodeToString(salt + derive(value, salt)),
            java.nio.file.StandardOpenOption.CREATE_NEW)
    }

    fun remove(value: String): Boolean = matches(value) && file.delete()
}

@Composable
internal fun LockForm(lock: DesktopLock, startup: Boolean, done: () -> Unit) {
    var value by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val setup = !startup && !lock.enabled
    val enabled = !busy && if (setup) value.trim().length >= 4 && value == repeat else value.isNotEmpty()
    fun submit() {
        if (!enabled) return
        busy = true
        val entered = value
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    when {
                        startup -> lock.matches(entered)
                        setup -> { lock.set(entered); true }
                        else -> lock.remove(entered)
                    }
                }.getOrDefault(false)
            }
            if (ok) done() else {
                value = ""
                error = true
                delay(1200)
                busy = false
            }
        }
    }
    Column(Modifier.widthIn(max = 360.dp).fillMaxWidth(), Arrangement.spacedBy(14.dp)) {
        SheetTitle(text(R.string.app_lock), text(if (setup) R.string.desktop_app_lock_info else R.string.desktop_app_lock_enter_password))
        SmallField(value, text(R.string.desktop_app_lock_field), Modifier.fillMaxWidth(), Icons.Lock, hidden = true, enter = ::submit) { value = it }
        if (setup) SmallField(repeat, text(R.string.desktop_confirm_lock), Modifier.fillMaxWidth(), Icons.Lock, hidden = true, enter = ::submit) { repeat = it }
        if (error) Text(text(R.string.desktop_lock_failed), color = MaterialTheme.colorScheme.error)
        Row(Modifier.fillMaxWidth(), Arrangement.End) {
            Capsule(text(when { startup -> R.string.desktop_app_lock_unlock; setup -> R.string.save; else -> R.string.remove }),
                enabled, if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                if (enabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, onClick = ::submit)
        }
    }
}
