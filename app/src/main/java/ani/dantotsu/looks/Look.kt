package ani.dantotsu.looks

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Everything a look can hold, and so the only settings a shared code can ever change. [id] is what is
 * stored and shared: never change or reuse one. Plain Kotlin; the Android side maps these to settings.
 */
enum class LookField(val id: String, internal val kind: Kind) {
    COLOURS("co", Kind.WORD),
    MODE("mo", Kind.PICK),
    BLACK("bl", Kind.FLAG),
    COVER_COLOURS("cc", Kind.FLAG),
    SYSTEM_FONT("sf", Kind.FLAG),
    NAV_BAR("nb", Kind.NAMES),
    TOP_BUTTON("tb", Kind.PICK),
    HIDE_STATUS_BAR("hs", Kind.FLAG),
    HOME_ROWS("hr", Kind.NAMES),
    HOME_BANNER("hb", Kind.PICK),
    PLAY_BUTTON("pb", Kind.FLAG),
    SMALL_TRENDING("st", Kind.FLAG),
    TITLE_LOGOS("tl", Kind.FLAG),
    COVER_SHAPE("cs", Kind.PICK),
    COVER_SIZE("cz", Kind.PICK),
    COVER_TITLES("ct", Kind.FLAG),
    COVER_SCORE("cr", Kind.FLAG),
    COVER_COUNT("cn", Kind.PICK),
    HIDDEN_INFO("hi", Kind.NAMES),
    INFO_ORDER("io", Kind.NAMES),
    MOVING_BANNERS("mb", Kind.FLAG),
    BLUR("bb", Kind.FLAG),
    BLUR_RADIUS("br", Kind.PICK),
    BLUR_SAMPLING("bs", Kind.PICK);

    internal enum class Kind { FLAG, PICK, WORD, NAMES }
}

sealed interface LookValue {
    data class Flag(val on: Boolean) : LookValue
    data class Pick(val index: Int) : LookValue
    /** Colours: the name of a theme, [MATERIAL_YOU], or an own colour as #RRGGBB. */
    data class Word(val text: String) : LookValue
    data class Names(val ids: List<String>) : LookValue

    companion object {
        const val MATERIAL_YOU = "YOU"
        val OWN_COLOUR = Regex("#[0-9A-F]{6}")
    }
}

/** A named set of look settings. One that isn't in [values] is left as it is when the look is applied. */
data class Look(val name: String, val values: Map<LookField, LookValue>) {

    /** What applying it would change from [current]. */
    fun changes(current: Map<LookField, LookValue>): Map<LookField, LookValue> =
        values.filter { (field, value) -> current[field] != value }

    /** Without what only means something on this phone. */
    fun toShare(rules: LookRules) = copy(values = values.filter { (field, value) -> rules.staysHere[field] != value })
}

/** What this version of the app can show; a value outside of it is ignored. */
class LookRules(
    val themes: Set<String>,
    val picks: Map<LookField, IntRange>,
    /** Turns the ids that came in into a list the app can use, or null when there is nothing in it. */
    val names: Map<LookField, (List<String>) -> List<String>?>,
    /** Values that only work on the phone they were set on, never part of a shared code. */
    val staysHere: Map<LookField, LookValue> = emptyMap(),
)

/** A look as versioned JSON, for saving; [LookCode] wraps the same JSON for sharing. */
object LookJson {
    const val MAX_NAME = 30
    const val MAX_SAVED = 20
    private const val VERSION = 1
    private const val NAME = "n"
    private const val MAX_IDS = 100

    fun write(look: Look): JsonObject = buildJsonObject {
        put(NAME, JsonPrimitive(look.name))
        look.values.forEach { (field, value) ->
            put(field.id, when (value) {
                is LookValue.Flag -> JsonPrimitive(if (value.on) 1 else 0)
                is LookValue.Pick -> JsonPrimitive(value.index)
                is LookValue.Word -> JsonPrimitive(value.text)
                is LookValue.Names -> JsonArray(value.ids.map(::JsonPrimitive))
            })
        }
    }

    /** Fields from a newer version and values that make no sense are left out. */
    fun read(json: JsonObject, rules: LookRules): Look {
        val values = LookField.entries.mapNotNull { field ->
            json[field.id]?.let { value(field, it, rules) }?.let { field to it }
        }.toMap()
        // pure black belongs to the dark mode, the settings switch it off in the light one too
        val light = values[LookField.MODE] == LookValue.Pick(LIGHT_MODE) && LookField.BLACK in values
        return Look(
            cleanName((json[NAME] as? JsonPrimitive)?.contentOrNull.orEmpty()),
            if (light) values + (LookField.BLACK to LookValue.Flag(false)) else values,
        )
    }

    private fun value(field: LookField, json: JsonElement, rules: LookRules): LookValue? = when (field.kind) {
        LookField.Kind.FLAG -> when (number(json)) {
            0 -> LookValue.Flag(false)
            1 -> LookValue.Flag(true)
            else -> null
        }
        LookField.Kind.PICK -> number(json)?.takeIf { rules.picks[field]?.contains(it) == true }?.let(LookValue::Pick)
        LookField.Kind.WORD -> text(json)
            ?.takeIf { it in rules.themes || it == LookValue.MATERIAL_YOU || LookValue.OWN_COLOUR.matches(it) }
            ?.let(LookValue::Word)
        LookField.Kind.NAMES -> (json as? JsonArray)?.takeIf { it.size <= MAX_IDS }
            ?.let { ids -> ids.mapNotNull(::text).takeIf { it.isNotEmpty() || ids.isEmpty() } }
            ?.let { rules.names[field]?.invoke(it) }?.let(LookValue::Names)
    }

    private fun number(json: JsonElement) = (json as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

    private fun text(json: JsonElement) = (json as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

    fun writeAll(looks: List<Look>): String = buildJsonObject {
        put("v", JsonPrimitive(VERSION))
        put("looks", JsonArray(looks.map(::write)))
    }.toString()

    /** The saved looks; whatever can't be read is left out. */
    fun readAll(text: String, rules: LookRules): List<Look> =
        ((parse(text)?.get("looks") as? JsonArray).orEmpty())
            .mapNotNull { it as? JsonObject }.map { read(it, rules) }
            .filter { it.name.isNotEmpty() && it.values.isNotEmpty() }

    internal fun parse(text: String): JsonObject? = try {
        Json.parseToJsonElement(text) as? JsonObject
    } catch (_: IllegalArgumentException) { // SerializationException is one
        null
    }

    /** One line without control or direction characters, which could make a name pretend to be another text. */
    fun cleanName(name: String): String {
        val line = name.map { if (it.isWhitespace()) ' ' else it }
            .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
            .joinToString("").trim().replace(Regex(" {2,}"), " ")
        val cut = line.take(MAX_NAME)
        return (if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut).trim()
    }

    /** [name], or with a number behind it when one of [taken] has it. */
    fun freeName(name: String, taken: Collection<String>): String {
        fun used(it: String) = taken.any { other -> other.equals(it, ignoreCase = true) }
        if (!used(name)) return name
        return generateSequence(2) { it + 1 }
            .map { number -> cleanName(name.take(MAX_NAME - " $number".length)) + " $number" }
            .first { !used(it) }
    }

    private const val LIGHT_MODE = 1
}
