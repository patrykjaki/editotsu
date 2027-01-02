package ani.dantotsu.linux

import ani.dantotsu.desktop.SecretStore
import ani.dantotsu.util.Logger
import org.gnome.glib.GError
import org.gnome.glib.GLib
import org.gnome.secret.Schema
import org.gnome.secret.SchemaAttributeType
import org.gnome.secret.SchemaFlags
import org.gnome.secret.Secret

/**
 * The system's keyring, as GNOME and KDE have one: it keeps the login encrypted and opens together with the person's session. Each login
 * is named after the folder with the settings it belongs to. In a Flatpak it is a file of the app, encrypted with a key from the system.
 */
object Keyring : SecretStore {
    private val schema by lazy { Schema(APP_ID, SchemaFlags.NONE, KEY, SchemaAttributeType.STRING, FOLDER, SchemaAttributeType.STRING, null) }
    private val folder by lazy { "${GLib.getUserDataDir()}/Editotsu" }

    override fun get(key: String): String? = ask("read") { Secret.passwordLookupSync(schema, null, it, KEY, key, FOLDER, folder, null) }

    /** False without a keyring, or when the person doesn't open it. */
    override fun set(key: String, value: String) =
        ask("write") { Secret.passwordStoreSync(schema, Secret.COLLECTION_DEFAULT, "Editotsu", value, null, it, KEY, key, FOLDER, folder, null) } == true

    override fun delete(key: String) {
        ask("delete") { Secret.passwordClearSync(schema, null, it, KEY, key, FOLDER, folder, null) }
    }

    private fun <T> ask(what: String, act: (Array<GError?>) -> T?): T? {
        val wrong = arrayOfNulls<GError>(1)
        // A system without libsecret fails here as well.
        return runCatching { act(wrong) }.onFailure { Logger.log("Keyring, $what: ${it.javaClass.simpleName}") }.getOrNull()
            .also { wrong[0]?.let { error -> Logger.log("Keyring, $what: ${error.readMessage()}") } }
    }

    private const val KEY = "key"
    private const val FOLDER = "folder"
}
