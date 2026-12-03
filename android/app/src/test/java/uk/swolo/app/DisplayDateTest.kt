package uk.swolo.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** JVM checks for the formatting fallback; actual locale/device rendering still needs review. */
class DisplayDateTest {
    @Test fun preservesMissingOrUnrecognisedValues() {
        assertEquals("", swDisplayDate(""))
        assertEquals("not a timestamp", swDisplayDate("not a timestamp"))
        assertEquals("2027-06-01T18:30:00", swDisplayDate("2027-06-01T18:30:00"))
    }

    @Test fun rendersUtcInstantsWithoutExposingRawIsoText() {
        val raw = "2027-06-01T18:30:00Z"
        assertNotEquals(raw, swDisplayDate(raw))
        assertNotEquals(swDisplayDate(raw), swDisplayDate("2027-06-02T18:30:00Z"))
        assertNotEquals("2027-06-01T18:30:00.123456Z", swDisplayDate("2027-06-01T18:30:00.123456Z"))
    }
}
