package io.github.rotalexdev.sweeteditor.compose

import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

class ImeCompositionTransitionTest {
    @Test fun plainTypingIsNone() {
        assertEquals(
            ImeCompositionTransition.NONE,
            imeCompositionTransition(null, "", null, "", textChanged = true),
        )
    }

    @Test fun compositionAppearingIsBegin() {
        assertEquals(
            ImeCompositionTransition.BEGIN,
            imeCompositionTransition(null, "", TextRange(3, 5), "ab", textChanged = true),
        )
    }

    @Test fun composingTextChangeIsUpdate() {
        assertEquals(
            ImeCompositionTransition.UPDATE,
            imeCompositionTransition(
                TextRange(3, 5), "ab", TextRange(3, 6), "abc",
                textChanged = true,
            ),
        )
        assertEquals(
            ImeCompositionTransition.UPDATE,
            imeCompositionTransition(
                TextRange(3, 5), "ab", TextRange(3, 5), "xy",
                textChanged = true,
            ),
        )
    }

    @Test fun unchangedCompositionIsNone() {
        assertEquals(
            ImeCompositionTransition.NONE,
            imeCompositionTransition(
                TextRange(3, 5), "ab", TextRange(3, 5), "ab",
                textChanged = false,
            ),
        )
    }

    @Test fun compositionEndingWithTextChangeIsCommit() {
        assertEquals(
            ImeCompositionTransition.COMMIT,
            imeCompositionTransition(
                TextRange(3, 5), "ab", null, "",
                textChanged = true,
            ),
        )
    }

    @Test fun compositionEndingWithoutTextChangeIsFinish() {
        assertEquals(
            ImeCompositionTransition.FINISH,
            imeCompositionTransition(
                TextRange(3, 5), "ab", null, "",
                textChanged = false,
            ),
        )
    }
}
