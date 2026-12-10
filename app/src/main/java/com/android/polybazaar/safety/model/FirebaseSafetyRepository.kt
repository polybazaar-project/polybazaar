// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.model

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import java.util.concurrent.Executor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * [SafetyRepository] backed by Firestore: blocks as `users/{uid}/blocked/{blockedUid}`, holding
 * when they were made, and reports in the `reports` collection, under ids Firestore makes up.
 *
 * @param logWriteFailure records a write the server refused, such as one the rules denied.
 */
class FirebaseSafetyRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val logWriteFailure: (Exception) -> Unit = {
      Log.e("SafetyRepository", "Block or report write failed", it)
    },
) : SafetyRepository {

  override fun observeBlocked(): Flow<Set<String>> = callbackFlow {
    val uid = signedInUid("Sign in to see who you blocked")
    // No MetadataChanges.INCLUDE: a block made offline already fires a snapshot, and only the uids
    // matter here, not whether the server has confirmed them yet.
    val registration =
        blocks(uid).addSnapshotListener { snapshot, error ->
          when {
            error != null -> close(error)
            snapshot == null -> close(IllegalStateException("Blocked users snapshot was null"))
            else -> trySend(snapshot.documents.mapTo(mutableSetOf()) { it.id })
          }
        }
    awaitClose { registration.remove() }
  }

  override suspend fun block(uid: String, onWriteFailure: (Exception) -> Unit) {
    val me = signedInUid("Sign in to block someone")
    requireOtherUser(uid, me)
    blocks(me)
        .document(uid)
        .set(mapOf(BLOCKED_AT to FieldValue.serverTimestamp()))
        .reportFailureTo(onWriteFailure)
  }

  override suspend fun unblock(uid: String, onWriteFailure: (Exception) -> Unit) {
    val me = signedInUid("Sign in to unblock someone")
    requireValidId(uid, "A user id")
    blocks(me).document(uid).delete().reportFailureTo(onWriteFailure)
  }

  override suspend fun report(report: Report, onWriteFailure: (Exception) -> Unit) {
    val me = signedInUid("Sign in to report someone")
    requireOtherUser(report.reportedUid, me)
    require(ReportRules.isValid(report.reason, report.details)) {
      "Details must be at most ${ReportRules.MAX_DETAILS_LENGTH} characters, and are needed for OTHER"
    }
    val details = report.details.trim()
    val fields =
        buildMap<String, Any> {
          put(REPORTER_UID, me)
          put(REPORTED_UID, report.reportedUid)
          put(REASON, report.reason.name)
          if (details.isNotEmpty()) put(DETAILS, details)
          when (val context = report.context) {
            is ReportContext.Conversation -> {
              requireValidId(context.conversationId, "A conversation id")
              put(CONVERSATION_ID, context.conversationId)
            }
            is ReportContext.Listing -> {
              requireValidId(context.listingId, "A listing id")
              put(LISTING_ID, context.listingId)
            }
            null -> Unit
          }
          put(CREATED_AT, FieldValue.serverTimestamp())
          put(STATUS, OPEN)
        }
    firestore.collection(REPORTS).document().set(fields).reportFailureTo(onWriteFailure)
  }

  private fun blocks(uid: String) = firestore.collection(USERS).document(uid).collection(BLOCKED)

  /** Logs the write if the server refuses it, and passes the failure to [onWriteFailure]. */
  private fun Task<Void>.reportFailureTo(onWriteFailure: (Exception) -> Unit) {
    addOnFailureListener(Executor { it.run() }) {
      logWriteFailure(it)
      onWriteFailure(it)
    }
  }

  /** The signed-in user's uid, or an UNAUTHENTICATED failure saying [message]. */
  private fun signedInUid(message: String): String =
      auth.currentUser?.uid
          ?: throw FirebaseFirestoreException(
              message,
              FirebaseFirestoreException.Code.UNAUTHENTICATED,
          )

  internal companion object {
    const val USERS = "users"
    const val BLOCKED = "blocked"
    const val REPORTS = "reports"

    // The stored field names; firestore.rules (#642, #643) must use the same ones.
    const val BLOCKED_AT = "blockedAt"
    const val REPORTER_UID = "reporterUid"
    const val REPORTED_UID = "reportedUid"
    const val REASON = "reason"
    const val DETAILS = "details"
    const val CONVERSATION_ID = "conversationId"
    const val LISTING_ID = "listingId"
    const val CREATED_AT = "createdAt"
    const val STATUS = "status"
    const val OPEN = "OPEN"

    /** An id becomes part of a document path: a blank one or one with a `/` names another path. */
    private fun requireValidId(id: String, what: String) {
      require(id.isNotBlank() && '/' !in id) { "$what must not be blank or contain '/'" }
    }

    /** [uid] is a valid id ([requireValidId]) and not the signed-in user's, [me]. */
    private fun requireOtherUser(uid: String, me: String) {
      requireValidId(uid, "A user id")
      require(uid != me) { "Users can't block or report themselves" }
    }
  }
}
