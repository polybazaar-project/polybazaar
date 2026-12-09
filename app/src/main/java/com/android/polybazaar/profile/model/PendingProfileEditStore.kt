// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.model

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * A profile edit saved offline, kept on the device until it is sent.
 *
 * @property uid the user whose profile it edits.
 * @property bio the new bio.
 * @property photo the new photo, a copy kept with the edit, or null to keep the photo as it is.
 * @property removePhoto whether the photo is to be removed.
 * @property resaves how many times the same edit was kept again in a row, as after it failed to
 *   send: it tells the saves apart, so the sync sees a new one to try.
 */
data class PendingProfileEdit(
    val uid: String,
    val bio: String,
    val photo: Uri? = null,
    val removePhoto: Boolean = false,
    val resaves: Int = 0,
)

/** The profile edits saved offline, at most one per user, kept so they survive the app closing. */
interface PendingProfileEditStore {

  /** The edits kept, loaded from the device when the store is created. */
  val edits: StateFlow<List<PendingProfileEdit>>

  /**
   * Keeps [edit], replacing the user's earlier one. Its photo is copied, so the edit does not
   * depend on the camera file or on a gallery read grant.
   *
   * Throws when the edit cannot be written; the earlier edit stays then.
   */
  suspend fun enqueue(edit: PendingProfileEdit)

  /**
   * Forgets [edit], once sent, and its photo. Does nothing if a later edit replaced it meanwhile.
   */
  suspend fun remove(edit: PendingProfileEdit)

  /** The bytes of the photo kept with [edit], or null if it has none or it cannot be read. */
  suspend fun readPhoto(edit: PendingProfileEdit): ByteArray?
}

/**
 * Keeps each user's edit in `pending_profile/<uid>/`: `edit.json` and its photo, `photo_*.jpg`.
 *
 * @param ioDispatcher runs the disk work.
 */
