package ani.dantotsu.media.novel.novelreader

import java.util.UUID

/** Under which names a reader keeps where one was in a book. */
object NovelPlace {
    /** The file that a chapter read online is put into. */
    const val CHAPTER_FILE = "OEBPS/chapter1.html"

    /** What a book made here is called inside. [seed] stays the same for the same chapter. */
    fun identifier(seed: String): String = "urn:uuid:${UUID.nameUUIDFromBytes(seed.toByteArray(Charsets.UTF_8))}"

    /** [identifier] as it can be part of a name. */
    fun name(identifier: String): String = identifier.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    fun key(identifier: String): String = "${name(identifier)}_locator"
}
