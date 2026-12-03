package uk.swolo.app

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** A picker selection must not silently shift a nonexistent local time at a DST transition. */
internal data class EventStartSelection(val iso: String?, val ambiguous: Boolean)

internal fun eventStartForLocal(value: LocalDateTime, zone: ZoneId): EventStartSelection {
    val offsets = zone.rules.getValidOffsets(value)
    if (offsets.isEmpty()) return EventStartSelection(iso = null, ambiguous = false)
    // For overlaps, the first offset is the earlier occurrence. Expose that to the user.
    return EventStartSelection(value.atOffset(offsets.first()).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME), offsets.size > 1)
}
