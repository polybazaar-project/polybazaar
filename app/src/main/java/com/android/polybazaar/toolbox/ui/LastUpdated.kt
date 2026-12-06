// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.toolbox.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.android.polybazaar.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** When the Toolbox last loaded from the server, as text: [date] is null when it was today. */
internal data class LastUpdated(val date: String?, val time: String)

/**
 * [at] in [zone], seen on [today]: the time as "14:32", and the date as "3 Dec", or "3 Dec 2025" in
 * another year, in [locale].
 */
internal fun lastUpdated(at: Instant, today: LocalDate, zone: ZoneId, locale: Locale): LastUpdated {
  val dateTime = at.atZone(zone)
  val date = dateTime.toLocalDate()
  val datePattern = if (date.year == today.year) "d MMM" else "d MMM yyyy"
  return LastUpdated(
      date = date.takeIf { it != today }?.format(DateTimeFormatter.ofPattern(datePattern, locale)),
      time = dateTime.format(DateTimeFormatter.ofPattern("HH:mm", locale)),
  )
}

/** "Last updated today at 14:32" or "Last updated 3 Dec at 14:32". */
@Composable
internal fun LastUpdated.label(): String =
    if (date == null) stringResource(R.string.toolbox_last_updated_today, time)
    else stringResource(R.string.toolbox_last_updated, date, time)
