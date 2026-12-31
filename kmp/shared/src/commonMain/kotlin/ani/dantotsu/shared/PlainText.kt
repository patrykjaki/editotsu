package ani.dantotsu.shared

private val breaks = Regex("(?i)<br\\s*/?>\\s*")
private val tags = Regex("<[^>]*>")
private val gaps = Regex("\n{3,}")

/** AniList's descriptions carry a little HTML; this leaves the text. */
fun plainText(description: String): String = description
    .replace(breaks, "\n").replace(tags, "")
    .replace("&quot;", "\"").replace("&#039;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
    .replace(gaps, "\n\n").trim()
