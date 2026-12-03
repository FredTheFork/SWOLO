package uk.swolo.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** Presentation labels describe local state without asserting a server success prematurely. */
class DraftPresentationTest {
    @Test fun labelsCoverPersistedAndUnknownStates() {
        assertEquals("Local draft · not sent", draftStatus("draft"))
        assertEquals("Submission outcome unknown · retry safely", draftStatus("sending"))
        assertEquals("Not confirmed · retry safely", draftStatus("failed"))
        assertEquals("Needs attention · cannot retry this operation", draftStatus("conflict"))
        assertEquals("Published · server confirmed", draftStatus("confirmed"))
        assertEquals("Not confirmed · retry safely", draftStatus("unexpected"))
    }
}
