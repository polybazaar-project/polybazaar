// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.model

import kotlinx.coroutines.flow.Flow

/**
 * The signed-in user's blocks and reports of other users.
 *
 * A block works both ways: while either of two users has blocked the other, `firestore.rules`
 * refuses new conversations, messages and booking requests between them, and accepting a request
 * still waiting. Only the blocker can see a block. Moderators read reports in the Firebase console.
 *
 * Writes are queued like the rest of the app's: each call returns once Firestore has the write,
 * without waiting for the server, so it works offline. A write the server refuses later is passed
 * to `onWriteFailure`.
 *
 * Every call fails with an UNAUTHENTICATED `FirebaseFirestoreException` when nobody is signed in.
 */
interface SafetyRepository {
  /**
   * Observes the uids the signed-in user blocked, emitting again whenever they change, a block or
   * unblock made offline included.
   */
  fun observeBlocked(): Flow<Set<String>>

  /**
   * Blocks [uid]. The rules refuse blocking a user who is already blocked, so check
   * [observeBlocked] first.
   *
   * @throws IllegalArgumentException when [uid] is blank, contains `/` or is the signed-in user.
   */
  suspend fun block(uid: String, onWriteFailure: (Exception) -> Unit = {})

  /**
   * Unblocks [uid]. Unblocking a user who isn't blocked changes nothing.
   *
   * @throws IllegalArgumentException when [uid] is blank or contains `/`.
   */
  suspend fun unblock(uid: String, onWriteFailure: (Exception) -> Unit = {})

  /**
   * Sends [report], with its details trimmed and left out when blank.
   *
   * @throws IllegalArgumentException when the reported uid is blank, contains `/` or is the
   *   signed-in user, when its details break [ReportRules.isValid], or when its context id is blank
   *   or contains `/`.
   */
  suspend fun report(report: Report, onWriteFailure: (Exception) -> Unit = {})
}
