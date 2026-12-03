package uk.swolo.app

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EventDateSelectionTest {
    private val london = ZoneId.of("Europe/London")

    @Test fun normalSelectionIncludesTheActualOffset() {
        val result = eventStartForLocal(LocalDateTime.of(2027, 6, 1, 18, 30), london)
        assertEquals("2027-06-01T18:30:00+01:00", result.iso)
        assertFalse(result.ambiguous)
    }

    @Test fun daylightSavingGapDoesNotSilentlyMoveTheEvent() {
        val result = eventStartForLocal(LocalDateTime.of(2027, 3, 28, 1, 30), london)
        assertNull(result.iso)
        assertFalse(result.ambiguous)
    }

    @Test fun daylightSavingOverlapDisclosesTheFirstOccurrence() {
        val result = eventStartForLocal(LocalDateTime.of(2027, 10, 31, 1, 30), london)
        assertEquals("2027-10-31T01:30:00+01:00", result.iso)
        assertTrue(result.ambiguous)
    }
}
