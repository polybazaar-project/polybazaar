// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.model

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * A [PendingProfileEditStore] in memory, for tests. [enqueue] keeps the edit as it is, or fails
 * with [failure] when it is set; [photos] holds the bytes [readPhoto] returns for each photo.
 */
class FakePendingProfileEditStore : PendingProfileEditStore {
  override val edits = MutableStateFlow<List<PendingProfileEdit>>(emptyList())
  val photos = mutableMapOf<Uri, ByteArray>()
  var failure: Exception? = null

  override suspend fun enqueue(edit: PendingProfileEdit) {
    failure?.let { throw it }
    edits.update { kept -> kept.filterNot { it.uid == edit.uid } + edit }
  }

  override suspend fun remove(edit: PendingProfileEdit) {
    edits.update { it - edit }
  }

  override suspend fun readPhoto(edit: PendingProfileEdit): ByteArray? =
      edit.photo?.let(photos::get)
}
