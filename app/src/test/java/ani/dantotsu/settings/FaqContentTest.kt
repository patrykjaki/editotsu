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
}
