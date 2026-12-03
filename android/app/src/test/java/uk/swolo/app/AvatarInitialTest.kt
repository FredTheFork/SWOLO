package uk.swolo.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** The decorative mark should never contain a lone surrogate. */
class AvatarInitialTest {
    @Test fun extractsAWholeLeadingCodePoint() {
        assertEquals("😀", avatarInitial("  😀 Member"))
        assertEquals("E", avatarInitial("emily"))
        assertEquals("", avatarInitial("  "))
    }
}
