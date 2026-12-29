package ani.dantotsu.looks

import ani.dantotsu.looks.LookCode.Problem
import ani.dantotsu.looks.LookValue.Flag
import ani.dantotsu.looks.LookValue.Names
import ani.dantotsu.looks.LookValue.Pick
import ani.dantotsu.looks.LookValue.Word
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LookCodeTest {
    private fun known(vararg ids: String): (List<String>) -> List<String>? = { came ->
        came.filter { it in ids }.distinct().takeIf { it.isNotEmpty() || came.isEmpty() }
    }

    private val rules = LookRules(
        themes = setOf("OCEAN", "SAIKOU"),
        picks = LookField.entries.filter { it.kind == LookField.Kind.PICK }.associateWith { 0..3 },
        names = mapOf(
            LookField.NAV_BAR to known("home", "anime", "search"),
            LookField.HOME_ROWS to known("0", "1", "2"),
            LookField.HIDDEN_INFO to known("tags", "news"),
        ),
        staysHere = mapOf(LookField.HOME_BANNER to Pick(2)),
    )

    private val look = Look(
        "Night train 🚃",
        mapOf(
            LookField.COLOURS to Word("SAIKOU"), LookField.MODE to Pick(2), LookField.BLACK to Flag(true),
            LookField.NAV_BAR to Names(listOf("search", "home")), LookField.HOME_ROWS to Names(listOf("2", "0")),
            LookField.HIDDEN_INFO to Names(emptyList()), LookField.COVER_SHAPE to Pick(0),
        ),
    )

    private fun found(text: String) = (LookCode.decode(text, rules) as LookCode.Result.Found).look
    private fun problem(text: String) = (LookCode.decode(text, rules) as? LookCode.Result.Failed)?.problem

    @Test
    fun `a look comes back as it was sent`() = assertEquals(look, found(LookCode.encode(look, rules)))

    @Test
    fun `the code is found in the message around it`() {
        val code = LookCode.encode(look, rules)
        assertEquals(look, found("EDITOTSU1.abc, a look for Editotsu:\n$code\nenjoy!"))
    }

    /** Written by hand: codes people already sent have to keep working. */
    @Test
    fun `the first format stays readable`() {
        val json = """{"n":"Old","co":"OCEAN","mo":2,"bl":1,"nb":["home","anime"]}"""
        val expected = Look(
            "Old",
            mapOf(
                LookField.COLOURS to Word("OCEAN"), LookField.MODE to Pick(2), LookField.BLACK to Flag(true),
                LookField.NAV_BAR to Names(listOf("home", "anime")),
            ),
        )
        assertEquals(expected, found(LookCode.wrap(json)))
    }

    @Test
    fun `the stored ids stay the same`() = assertEquals(
        listOf(
            "co", "mo", "bl", "cc", "sf", "nb", "tb", "hs", "hr", "hb", "pb", "st", "tl", "cs", "cz", "ct", "cr", "cn",
            "hi", "io", "mb", "bb", "br", "bs",
        ),
        LookField.entries.map { it.id },
    )

    @Test
    fun `what a newer app adds is ignored`() {
        val json = """{"n":"New","mo":1,"co":"NEON","zz":{"a":[1]},"cs":9,"nb":["home","radio"],"AnilistToken":"x"}"""
        assertEquals(
            Look("New", mapOf(LookField.MODE to Pick(1), LookField.NAV_BAR to Names(listOf("home")))),
            found(LookCode.wrap(json)),
        )
    }

    @Test
    fun `values of the wrong kind are ignored`() {
        val json = """{"n":["x"],"mo":"1","bl":true,"cc":2,"co":5,"nb":"home","hr":[0,[1]],"hi":null,"cs":1.5,"cz":-1,"ct":1}"""
        assertEquals(Look("", mapOf(LookField.COVER_TITLES to Flag(true))), found(LookCode.wrap(json)))
    }

    @Test
    fun `only real colours`() {
        fun colour(value: String) = LookCode.decode(LookCode.wrap("""{"co":"$value","mo":0}"""), rules)
            .let { (it as LookCode.Result.Found).look.values[LookField.COLOURS] }
        assertEquals(Word("#12AB9F"), colour("#12AB9F"))
        assertEquals(Word("YOU"), colour("YOU"))
        listOf("#12ab9", "#12AB9F0", "red", "../x", "").forEach { assertEquals(it, null, colour(it)) }
    }

    @Test
    fun `text without a code, cut codes and changed codes are told apart from good ones`() {
        val code = LookCode.encode(look, rules)
        listOf("", "hello", "EDITOTSU", "EDITOTSU1.", "https://example.org/EDITOTSU").forEach {
            assertEquals(it, Problem.NO_CODE, problem(it))
        }
        val start = code.indexOf('.') + 1
        (start + 1 until code.length).forEach { assertEquals("cut at $it", Problem.DAMAGED, problem(code.take(it))) }
        (start until code.length).forEach { at ->
            val other = if (code[at] == 'A') 'B' else 'A'
            assertEquals("changed at $at", Problem.DAMAGED, problem(code.replaceRange(at, at + 1, other.toString())))
        }
    }

    @Test
    fun `whole codes with nonsense inside are damaged`() {
        listOf("", "null", "[]", "5", "{", "{\"mo\":", "[".repeat(900)).forEach {
            assertEquals(it, Problem.DAMAGED, problem(LookCode.wrap(it)))
        }
    }

    @Test
    fun `a newer format says so`() {
        assertEquals(Problem.NEWER, problem(LookCode.wrap("""{"mo":1}""", version = 2)))
        assertEquals(Problem.NEWER, problem(LookCode.wrap("""{"n":"All new","zz":1}""")))
        assertEquals(Problem.DAMAGED, problem(LookCode.wrap("""{"mo":1}""", version = 0)))
    }

    @Test
    fun `long texts are refused before anything reads them`() {
        assertEquals(Problem.TOO_LONG, problem("x".repeat(LookCode.MAX_TEXT + 1)))
        assertEquals(Problem.TOO_LONG, problem(LookCode.wrap("""{"n":"${"x".repeat(1600)}","mo":1}""")))
        val ids = List(101) { "\"home\"" }.joinToString(",")
        assertEquals(Look("", mapOf(LookField.MODE to Pick(1))), found(LookCode.wrap("""{"mo":1,"nb":[$ids]}""")))
    }

    @Test
    fun `a full look fits a message`() {
        val full = Look(
            "🚃".repeat(15),
            LookField.entries.associateWith { field ->
                when (field.kind) {
                    LookField.Kind.FLAG -> Flag(true)
                    LookField.Kind.PICK -> Pick(1)
                    LookField.Kind.WORD -> Word("#FFFFFF")
                    // the rows of Home are numbers
                    LookField.Kind.NAMES -> Names(List(20) { if (field == LookField.HOME_ROWS) "$it" else "a_long_name_$it" })
                }
            },
        )
        val length = LookCode.encode(full, rules).length
        assertTrue("$length", length <= LookCode.MAX_CODE)
    }

    @Test
    fun `your own picture is never shared nor asked for`() {
        val mine = look.copy(values = look.values + (LookField.HOME_BANNER to Pick(2)))
        assertEquals(look, found(LookCode.encode(mine, rules)))
        assertEquals(setOf(LookField.MODE), found(LookCode.wrap("""{"mo":1,"hb":2}""")).values.keys)
        assertEquals(listOf(mine), LookJson.readAll(LookJson.writeAll(listOf(mine)), rules))
    }

    @Test
    fun `a light look has no pure black`() {
        assertEquals(Flag(false), found(LookCode.wrap("""{"mo":1,"bl":1}""")).values[LookField.BLACK])
        assertEquals(Flag(true), found(LookCode.wrap("""{"mo":0,"bl":1}""")).values[LookField.BLACK])
    }

    @Test
    fun `names are one plain line`() {
        assertEquals("a b", LookJson.cleanName("  a \n\t b\u0000 "))
        assertEquals("safe", LookJson.cleanName("\u202Esa\u200Bfe"))
        assertEquals(LookJson.MAX_NAME, LookJson.cleanName("x".repeat(500)).length)
        assertEquals("x".repeat(29), LookJson.cleanName("x".repeat(29) + "🚃"))
    }

    @Test
    fun `a taken name gets a number`() {
        assertEquals("Night", LookJson.freeName("Night", listOf("Day")))
        assertEquals("Night 3", LookJson.freeName("Night", listOf("night", "Night 2")))
        assertEquals("x".repeat(28) + " 2", LookJson.freeName("x".repeat(30), listOf("x".repeat(30))))
    }

    @Test
    fun `saved looks survive, broken ones are dropped`() {
        val two = listOf(look, look.copy(name = "Other"))
        assertEquals(two, LookJson.readAll(LookJson.writeAll(two), rules))
        listOf("", "x", "[]", "{}", """{"looks":5}""").forEach {
            assertEquals(it, emptyList<Look>(), LookJson.readAll(it, rules))
        }
        assertEquals(
            listOf(Look("A", mapOf(LookField.MODE to Pick(1)))),
            LookJson.readAll("""{"v":7,"looks":[3,{"n":"A","mo":1},{"n":"empty"},{"mo":1}]}""", rules),
        )
    }

    @Test
    fun `only what differs is a change`() {
        val current = mapOf(LookField.MODE to Pick(2), LookField.COLOURS to Word("OCEAN"), LookField.BLUR to Flag(true))
        val some = Look("", mapOf(LookField.MODE to Pick(2), LookField.COLOURS to Word("SAIKOU")))
        assertEquals(mapOf(LookField.COLOURS to Word("SAIKOU")), some.changes(current))
    }
}
