// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.toolbox.ui

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LastUpdatedTest {

  private val today = LocalDate.of(2026, 11, 19)

  private fun at(instant: String, zone: ZoneId = ZoneOffset.UTC, on: LocalDate = today) =
      lastUpdated(Instant.parse(instant), on, zone, Locale.ENGLISH)

  @Test
  fun sameDay_givesOnlyTheTime() {
    assertEquals(LastUpdated(date = null, time = "14:32"), at("2026-11-19T14:32:00Z"))
  }

  @Test
  fun time_isOnA24HourClockWithLeadingZeros() {
    assertEquals(LastUpdated(date = null, time = "07:05"), at("2026-11-19T07:05:59Z"))
  }

  @Test
  fun anotherDayThisYear_givesTheDayAndMonthWithoutTheYear() {
    assertEquals(LastUpdated(date = "3 Nov", time = "09:05"), at("2026-11-03T09:05:00Z"))
  }

  @Test
  fun yesterday_givesItsDate() {
    assertEquals(LastUpdated(date = "18 Nov", time = "23:59"), at("2026-11-18T23:59:00Z"))
  }

  @Test
  fun anotherYear_givesTheYearToo() {
    assertEquals(LastUpdated(date = "3 Dec 2025", time = "14:32"), at("2025-12-03T14:32:00Z"))
  }

  @Test
  fun dateAndTime_areReadInTheGivenZone() {
    // 23:30 UTC on the 18th is already 00:30 on the 19th in Zurich: today, not yesterday.
    val zurich = ZoneId.of("Europe/Zurich")
    assertEquals(LastUpdated(date = null, time = "00:30"), at("2026-11-18T23:30:00Z", zurich))
    // And 23:30 UTC on the 19th is the 20th there, a day other than today.
    assertEquals(
        LastUpdated(date = "20 Nov", time = "00:30"),
        at("2026-11-19T23:30:00Z", zurich),
    )
  }

  @Test
  fun newYearsEveInZone_isInThePreviousYear() {
    // 22:00 UTC on 31 Dec 2025 is still 2025 in New York, seen on 1 Jan 2026.
    val newYork = ZoneId.of("America/New_York")
    assertEquals(
        LastUpdated(date = "31 Dec 2025", time = "17:00"),
        at("2025-12-31T22:00:00Z", newYork, on = LocalDate.of(2026, 1, 1)),
    )
  }
}
