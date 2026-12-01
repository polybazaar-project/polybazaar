// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import java.util.concurrent.atomic.AtomicReference

/**
 * The conversation on screen, whose new messages need no notification. One for the whole process,
 * because the messaging service that posts notifications runs beside the activity, on its own
 * thread.
 */
object OpenConversation {
  private val current = AtomicReference<String?>(null)

  /** The id of the conversation on screen, or null when none is. */
  val id: String?
    get() = current.get()

  /** Records that the conversation [conversationId] is on screen. */
  fun open(conversationId: String) {
    current.set(conversationId)
  }

  /**
   * Records that the conversation [conversationId] left the screen. It keeps a different
   * conversation that opened since, so that the order in which two screens pause and resume never
   * matters.
   */
  fun close(conversationId: String) {
    current.updateAndGet { if (it == conversationId) null else it }
  }
}
