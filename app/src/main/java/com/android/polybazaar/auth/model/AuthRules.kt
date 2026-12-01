// Co-authored-by: Claude Code (Claude Sonnet 5.5, Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.auth.model

enum class UsernameValidationError {
  SLASH,
  RESERVED,
  TOO_SHORT,
  TOO_LONG,
}

/**
 * Validation rules for the sign-up and reset password fields, shared by the UI and the repository.
 */
object AuthRules {
  const val MIN_USERNAME_LENGTH = 3

  /** Must stay within the usernames size limit enforced by the Firestore security rules. */
  const val MAX_USERNAME_LENGTH = 30

  /** Maximum email address length defined by RFC 5321. */
  const val MAX_EMAIL_LENGTH = 254

  /**
   * Shortest password accepted at sign-up and on reset, as the reset password Figma states. Above
   * Firebase Auth's own minimum of 6.
   */
  const val MIN_PASSWORD_LENGTH = 8

  /** Product cap on password length. */
  const val MAX_PASSWORD_LENGTH = 128

  /**
   * Hard cap on password input, matching Firebase Auth's own 4096-character limit and keeping
   * rememberSaveable state small.
   */
  const val MAX_PASSWORD_INPUT_LENGTH = 4096

  /**
   * Hard cap on username and email input, far above their limits, so a huge paste cannot bloat
   * rememberSaveable state. Input between the limit and this cap is kept and reported as an error.
   */
  const val MAX_TEXT_INPUT_LENGTH = 1024

  private val RESERVED_FIRESTORE_ID = Regex("__.*__")

  /**
   * Returns why the raw [username] cannot be used, or null if it is valid. Validation runs on the
   * [normalizeUsername] form, which becomes a Firestore document ID and so must follow Firestore's
   * ID rules. A blank username has no error here; callers treat emptiness separately.
   */
  fun usernameError(username: String): String? {
    return when (usernameValidationError(username)) {
      UsernameValidationError.SLASH -> "Username cannot contain /"
      UsernameValidationError.RESERVED -> "This username is not allowed"
      UsernameValidationError.TOO_SHORT ->
          "Username must be at least $MIN_USERNAME_LENGTH characters"
      UsernameValidationError.TOO_LONG -> "Username must be at most $MAX_USERNAME_LENGTH characters"
      null -> null
    }
  }

  fun usernameValidationError(username: String): UsernameValidationError? {
    val id = normalizeUsername(username)
    return when {
      id.contains('/') -> UsernameValidationError.SLASH
      id == "." || id == ".." || RESERVED_FIRESTORE_ID.matches(id) ->
          UsernameValidationError.RESERVED
      id.isNotEmpty() && id.length < MIN_USERNAME_LENGTH -> UsernameValidationError.TOO_SHORT
      id.length > MAX_USERNAME_LENGTH -> UsernameValidationError.TOO_LONG
      else -> null
    }
  }

  fun emailLengthError(email: String): String? =
      if (email.trim().length > MAX_EMAIL_LENGTH)
          "Email must be at most $MAX_EMAIL_LENGTH characters"
      else null

  fun passwordLengthError(password: String): String? =
      if (password.length > MAX_PASSWORD_LENGTH)
          "Password must be at most $MAX_PASSWORD_LENGTH characters"
      else null

  /**
   * Whether [password] has at least [MIN_PASSWORD_LENGTH] chars, a letter and a digit. Letters and
   * digits are any Unicode ones ([Char.isLetter], [Char.isDigit]); nothing is trimmed. The maximum
   * is checked separately by [passwordLengthError].
   */
  fun meetsPasswordRules(password: String): Boolean =
      password.length >= MIN_PASSWORD_LENGTH &&
          password.any { it.isLetter() } &&
          password.any { it.isDigit() }

  /** Takes the first [max] chars of [text]; a cut must not leave half of a surrogate pair. */
  fun limitTo(text: String, max: Int): String {
    if (text.length <= max) return text
    val cut = if (max > 0 && text[max - 1].isHighSurrogate()) max - 1 else max
    return text.substring(0, cut)
  }

  /**
   * Caps free-text input to [max] chars after dropping leading whitespace, so padding cannot push
   * real characters past the cap. Trailing whitespace is kept while the user is still typing.
   */
  fun limitInput(text: String, max: Int): String = limitTo(text.trimStart(), max)

  /**
   * The form a username is stored and validated in. Lowercasing can lengthen a string (for example
   * "İ" becomes two chars), so validation must run on this form.
   */
  fun normalizeUsername(raw: String): String = raw.trim().lowercase()
}