class FilePendingProfileEditStore(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PendingProfileEditStore {

  private val contentResolver: ContentResolver = context.contentResolver
  private val directory = File(context.filesDir, DIRECTORY)

  // Read at once: a few small files, and the edits must be known before a screen shows them.
  private val _edits = MutableStateFlow(loadAll())
  override val edits: StateFlow<List<PendingProfileEdit>> = _edits.asStateFlow()

  /** Makes replacing an edit, and removing it, one step each. */
  private val lock = Mutex()

  /** The photo copies of the edits removed once sent, which a save may still point to. */
  private val sentPhotos = mutableSetOf<Uri>()

  override suspend fun enqueue(edit: PendingProfileEdit) {
    val folder = folderOf(edit.uid)
    lock.withLock {
      withContext(ioDispatcher) {
        if (!folder.mkdirs() && !folder.isDirectory) throw IOException("Cannot create $folder")
        val earlier = _edits.value.find { it.uid == edit.uid }
        val kept =
            try {
              // Under a new name, as the photo may be the one kept with the earlier edit. The copy
              // of a sent edit is gone, but its photo is saved already.
              val photo =
                  edit.photo
                      ?.takeUnless { it in sentPhotos }
                      ?.let { copy(it, File.createTempFile(PHOTO_PREFIX, ".jpg", folder)) }
              val resaves = if (edit == earlier?.copy(resaves = 0)) earlier.resaves + 1 else 0
              edit.copy(photo = photo, resaves = resaves).also { write(folder, it) }
            } catch (exception: Exception) {
              // The earlier edit stays, with its photo only.
              deleteUnusedFiles(folder, earlier)
              throw exception
            }
        // Right after the move, with no suspension between: an edit on disk is always listed.
        _edits.update { edits -> edits.filterNot { it.uid == edit.uid } + kept }
        // Only once the new edit no longer points to it. Left behind by a crash, the earlier photo
        // is deleted when the app starts again.
        deleteUnusedFiles(folder, kept)
      }
    }
  }

  override suspend fun remove(edit: PendingProfileEdit) {
    val folder = folderOf(edit.uid)
    lock.withLock {
      if (edit !in _edits.value) return
      withContext(ioDispatcher) {
        if (!folder.deleteRecursively()) Log.w(LOG_TAG, "Could not delete every file of the edit")
      }
      _edits.update { edits -> edits - edit }
      edit.photo?.let(sentPhotos::add)
    }
  }

  override suspend fun readPhoto(edit: PendingProfileEdit): ByteArray? {
    val path = edit.photo?.path ?: return null
    return withContext(ioDispatcher) { runCatching { File(path).readBytes() }.getOrNull() }
  }

  /**
   * Writes [edit] aside then moves it over the earlier edit in one atomic step, so a crash leaves
   * either edit, never half of one. Unlike File.renameTo, Files.move replaces the earlier file on
   * Windows too.
   */
  private fun write(folder: File, edit: PendingProfileEdit) {
    val json = JSONObject().put(BIO, edit.bio).put(REMOVE_PHOTO, edit.removePhoto)
    edit.photo?.path?.let { json.put(PHOTO, File(it).name) }
    val temporary = File(folder, "$EDIT_FILE.tmp")
    temporary.writeText(json.toString())
    Files.move(
        temporary.toPath(),
        File(folder, EDIT_FILE).toPath(),
        StandardCopyOption.ATOMIC_MOVE,
    )
  }

  /** Deletes the files in [folder] that [edit] does not use, all but its edit for null. */
  private fun deleteUnusedFiles(folder: File, edit: PendingProfileEdit?) {
    val used =
        setOfNotNull(EDIT_FILE.takeIf { edit != null }, edit?.photo?.path?.let { File(it).name })
    folder
        .listFiles()
        .orEmpty()
        .filter { it.name !in used }
        .forEach { if (!it.delete()) Log.w(LOG_TAG, "Could not delete ${it.name}") }
  }

  /** The folder of user [uid], refusing a uid that could point outside [directory]. */
  private fun folderOf(uid: String): File {
    require(uid.matches(SAFE_ID)) { "Invalid uid" }
    return File(directory, uid)
  }

  /** Copies [photo], from the gallery (content://) or the camera (file://), to [target]. */
  private fun copy(photo: Uri, target: File): Uri {
    val input = contentResolver.openInputStream(photo) ?: throw IOException("Cannot read $photo")
    input.use { source -> target.outputStream().use { source.copyTo(it) } }
    return Uri.fromFile(target)
  }

  /**
   * Every edit that can be read. One that cannot is skipped, never crashing the app. A folder
   * without `edit.json` is a save cut short, as it is written last: it is deleted.
   */
  private fun loadAll(): List<PendingProfileEdit> =
      directory
          .listFiles()
          .orEmpty()
          .filter { it.isDirectory }
          .mapNotNull { folder ->
            if (!File(folder, EDIT_FILE).isFile) {
              folder.deleteRecursively()
              return@mapNotNull null
            }
            try {
              read(folder).also { deleteUnusedFiles(folder, it) }
            } catch (exception: Exception) {
              Log.w(LOG_TAG, "Skipped an unreadable profile edit", exception)
              null
            }
          }

  private fun read(folder: File): PendingProfileEdit {
    val json = JSONObject(File(folder, EDIT_FILE).readText())
    val photo =
        if (json.has(PHOTO)) {
          val file = File(folder, json.getString(PHOTO))
          // A name with a separator would point outside the folder.
          if (!file.isFile || file.parentFile != folder) throw IOException("The photo is missing")
          Uri.fromFile(file)
        } else null
    return PendingProfileEdit(
        uid = folder.name,
        bio = json.getString(BIO),
        photo = photo,
        removePhoto = json.getBoolean(REMOVE_PHOTO),
    )
  }

  private companion object {
    const val DIRECTORY = "pending_profile"
    const val EDIT_FILE = "edit.json"
    const val PHOTO_PREFIX = "photo_"
    const val LOG_TAG = "PendingProfileEdits"

    /** Letters, digits, `_` and `-`, which covers Firebase Auth's uids; no separator or dot. */
    val SAFE_ID = Regex("[A-Za-z0-9_-]+")

    const val BIO = "bio"
    const val PHOTO = "photo"
    const val REMOVE_PHOTO = "removePhoto"
  }
}
