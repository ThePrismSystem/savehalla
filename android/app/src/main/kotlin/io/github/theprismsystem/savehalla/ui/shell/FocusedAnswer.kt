package io.github.theprismsystem.savehalla.ui.shell

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged

/** Which of a question's answers A gives: the one whose button has the focus, or the first while none has it. */
@Stable
class FocusedAnswer {
    /** The answer's place among those of the question. */
    var index by mutableIntStateOf(0)
        private set

    internal fun onFocus(
        answer: Int,
        has: Boolean,
    ) {
        if (has) {
            index = answer
        } else if (index == answer) {
            index = 0
        }
    }
}

/** The button of the answer at [index], which tells [focused] when it has the focus. */
internal fun Modifier.answer(
    focused: FocusedAnswer,
    index: Int,
): Modifier = onFocusChanged { focused.onFocus(index, it.isFocused) }
