// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.auth.model

import kotlinx.coroutines.CompletableDeferred

/**
 * An [AuthRepository] for tests.
 *
 * Each call answers with its result: [signInResult], [signUpResult] and [refreshUserResult] fail
 * until a test sets them, and [sendVerificationEmail], [sendPasswordResetEmail] and
 * [confirmPasswordReset] succeed. A call whose gate is set waits for it and answers with the value
 * the test completes it with instead, to look at one in progress.
 *
 * [getCurrentUser] waits for [currentUserGate] when it is set, then fails with [currentUserError]
 * when that is set. Otherwise it answers with the gate's value, or with [currentUser] without a
 * gate, and fails with [NoSessionException] when that is null, like the real repository for a
 * signed-out user. [signOut] waits for [signOutGate] and sets [didSignOut] before it fails with
 * [signOutError] when that is set.
 *
 * The calls are recorded: the last sign-in in [signInCredentials], the last sign-up in
 * [signUpDetails], the reset emails in [resetEmails], the password resets in [confirmResetCalls],
 * and the number of calls in [getCurrentUserCalls], [sendVerificationEmailCalls] and
 * [refreshUserCalls].
 */
class FakeAuthRepository(
    var currentUser: User? = null,
    var currentUserError: Exception? = null,
    var currentUserGate: CompletableDeferred<User?>? = null,
    var signInResult: Result<User> = notSet(),
    var signInGate: CompletableDeferred<Result<User>>? = null,
    var signUpResult: Result<User> = notSet(),
    var signUpGate: CompletableDeferred<Result<User>>? = null,
    var signOutError: Exception? = null,
    var signOutGate: CompletableDeferred<Unit>? = null,
    var refreshUserResult: Result<User> = notSet(),
    var refreshUserGate: CompletableDeferred<Result<User>>? = null,
    var sendVerificationEmailResult: Result<Unit> = Result.success(Unit),
    var sendVerificationEmailGate: CompletableDeferred<Result<Unit>>? = null,
    var resetEmailResult: Result<Unit> = Result.success(Unit),
    var resetEmailGate: CompletableDeferred<Result<Unit>>? = null,
    var confirmResetResult: Result<Unit> = Result.success(Unit),
    var confirmResetGate: CompletableDeferred<Result<Unit>>? = null,
) : AuthRepository {

  /** The email and password of the last [signIn]. */
  var signInCredentials: Pair<String, String>? = null
    private set

  /** The email, password and username of the last [signUp]. */
  var signUpDetails: Triple<String, String, String>? = null
    private set

  var didSignOut = false
    private set

  var getCurrentUserCalls = 0
    private set

  var sendVerificationEmailCalls = 0
    private set

  var refreshUserCalls = 0
    private set

  /** The emails passed to [sendPasswordResetEmail], in order. */
  val resetEmails = mutableListOf<String>()

  /** The (code, new password) pairs passed to [confirmPasswordReset], in order. */
  val confirmResetCalls = mutableListOf<Pair<String, String>>()

  override suspend fun signIn(email: String, password: String): Result<User> {
    signInCredentials = email to password
    return signInGate?.await() ?: signInResult
  }

  override suspend fun signUp(email: String, password: String, username: String): Result<User> {
    signUpDetails = Triple(email, password, username)
    return signUpGate?.await() ?: signUpResult
  }

  override suspend fun signOut() {
    signOutGate?.await()
    didSignOut = true
    signOutError?.let { throw it }
  }

  override suspend fun getCurrentUser(): User {
    getCurrentUserCalls++
    // The gate comes first, so a test can make the check fail after something else happened.
    val gate = currentUserGate
    val user = if (gate != null) gate.await() else currentUser
    currentUserError?.let { throw it }
    return user ?: throw NoSessionException()
  }

  override suspend fun sendVerificationEmail(): Result<Unit> {
    sendVerificationEmailCalls++
    return sendVerificationEmailGate?.await() ?: sendVerificationEmailResult
  }

  override suspend fun refreshUser(): Result<User> {
    refreshUserCalls++
    return refreshUserGate?.await() ?: refreshUserResult
  }

  override suspend fun sendPasswordResetEmail(email: String): Result<Unit> {
    resetEmails += email
    return resetEmailGate?.await() ?: resetEmailResult
  }

  override suspend fun confirmPasswordReset(code: String, newPassword: String): Result<Unit> {
    confirmResetCalls += code to newPassword
    return confirmResetGate?.await() ?: confirmResetResult
  }

  private companion object {
    fun <T> notSet(): Result<T> = Result.failure(IllegalStateException("Not set"))
  }
}
