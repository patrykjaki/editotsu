package ani.dantotsu.util

import android.app.Activity
import android.text.InputFilter
import android.text.InputType
import android.view.LayoutInflater
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.databinding.DialogEdittextBinding
import com.google.android.material.textfield.TextInputLayout

/** A dialog with one text field; [accept] returns what is wrong with the text, or null when it was fine. */
fun Activity.askText(
    @StringRes title: Int,
    @StringRes hint: Int,
    maxLength: Int,
    text: String = "",
    accept: (String) -> String?,
) {
    val field = DialogEdittextBinding.inflate(LayoutInflater.from(this))
    field.dialogEditText.filters = arrayOf(InputFilter.LengthFilter(maxLength))
    field.dialogEditText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    field.dialogEditText.setText(text)
    field.dialogEditTextLayout.hint = getString(hint)
    field.dialogEditTextLayout.endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
    customAlertDialog().apply {
        setTitle(title)
        setCustomView(field.root)
        setPosButtonIf(R.string.ok) {
            val problem = accept(field.dialogEditText.text?.toString().orEmpty())
            field.dialogEditTextLayout.error = problem
            problem == null
        }
        setNegButton(R.string.cancel)
    }.show()
}
