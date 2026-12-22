package ani.dantotsu.media.anime.selector

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerListTest {

    private fun stream(
        i: Int,
        header: String,
        res: Int?,
        transport: String? = "HLS",
        provider: String = "pahe",
        audio: AudioKind? = AudioKindDetector.detect(header),
        preferred: Boolean = false,
    ) = PickerRow(
        ref = RowRef(i, 0),
        provider = provider,
        presentation = SourcePresentationKind.STREAM,
        header = header,
        resolution = res,
        transport = transport,
        audioKind = audio,
        preferred = preferred,
    )

    private fun release(
        i: Int,
        group: String,
        audio: AudioKind? = null,
        exact: Boolean = false,
        family: Boolean = false,
        preferred: Boolean = false,
    ) = PickerRow(
        ref = RowRef(i, 0),
        provider = "relayaddon",
        presentation = SourcePresentationKind.RELEASE,
        header = group,
        resolution = 1080,
        transport = "Torrent",
        audioKind = audio,
        preferred = preferred,
        rememberedExact = exact,
        rememberedFamily = family,
    )

    // ---- Stream grouping (SiteBeeee case) ----------------------------------

    @Test
    fun sixSiteBeeeeRowsBecomeOneCardWithThreeQualitiesAndMp4Alternates() {
        val rows = listOf(
            stream(0, "GRPB (Sub/English)", 360),
            stream(1, "GRPB (Sub/English)", 720),
            stream(2, "GRPB (Sub/English)", 1080),
            stream(3, "GRPB (Sub/English)", 360, transport = "MP4"),
            stream(4, "GRPB (Sub/English)", 720, transport = "MP4"),
            stream(5, "GRPB (Sub/English)", 1080, transport = "MP4"),
        )
        val list = PickerListBuilder.build(rows)
        assertEquals(1, list.entries.size)
        val g = list.entries[0] as PickerEntry.StreamGroup
        assertEquals("GRPB", g.name)
        assertEquals("Sub · English", g.audioTag)
        assertEquals(listOf("1080p", "720p", "360p"), g.primary.map { it.label })
        assertEquals(listOf(RowRef(2, 0), RowRef(1, 0), RowRef(0, 0)), g.primary.map { it.ref })
        assertEquals(listOf("1080p", "720p", "360p"), g.alternates.map { it.label })
        assertEquals("MP4", g.alternateLabel)
    }

    @Test
    fun resolutionInsideTheHeaderStillMerges() {
        val rows = listOf(
            stream(0, "Hoska · GRPB 720p (61MB)", 720),
            stream(1, "Hoska · GRPB 1080p (138MB)", 1080),
        )
        val g = PickerListBuilder.group(rows).single() as PickerEntry.StreamGroup
        assertEquals("Hoska · GRPB", g.name)
        assertEquals(listOf("1080p", "720p"), g.primary.map { it.label })
        assertTrue(g.alternates.isEmpty())
    }

    @Test
    fun subAndDubStayInSeparateCards() {
        val rows = listOf(
            stream(0, "GRPB (Sub/English)", 1080),
            stream(1, "GRPB (Dub/English)", 1080),
        )
        val entries = PickerListBuilder.group(rows)
        assertEquals(2, entries.size)
        assertEquals(AudioKind.SUB, entries[0].audioKind)
        assertEquals(AudioKind.DUB, entries[1].audioKind)
    }

    // Phone data 2026-10-31: SiteBeeee names its servers by audio language.
    @Test
    fun grpbLanguageParenSplitsSubFromEnglishDub() {
        val rows = listOf(
            stream(0, "GRPB (English) - 1080p BD (HLS)", 1080),
            stream(1, "GRPB (Sub) - 1080p BD (HLS)", 1080),
            stream(2, "GRPB (English) - 720p BD (HLS)", 720),
            stream(3, "GRPB (Sub) - 720p BD (HLS)", 720),
        )
        val entries = PickerListBuilder.group(rows).map { it as PickerEntry.StreamGroup }
        assertEquals(2, entries.size)
        assertEquals(AudioKind.SUB, entries[0].audioKind)
        assertEquals("Sub", entries[0].audioTag)
        assertEquals(AudioKind.DUB, entries[1].audioKind)
        assertEquals("Dub · English", entries[1].audioTag)
        assertEquals(entries[0].name, entries[1].name)
        assertFalse(entries[0].name.contains("Sub", ignoreCase = true))
        assertFalse(entries[1].name.contains("English", ignoreCase = true))
        assertEquals(listOf(1080, 720), entries[0].primary.map { it.resolution })
        assertEquals(listOf(1080, 720), entries[1].primary.map { it.resolution })
    }

    @Test
    fun streamCardOrderDoesNotDependOnServerOrder() {
        val a = listOf(
            stream(0, "GRPB (English) - 1080p BD (HLS)", 1080),
            stream(1, "GRPB (Sub) - 360p BD (HLS)", 360),
            stream(2, "GRPB (Sub) - 1080p BD (HLS)", 1080),
            stream(3, "GRPB (English) - 360p BD (HLS)", 360),
        )
        val b = listOf(a[2], a[3], a[1], a[0])
        fun shape(rows: List<PickerRow>) = PickerListBuilder.group(rows)
            .map { it as PickerEntry.StreamGroup }
            .map { g -> g.audioKind to g.primary.map { it.ref } }
        assertEquals(shape(a), shape(b))
        assertEquals(AudioKind.SUB, shape(a).first().first)
    }

    @Test
    fun languageParenDetection() {
        assertEquals(AudioKind.DUB, AudioKindDetector.detect("GRPB (English) - 1080p BD (HLS)"))
        assertEquals(AudioKind.SUB, AudioKindDetector.detect("GRPB (Sub) - 1080p BD (HLS)"))
        assertEquals(AudioKind.SUB, AudioKindDetector.detect("Hoska (Japanese) 720p"))
        // English subtitles on a sub release stay Sub.
        assertEquals(AudioKind.SUB, AudioKindDetector.detect("GRPB (Sub/English)"))
        assertNull(AudioKindDetector.detect("English Title 1080p"))
    }

    @Test
    fun differentProvidersNeverMerge() {
        val rows = listOf(
            stream(0, "Hostone", 1080, provider = "a"),
            stream(1, "Hostone", 720, provider = "b"),
        )
        assertEquals(2, PickerListBuilder.group(rows).size)
    }

    @Test
    fun unknownResolutionsAreKeptAsSeparateButtonsLast() {
        val rows = listOf(
            stream(0, "Server A", null, transport = "HLS"),
            stream(1, "Server A", 720),
            stream(2, "Server A", null, transport = "MP4"),
        )
        val g = PickerListBuilder.group(rows).single() as PickerEntry.StreamGroup
        assertEquals(listOf("720p", "HLS", "MP4"), g.primary.map { it.label })
        assertTrue(g.alternates.isEmpty())
    }

    @Test
    fun torrentRowsAreNeverMergedAndKeepTheirOrder() {
        val rows = listOf(release(0, "GRPEM"), release(1, "GRPEM"), release(2, "Grpjd"))
        val entries = PickerListBuilder.build(rows).entries
        assertEquals(listOf(RowRef(0, 0), RowRef(1, 0), RowRef(2, 0)), entries.flatMap { it.refs })
    }

    // ---- Best match ----------------------------------------------------------

    @Test
    fun rememberedExactWinsAndMovesToTop() {
        val rows = listOf(release(0, "Grpjd"), release(1, "GRPEM", exact = true, family = true))
        val list = PickerListBuilder.build(rows)
        assertEquals(BestPick(RowRef(1, 0), BestReason.REMEMBERED), list.best)
        assertEquals(0, list.bestIndex)
        assertEquals(RowRef(1, 0), list.entries[0].refs.single())
    }

    @Test
    fun singleFamilyMatchIsSameGroup() {
        val rows = listOf(release(0, "Grpjd"), release(1, "GRPEM", family = true))
        assertEquals(BestReason.SAME_GROUP, PickerListBuilder.build(rows).best?.reason)
    }

    @Test
    fun twoEqualFamilyMatchesGiveNoBestButBothGoToTop() {
        val rows = listOf(
            release(0, "Grpjd"),
            release(1, "GRPEM", family = true),
            release(2, "SubsPlume"),
            release(3, "GRPEM", family = true),
        )
        val list = PickerListBuilder.build(rows)
        assertNull(list.best)
        assertEquals(listOf(RowRef(1, 0), RowRef(3, 0), RowRef(0, 0), RowRef(2, 0)), list.entries.flatMap { it.refs })
    }

    @Test
    fun extensionPreferredIsTheLastFallback() {
        val rows = listOf(release(0, "Grpjd"), release(1, "GRPEM", preferred = true))
        assertEquals(BestReason.EXTENSION_PREFERRED, PickerListBuilder.build(rows).best?.reason)
    }

    @Test
    fun twoPreferredRowsGiveNoBest() {
        val rows = listOf(release(0, "A", preferred = true), release(1, "B", preferred = true))
        assertNull(PickerListBuilder.build(rows).best)
    }

    @Test
    fun aSingleRowNeverGetsABestMatchMark() {
        assertNull(PickerListBuilder.build(listOf(release(0, "GRPEM", exact = true))).best)
    }

    @Test
    fun bestInsideAStreamGroupMarksTheGroup() {
        val rows = listOf(
            stream(0, "Other", 1080),
            stream(1, "GRPB (Sub/English)", 720),
            stream(2, "GRPB (Sub/English)", 1080, preferred = true),
        )
        val list = PickerListBuilder.build(rows)
        assertEquals(0, list.bestIndex)
        assertEquals("GRPB", (list.entries[0] as PickerEntry.StreamGroup).name)
    }

    @Test
    fun rememberedFamilyMissingWhenNoRowMatches() {
        val rows = listOf(release(0, "Grpjd"), release(1, "SubsPlume"))
        assertTrue(PickerListBuilder.build(rows, hasRememberedFamily = true).rememberedFamilyMissing)
        assertFalse(PickerListBuilder.build(rows, hasRememberedFamily = false).rememberedFamilyMissing)
        val withMatch = rows + release(2, "GRPEM", family = true)
        assertFalse(PickerListBuilder.build(withMatch, hasRememberedFamily = true).rememberedFamilyMissing)
    }

    // ---- Audio filter --------------------------------------------------------

    @Test
    fun audioDetection() {
        assertEquals(AudioKind.SUB, AudioKindDetector.detect("GRPB (Sub/English)"))
        assertEquals(AudioKind.DUB, AudioKindDetector.detect("[DUBBED] AnimeGG:720p"))
        assertEquals(AudioKind.DUAL, AudioKindDetector.detect("[GRPEM] Frieren [Dual Audio]"))
        assertEquals(AudioKind.DUAL, AudioKindDetector.detect("Multi-Audio Multi-Subs"))
        assertNull(AudioKindDetector.detect("SubsPlume Frieren 1080p"))
    }

    @Test
    fun filterShowsOnlyWithTwoKindsAndUnknownStaysUnderAll() {
        val entries = PickerListBuilder.group(
            listOf(
                release(0, "A", audio = AudioKind.SUB),
                release(1, "B", audio = AudioKind.DUAL),
                release(2, "C", audio = null),
            ),
        )
        assertTrue(AudioKindFilter.shouldShow(entries))
        assertEquals(listOf(AudioKind.SUB, AudioKind.DUAL), AudioKindFilter.kinds(entries))
        assertEquals(3, AudioKindFilter.count(entries, null))
        assertEquals(1, AudioKindFilter.count(entries, AudioKind.SUB))
        assertFalse(AudioKindFilter.shouldShow(entries.take(1)))
    }

    // ---- Small helpers -------------------------------------------------------

    @Test
    fun seederHealth() {
        assertEquals("1 seed", SeederHealth.label(1))
        assertEquals("6 seeds", SeederHealth.label(6))
        assertEquals("313 seeds", SeederHealth.label(313))
        assertEquals("10 seeds", SeederHealth.label(10))
        assertEquals(1234, SeederHealth.parse("1,234 seeders"))
        assertNull(SeederHealth.parse(null))
    }

    @Test
    fun tagLineBudget() {
        val plus = { n: Int -> if (n < 10) 20 else 28 }
        assertEquals(3, TagLineBudget.fit(listOf(30, 40, 50), 4, 200, plus))
        // 30+4+40 = 74, +4 +20 = 98 <= 100; 3 tags need 128
        assertEquals(2, TagLineBudget.fit(listOf(30, 40, 50), 4, 100, plus))
        assertEquals(1, TagLineBudget.fit(listOf(90, 40), 4, 60, plus))
        assertEquals(0, TagLineBudget.fit(emptyList(), 4, 60, plus))
    }

    @Test
    fun resolutionPrefersExtensionData() {
        assertEquals(720, ResolutionLabel.resolve(720, "GRPB 1080p"))
        assertEquals(1080, ResolutionLabel.resolve(null, "GRPB 1080p"))
        assertEquals(2160, ResolutionLabel.resolve(0, "Grpbanyama 4K HEVC"))
        assertNull(ResolutionLabel.resolve(null, "GRPB"))
        assertEquals("4K", ResolutionLabel.label(2160))
        assertEquals("1080p", ResolutionLabel.label(1080))
    }

    @Test
    fun transportLabel() {
        assertEquals("Torrent", TransportLabel.of("magnet:?xt=urn:btih:abc", null))
        assertEquals("Torrent", TransportLabel.of("https://x/y.torrent?pk=1", "CONTAINER"))
        assertEquals("HLS", TransportLabel.of("https://x/master.m3u8", "M3U8"))
        assertEquals("MP4", TransportLabel.of("https://x/v.mp4", "CONTAINER"))
        assertNull(TransportLabel.of("https://x", null))
    }

    @Test
    fun compactDetailsShowTheBatchFileButNeverTheLink() {
        val text = "[SubsPlume] Sousou no Frieren S2 (01-10) (1080p) [Batch]\n" +
            "Sousou no Frieren S2/[SubsPlume] Sousou no Frieren - 29 (1080p).mkv\n" +
            "👤 241 💾 13.7 GB ⚙️ IdxOne"
        val file = CompactDetails.fileLine(text)
        assertEquals("Sousou no Frieren S2/[SubsPlume] Sousou no Frieren - 29 (1080p).mkv", file)
        val lines = CompactDetails.lines("SubsPlume", "IdxOne", file, "[SubsPlume] Sousou no Frieren S2 (01-10) (1080p) [Batch]", "Torrent")
        assertEquals(
            listOf("Release group", "Tracker", "Type", "Plays file", "Release name"),
            lines.map { it.first },
        )
        assertEquals("[SubsPlume] Sousou no Frieren - 29 (1080p).mkv", lines[3].second)
        assertTrue(lines.none { it.second.contains("magnet") || it.second.contains("http") })
        assertNull(CompactDetails.fileLine("Single line only"))
    }

    // ---- Parser regression from the phone (Frieren S2 E1, 2026-10-31) --------

    private val grpiori =
        "4k Frieren: U kresu drogi / Sousou no Frieren (2026) [Sezon 2][4K][HEVC x265 10bit][FLAC] " +
            "[Grpiori-Raws] [ToAlien]"
    private val grpioriFile =
        "[Grpiori-Raws] Sousou no Frieren S2 - 01 (BD 3840x2160 x265 10bit FLAC).mkv"

    @Test
    fun grpioriGroupIsNotTheTrackerWhenTheFileIsOnItsOwnLine() {
        val text = "$grpiori\n$grpioriFile\n👤 6 💾 2.24 GB ⚙️ ExtTo"
        assertEquals("Grpiori-Raws", SourceRowClassifier.parseRelease(text).releaseGroup)
    }

    @Test
    fun grpioriGroupIsFoundWhenTitleAndFileShareOneLine() {
        val text = "$grpiori $grpioriFile\n👤 6 💾 2.24 GB ⚙️ ExtTo"
        assertEquals("Grpiori-Raws", SourceRowClassifier.parseRelease(text).releaseGroup)
    }

    // ---- quality highlight: only the remembered row is filled ----

    private fun filled(list: PickerList): List<RowRef> =
        list.entries.flatMap { it.refs }.filter { list.isRememberedQuality(it) }

    @Test
    fun highestQualityIsNotFilledWithoutMemory() {
        val list = PickerListBuilder.build(listOf(stream(0, "GRPB", 1080), stream(1, "GRPB", 720)))
        assertTrue(filled(list).isEmpty())
    }

    @Test
    fun rememberedLowerQualityIsTheOnlyFilledButton() {
        val rows = listOf(stream(0, "GRPB", 1080), stream(1, "GRPB", 720).copy(rememberedExact = true))
        assertEquals(listOf(RowRef(1, 0)), filled(PickerListBuilder.build(rows)))
    }

    @Test
    fun rememberedFamilyRowIsFilled() {
        val rows = listOf(stream(0, "GRPB", 1080), stream(1, "GRPB", 720).copy(rememberedFamily = true))
        assertEquals(listOf(RowRef(1, 0)), filled(PickerListBuilder.build(rows)))
    }

    @Test
    fun exactBeatsFamilyForTheFilledButton() {
        val rows = listOf(
            stream(0, "GRPB", 1080).copy(rememberedFamily = true),
            stream(1, "GRPB", 720).copy(rememberedExact = true),
        )
        assertEquals(listOf(RowRef(1, 0)), filled(PickerListBuilder.build(rows)))
    }

    @Test
    fun tiesAndExtensionPreferredFillNothing() {
        val tie = listOf(
            stream(0, "GRPB", 1080).copy(rememberedFamily = true),
            stream(1, "GRPB", 720).copy(rememberedFamily = true),
        )
        assertTrue(filled(PickerListBuilder.build(tie)).isEmpty())
        val preferred = listOf(stream(0, "GRPB", 1080), stream(1, "GRPB", 720, preferred = true))
        assertTrue(filled(PickerListBuilder.build(preferred)).isEmpty())
    }

    private fun variant(i: Int, label: String, res: Int?, transport: String?) =
        QualityVariant(RowRef(i, 0), label, res, transport)

    private fun group(primary: List<QualityVariant>, alternates: List<QualityVariant> = emptyList()) =
        PickerEntry.StreamGroup("GRPB", null, null, primary, alternates, null)

    @Test
    fun streamCardPlaysDefaultAndListsTheRestUnderAlso() {
        val g = group(listOf(variant(0, "1080p", 1080, "HLS"), variant(1, "720p", 720, "HLS"), variant(2, "360p", 360, "HLS")))
        val main = StreamCardQualities.main(g, RowRef(1, 0))!!
        assertEquals("720p", main.label)
        assertEquals(listOf("1080p", "360p"), StreamCardQualities.others(g, main).map { it.second })
        assertEquals("1080p", StreamCardQualities.main(g, null)!!.label)
        assertEquals("1080p", StreamCardQualities.main(g, RowRef(9, 0))!!.label)
    }

    @Test
    fun streamCardNamesTransportOnlyForSharedQualities() {
        val g = group(
            listOf(variant(0, "1080p", 1080, "HLS"), variant(1, "720p", 720, "HLS")),
            listOf(variant(2, "1080p", 1080, "MP4")),
        )
        val main = StreamCardQualities.main(g, null)
        assertEquals(listOf("1080p · MP4", "720p"), StreamCardQualities.others(g, main).map { it.second })
        // remembered MP4 link: the HLS one moves to "Also"
        val mp4 = StreamCardQualities.main(g, RowRef(2, 0))
        assertEquals(listOf("1080p · HLS", "720p"), StreamCardQualities.others(g, mp4).map { it.second })
    }

    // ---- Releases nobody seeds ----------------------------------------------

    @Test
    fun releasesNobodySeedsGoLastUnlessTheyAreInstantOrRemembered() {
        fun row(i: Int, seeders: Int?, instant: Boolean = false, exact: Boolean = false) =
            release(i, "G$i", exact = exact).copy(facets = RowFacets(seeders = seeders, instant = instant))
        fun order(vararg rows: PickerRow) = PickerListBuilder.build(rows.toList()).entries.map { it.refs.first().extractor }

        assertEquals(listOf(0, 2, 3, 4, 1), order(row(0, 426), row(1, 0), row(2, 16), row(3, null), row(4, 0, instant = true)))
        assertEquals(listOf(1, 0, 2), order(row(0, 5), row(1, 0, exact = true), row(2, 3)))
    }
}
