package ani.dantotsu.torrent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatchEpisodeTest {
    private fun files(vararg paths: String) =
        paths.mapIndexed { i, p -> ManualTorrentFileEntry(i, p, if ("Movie" in p) 3_000L else 500L) }

    /** The shape of a real batch: a movie, a spin-off, specials and every season in one torrent. */
    private val everything = files(
        "Big Show Movies/[Group] Big Show Movie  04 - Chronicle.mkv",
        "Big Show Junior High/[Group] Big Show Junior High - 01.mkv",
        "Big Show OAD/[Group] Big Show OAD - 01.mkv",
        "Big Show Season 1/[Group] Big Show - 01.mkv",
        "Big Show Season 1/[Group] Big Show - 10.mkv",
        "Big Show Season 1/Extras/[Group] Creditless Opening 1.mkv",
        "Big Show Season 2/[Group] Big Show S2 - 01.mkv",
        "Big Show Season 2/[Group] Big Show S2 - 01.ass",
    )

    private fun pick(files: List<ManualTorrentFileEntry>, ep: String, vararg titles: String) =
        BatchEpisode.find(files, ep, titles.toList())?.path

    @Test
    fun `episode 1 is the show's first episode, not the biggest file`() {
        assertEquals(everything[3].path, pick(everything, "1", "Big Show"))
        assertEquals(everything[4].path, pick(everything, "10", "Big Show"))
    }

    @Test
    fun `season, spin-off and special follow the show's own title`() {
        assertEquals(everything[6].path, pick(everything, "1", "Big Show Season 2"))
        assertEquals(everything[6].path, pick(everything, "1", "Big Show 2nd Season"))
        assertEquals(everything[1].path, pick(everything, "1", "Big Show: Junior High"))
        assertEquals(everything[2].path, pick(everything, "1", "Big Show OAD"))
    }

    @Test
    fun `common ways to write an episode are read`() {
        for (name in listOf(
            "Show.S01E05.1080p.WEB-DL.AAC2.0.H.264.mkv", "[Group] Show - 05 (1080p) [ABCD1234].mkv",
            "[Group] Show - 05v2 [1080p].mkv", "Show Episode 5.mp4", "Show 05.mkv", "Show_-_05_[720p].mkv",
        )) assertEquals(name, name, pick(files("Show - 04.mkv", name), "5", "Show"))
    }

    @Test
    fun `no name with that number keeps the largest file`() {
        assertNull(pick(everything, "77", "Big Show"))
        assertNull(pick(everything, "7.5", "Big Show"))
        assertEquals(0, pickDefaultManualFile(everything, "77", listOf("Big Show"))!!.index)
    }

    @Test
    fun `files are listed in reading order`() {
        val names = BatchEpisode.ordered(files("b/Show - 10.mkv", "b/Show - 2.mkv", "a/Show - 1.mkv")).map { it.path }
        assertEquals(listOf("a/Show - 1.mkv", "b/Show - 2.mkv", "b/Show - 10.mkv"), names)
    }

    @Test
    fun `a batch named after its extras still has its episodes`() {
        val batch = files("Big Show + OVA + Movie [BD]/Big Show - 01.mkv", "Big Show + OVA + Movie [BD]/OVA/Big Show OVA - 01.mkv")
        assertEquals(batch[0].path, pick(batch, "1", "Big Show"))
    }

    @Test
    fun `a codec is no episode number`() {
        val batch = files("Show/Show 05 H-264.mkv", "Show/Show 06 H-264.mkv")
        assertNull(pick(batch, "264", "Show"))
        assertEquals(batch[1].path, pick(batch, "6", "Show"))
    }

    @Test
    fun `only videos are offered, or everything when there is none`() {
        val movie = files("Film/Film.en.srt", "Film/Film.mp4", "Film/poster.jpg")
        assertEquals(listOf(movie[1]), BatchEpisode.playable(movie))
        assertEquals(listOf(movie[0]), BatchEpisode.playable(listOf(movie[0])))
    }
}
