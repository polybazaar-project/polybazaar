// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.model

import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Keeps the last downloaded profile photo of a user on the device. Storage cannot serve a photo
 * offline, so without it the avatar would stay blank until the device is back online.
 */
interface ProfilePhotoCache {
  /** The kept photo of [uid], or null if there is none or it cannot be read. */
  suspend fun read(uid: String): ByteArray?

  /** Keeps [photo] as the photo of [uid], replacing the one kept before. */
  suspend fun write(uid: String, photo: ByteArray)

  /** Forgets the photo of [uid]. */
  suspend fun clear(uid: String)
}

/**
 * Keeps each photo as `<uid>.jpg` in [directory].
 *
 * @param ioDispatcher runs the disk work.
 */
class FileProfilePhotoCache(
    private val directory: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ProfilePhotoCache {

  override suspend fun read(uid: String): ByteArray? =
      withContext(ioDispatcher) {
        // An unreadable copy is as good as none: the photo is downloaded again.
        fileOf(uid).takeIf { it.isFile }?.let { runCatching { it.readBytes() }.getOrNull() }
      }

  override suspend fun write(uid: String, photo: ByteArray): Unit =
      withContext(ioDispatcher) {
        try {
          if (!directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Cannot create $directory")
          }
          // Written aside then moved over the earlier photo in one step, so a crash never leaves a
          // half-written one. Unlike File.renameTo, Files.move replaces it on Windows too.
          val temporary = File(directory, "$uid.tmp")
          temporary.writeBytes(photo)
          Files.move(temporary.toPath(), fileOf(uid).toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (exception: IOException) {
          // Only the offline copy is lost: the photo is downloaded again next time.
          Log.w(TAG, "Could not keep the profile photo", exception)
        }
      }

  override suspend fun clear(uid: String): Unit =
      withContext(ioDispatcher) {
        try {
          Files.deleteIfExists(fileOf(uid).toPath())
        } catch (exception: IOException) {
          // A copy left behind is harmless: a profile without a photo shows none.
          Log.w(TAG, "Could not forget the profile photo", exception)
        }
      }

  private fun fileOf(uid: String) = File(directory, "$uid.jpg")

  private companion object {
    const val TAG = "ProfilePhotoCache"
  }
}
