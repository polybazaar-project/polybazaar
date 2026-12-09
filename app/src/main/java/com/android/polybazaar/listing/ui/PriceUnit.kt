// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.listing.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.android.polybazaar.R
import com.android.polybazaar.listing.model.ListingType

/**
 * The unit a price of [type] is given in: "/ day" for items, "/ hour" for services, which aren't
 * rented by the day (#292). Every screen that shows a price takes its unit from here, so Browse,
 * the listing detail, the map, the Toolbox and the chat always agree.
 */
@Composable
fun priceUnit(type: ListingType): String =
    // An if rather than a when: a when over an enum compiles to a hidden "no branch matched" path
    // that no test can reach, which Sonar counts as uncovered code.
    if (type == ListingType.SERVICE) stringResource(R.string.browse_price_per_hour)
    else stringResource(R.string.browse_price_per_day)
