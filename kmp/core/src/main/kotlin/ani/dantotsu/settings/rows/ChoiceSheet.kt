package ani.dantotsu.settings.rows

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** As in the Android app. */
class ChoiceOption(
    val label: CharSequence,
    val detail: CharSequence? = null,
    val enabled: Boolean = true,
    val group: CharSequence? = null,
    val groupDetail: CharSequence? = null,
)

/** What the shared settings call to let someone choose. The page that is open shows it where it was asked for. */
object ChoiceSheet {
    class Question(
        val title: CharSequence,
        val options: List<ChoiceOption>,
        /** For one of them its place, for several which ones are on. */
        val chosen: Set<Int>,
        val several: Boolean,
        /** What is on after each click; for one of them it is the only one in it. */
        val choose: (Set<Int>) -> Unit,
    )

    val question = MutableStateFlow<Question?>(null)

    @Suppress("UNUSED_PARAMETER")
    fun single(context: Context, title: CharSequence, options: List<ChoiceOption>, selected: Int, onPick: (Int) -> Unit) {
        question.value = Question(title, options, setOf(selected), several = false) { picked -> picked.first().let { if (it != selected) onPick(it) } }
    }

    @Suppress("UNUSED_PARAMETER")
    fun multi(context: Context, title: CharSequence, options: List<ChoiceOption>, checked: BooleanArray, onChange: (BooleanArray) -> Unit) {
        question.value = Question(title, options, checked.indices.filter { checked[it] }.toSet(), several = true) { on ->
            checked.indices.forEach { checked[it] = it in on }
            onChange(checked)
        }
    }
}
