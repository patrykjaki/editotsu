package ani.dantotsu.looks

import kotlin.io.encoding.Base64

/**
 * A look as a short text to send to someone: EDITOTSU, the version of the format, a dot, and the look's
 * JSON with a checksum in front, in Base64. New fields don't need a new [VERSION], old apps skip them.
 */
object LookCode {
    const val MAX_CODE = 2000
    /** With the message around it; anything longer isn't searched. */
    const val MAX_TEXT = 4000
    private const val VERSION = 1
    private const val CHECK_BYTES = 4
    private val CODE = Regex("EDITOTSU([0-9]{1,4})\\.([A-Za-z0-9_-]+)")
    private val base64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    enum class Problem { NO_CODE, TOO_LONG, DAMAGED, NEWER }

    sealed interface Result {
        data class Found(val look: Look) : Result
        data class Failed(val problem: Problem) : Result
    }

    fun encode(look: Look, rules: LookRules): String = wrap(LookJson.write(look.toShare(rules)).toString())

    internal fun wrap(json: String, version: Int = VERSION): String {
        val body = json.encodeToByteArray()
        return "EDITOTSU$version." + base64.encode(check(body) + body)
    }

    /** Finds the code in [text], which may be the whole message it came in. */
    fun decode(text: String, rules: LookRules): Result {
        if (text.length > MAX_TEXT) return Result.Failed(Problem.TOO_LONG)
        // the last one: the name in front of it is someone else's text
        val match = CODE.findAll(text).lastOrNull() ?: return Result.Failed(Problem.NO_CODE)
        val (version, code) = match.destructured
        if (code.length > MAX_CODE) return Result.Failed(Problem.TOO_LONG)
        if (version.toInt() > VERSION) return Result.Failed(Problem.NEWER)
        if (version.toInt() != VERSION) return Result.Failed(Problem.DAMAGED)
        val json = unwrap(code)?.let(LookJson::parse) ?: return Result.Failed(Problem.DAMAGED)
        val look = LookJson.read(json, rules).toShare(rules)
        // whole, but nothing in it that this version knows
        return if (look.values.isEmpty()) Result.Failed(Problem.NEWER) else Result.Found(look)
    }

    private fun unwrap(code: String): String? {
        val bytes = try {
            base64.decode(code)
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (bytes.size <= CHECK_BYTES) return null
        val body = bytes.copyOfRange(CHECK_BYTES, bytes.size)
        return if (check(body).contentEquals(bytes.copyOf(CHECK_BYTES))) body.decodeToString() else null
    }

    /** FNV-1a. It finds a code that was cut or mistyped; it is no protection, everything in it is checked anyway. */
    private fun check(body: ByteArray): ByteArray {
        var hash = 0x811C9DC5.toInt()
        body.forEach { hash = (hash xor (it.toInt() and 0xFF)) * 0x01000193 }
        return ByteArray(CHECK_BYTES) { (hash ushr (24 - 8 * it)).toByte() }
    }
}
