// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.model

/** A [ProfilePhotoCache] in memory, for tests. [photos] holds the kept photo of each uid. */
class FakeProfilePhotoCache : ProfilePhotoCache {
  val photos = mutableMapOf<String, ByteArray>()

  override suspend fun read(uid: String): ByteArray? = photos[uid]

  override suspend fun write(uid: String, photo: ByteArray) {
    photos[uid] = photo
  }

  override suspend fun clear(uid: String) {
    photos.remove(uid)
  }
}
