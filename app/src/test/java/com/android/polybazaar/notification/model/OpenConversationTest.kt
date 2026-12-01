// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenConversationTest {

  @After
  fun closeAll() {
    OpenConversation.id?.let(OpenConversation::close)
  }

  @Test
  fun nothingOpen_hasNoId() {
    assertNull(OpenConversation.id)
  }

  @Test
  fun opened_thenClosed_hasNoId() {
    OpenConversation.open("conversation-1")
    assertEquals("conversation-1", OpenConversation.id)

    OpenConversation.close("conversation-1")
    assertNull(OpenConversation.id)
  }

  @Test
  fun closingAnotherConversation_keepsTheOpenOne() {
    OpenConversation.open("conversation-1")
    OpenConversation.open("conversation-2")

    // The previous screen pauses after the next one resumed.
    OpenConversation.close("conversation-1")

    assertEquals("conversation-2", OpenConversation.id)
  }

  @Test
  fun closing_comparesIdsByValue() {
    OpenConversation.open("conversation-1")

    OpenConversation.close(String("conversation-1".toCharArray()))

    assertNull(OpenConversation.id)
  }
}
