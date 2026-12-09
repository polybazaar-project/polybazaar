// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.error.ui

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.android.polybazaar.R
import com.android.polybazaar.error.model.AppError

/** The string resource shown to the user for this error. */
@get:StringRes
val AppError.messageRes: Int
  get() =
      when (this) {
        AppError.NETWORK -> R.string.error_network
        AppError.PERMISSION_DENIED -> R.string.error_permission_denied
        AppError.NOT_FOUND -> R.string.error_not_found
        AppError.UNAUTHENTICATED -> R.string.error_unauthenticated
        AppError.INVALID_CREDENTIALS -> R.string.error_invalid_credentials
        AppError.INVALID_EMAIL -> R.string.error_invalid_email
        AppError.WEAK_PASSWORD -> R.string.error_weak_password
        AppError.EMAIL_ALREADY_IN_USE -> R.string.error_email_already_in_use
        AppError.USERNAME_TAKEN -> R.string.error_username_taken
        AppError.TOO_MANY_REQUESTS -> R.string.error_too_many_requests
        AppError.INVALID_LINK -> R.string.error_invalid_link
        AppError.CONFIRMATION_NOT_SAVED -> R.string.booking_confirmation_not_saved
        AppError.CHANGED_ELSEWHERE -> R.string.error_changed_elsewhere
        AppError.LOCATION_UNAVAILABLE -> R.string.error_location_unavailable
        AppError.BLOCKED -> R.string.error_blocked
        AppError.UNKNOWN -> R.string.error_unknown
      }

/** The localized message shown to the user for this error. */
@Composable fun AppError.message(): String = stringResource(messageRes)
