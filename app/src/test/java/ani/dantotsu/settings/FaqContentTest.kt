package ani.dantotsu.settings

import ani.dantotsu.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaqContentTest {
    private val questions = FaqContent.sections.flatMap { it.questions }

    private fun strings(prefix: String) = R.string::class.java.fields
        .filter { Regex("${prefix}_\\d+").matches(it.name) }
        .associate { it.name.substringAfterLast('_') to it.getInt(null) }

    @Test
    fun `every question in the strings is asked once, with its own answer`() {
        val asked = strings("question")
        val answers = strings("answer")
        assertEquals(asked.keys, answers.keys)
        assertEquals(asked.values.sorted(), questions.map { it.question }.sorted())
        val numberOf = asked.entries.associate { it.value to it.key }
        questions.forEach { assertEquals(answers[numberOf[it.question]], it.answer) }
    }

    @Test
    fun `no section is empty`() = assertTrue(FaqContent.sections.all { it.questions.isNotEmpty() })

    @Test
    fun `the whole privacy policy lands on cards`() {
        val policy = java.io.File("../privacy_policy.md").readText()
        val groups = InfoCards.parsePolicy(policy, restTitle = "Rest")
        assertTrue(groups.first().title.startsWith("Last Updated"))
        val shown = groups.flatMap { g -> g.cards.flatMap { listOf(it.title, it.body) } + g.title }.joinToString("\n")
        policy.lines().map { it.trimStart('#', ' ').trim() }.filter { it.isNotEmpty() && it != "Privacy Policy" }
            .forEach { assertTrue(it, it in shown) }
        assertTrue(groups.all { g -> g.cards.isNotEmpty() && g.cards.all { it.title.isNotEmpty() && it.body.isNotEmpty() } })
    }
}
