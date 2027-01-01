package ani.dantotsu.settings.saving.internal

import ani.dantotsu.settings.data.BackupFile
import java.security.GeneralSecurityException
import java.util.HexFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** The bytes of a backup with a password: older files, and those of the other app, have to open. */
class BackupPasswordTest {
    private val salt = ByteArray(16) { it.toByte() }

    @Test
    fun `a fixed password and salt always give the same bytes`() {
        // Made with openssl: PBKDF2-HMAC-SHA256, 10000 rounds, AES-256-CBC, empty IV, PKCS7.
        val made = PreferenceKeystore.encryptWithPassword(BackupFile.password("secret"), "{\"format\":\"x\"}", salt)
        assertEquals("88ad7d8125f9d78c34cd6bbc09cf32a8", HexFormat.of().formatHex(made))
    }

    @Test
    fun `it opens with the password and with no other`() {
        val file = salt + PreferenceKeystore.encryptWithPassword(BackupFile.password("secret"), "words", salt)
        assertEquals("words", BackupFile.decrypt(file, BackupFile.password("secret")))
        assertThrows(GeneralSecurityException::class.java) { BackupFile.decrypt(file, BackupFile.password("another")) }
    }
}
