package ani.dantotsu.util

import ani.dantotsu.R

enum class MarkdownFormat(
    val syntax: String,
    val selectionOffset: Int,
    val viewId: Int,
    val label: Int = 0,
    val icon: Int = 0,
) {
    BOLD("****", 2, R.id.formatBold, R.string.composer_format_bold, R.drawable.format_bold_24),
    ITALIC("**", 1, R.id.formatItalic, R.string.composer_format_italic, R.drawable.format_italic_24),
    STRIKETHROUGH("~~~~", 2, R.id.formatStrikethrough, R.string.composer_format_strikethrough, R.drawable.format_strikethrough_24),
    SPOILER("~!!~", 2, R.id.formatSpoiler, R.string.composer_format_spoiler, R.drawable.format_spoiler_24),
    LINK("[Placeholder](%s)", 0, R.id.formatLink, R.string.composer_format_link, R.drawable.format_link_24),
    IMAGE("img(%s)", 0, R.id.formatImage, R.string.composer_format_image, R.drawable.format_image_24),
    YOUTUBE("youtube(%s)", 0, R.id.formatYoutube, R.string.composer_format_video_embed, R.drawable.format_youtube_24),
    VIDEO("webm(%s)", 0, R.id.formatVideo, R.string.composer_format_video, R.drawable.format_video_24),
    ORDERED_LIST("1. ", 3, R.id.formatListOrdered, R.string.composer_format_ordered_list, R.drawable.format_list_numbered_24),
    UNORDERED_LIST("- ", 2, R.id.formatListUnordered, R.string.composer_format_unordered_list, R.drawable.format_list_bulleted_24),
    HEADING("# ", 2, R.id.formatTitle, R.string.composer_format_heading, R.drawable.format_title_24),
    CENTERED("~~~~~~", 3, R.id.formatCenter, R.string.composer_format_center, R.drawable.format_align_center_24),
    QUOTE("> ", 2, R.id.formatQuote, R.string.composer_format_quote, R.drawable.format_quote_24),
    CODE("``", 1, R.id.formatCode, R.string.composer_format_code, R.drawable.format_code_24),
    UNDERLINE("<u></u>", 4, 0);

    fun wrap(selected: String): String = when (this) {
        UNORDERED_LIST -> selected.split("\n").joinToString("\n") { "- $it" }
        ORDERED_LIST -> selected.split("\n").mapIndexed { index, line -> "${index + 1}. $line" }.joinToString("\n")
        else -> if (syntax.contains("%s")) syntax.replace("%s", selected)
            else syntax.take(selectionOffset) + selected + syntax.drop(selectionOffset)
    }
}
