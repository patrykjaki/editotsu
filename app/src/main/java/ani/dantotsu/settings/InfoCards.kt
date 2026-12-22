package ani.dantotsu.settings

import android.content.Context
import androidx.annotation.DrawableRes
import ani.dantotsu.R

/** Titled groups of cards that open to their text: the FAQ, the disclaimer and the privacy policy. */
internal object InfoCards {
    data class Card(@param:DrawableRes val icon: Int, val title: String, val body: String)

    data class Group(val title: String, val cards: List<Card>)

    fun faq(context: Context): List<Group> = FaqContent.sections.map { section ->
        Group(
            context.getString(section.title),
            section.questions.map { Card(it.icon, context.getString(it.question), context.getString(it.answer)) },
        )
    }

    fun disclaimer(context: Context): List<Group> = listOf(
        Group(
            context.getString(R.string.disclaimer_desc),
            listOf(
                Triple(R.drawable.ic_round_info_24, R.string.disclaimer_app_title, R.string.disclaimer_app),
                Triple(R.drawable.ic_round_dns_24, R.string.disclaimer_content_title, R.string.disclaimer_content),
                Triple(R.drawable.ic_extension, R.string.disclaimer_links_title, R.string.disclaimer_links),
                Triple(R.drawable.ic_round_source_24, R.string.disclaimer_stores_title, R.string.disclaimer_stores),
                Triple(R.drawable.ic_shield, R.string.disclaimer_liability_title, R.string.disclaimer_liability),
                Triple(R.drawable.ic_round_person_24, R.string.disclaimer_use_title, R.string.disclaimer_use),
                Triple(R.drawable.ic_round_mail_24, R.string.disclaimer_contact_title, R.string.disclaimer_contact),
            ).map { (icon, title, body) -> Card(icon, context.getString(title), context.getString(body)) },
        )
    )

    /** The policy that ships with this version ([POLICY_FILE], the same file the repository shows). */
    fun privacyPolicy(context: Context): List<Group> =
        parsePolicy(
            context.assets.open(POLICY_FILE).bufferedReader().use { it.readText() },
            restTitle = context.getString(R.string.privacy_policy_rest),
        )

    /**
     * "##" headings with "###" parts become a group of cards; the plain ones after them share a group
     * called [restTitle], and the ones before them sit under the "Last Updated" line.
     */
    fun parsePolicy(markdown: String, restTitle: String): List<Group> {
        val sections = markdown.split(Regex("(?m)^## ")).map { it.trim() }
        val updated = sections.first().lines().last().trim()
        val groups = mutableListOf<Pair<String, MutableList<Card>>>()
        fun card(text: String): Card {
            val title = text.substringBefore('\n').trim()
            return Card(policyIcon(title), title, text.substringAfter('\n', "").trim())
        }
        for (section in sections.drop(1)) {
            val parts = section.split(Regex("(?m)^### ")).map { it.trim() }
            if (parts.size > 1) {
                groups += parts.first() to parts.drop(1).mapTo(mutableListOf()) { card(it) }
            } else {
                val title = if (groups.isEmpty()) updated else restTitle
                val group = groups.lastOrNull()?.takeIf { it.first == title }
                    ?: (title to mutableListOf<Card>()).also { groups += it }
                group.second += card(section)
            }
        }
        return groups.map { (title, cards) -> Group(title, cards) }
    }

    @DrawableRes
    private fun policyIcon(title: String): Int = when {
        title.startsWith("Crash") -> R.drawable.ic_round_edit_note_24
        title.startsWith("Accounts") || title.startsWith("Children") -> R.drawable.ic_round_person_24
        title.startsWith("Discord") -> R.drawable.ic_discord
        title.startsWith("Services") -> R.drawable.ic_round_dns_24
        title.startsWith("Comments") -> R.drawable.ic_round_comment_24
        title.startsWith("Data Storage") -> R.drawable.ic_round_folder_24
        title.startsWith("Data Sharing") -> R.drawable.ic_round_share_24
        title.startsWith("Your Rights") -> R.drawable.ic_shield
        title.startsWith("Changes") -> R.drawable.ic_round_history_24
        title.startsWith("Contact") -> R.drawable.ic_round_mail_24
        else -> R.drawable.ic_round_info_24
    }

    private const val POLICY_FILE = "privacy_policy.md"
}
