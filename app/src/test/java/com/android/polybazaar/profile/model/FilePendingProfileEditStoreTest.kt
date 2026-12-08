// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.model

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class FilePendingProfileEditStoreTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val directory = File(context.filesDir, "pending_profile")
  private val uid = "uid-ada"
  private val folder = File(directory, uid)
  private lateinit var cameraFile: File

  @Before
  fun setUp() {
    directory.deleteRecursively()
    cameraFile = File(context.filesDir, "camera.jpg").apply { writeBytes(byteArrayOf(9, 8)) }
  }

  private fun newStore() = FilePendingProfileEditStore(context, UnconfinedTestDispatcher())

  private fun photoFiles() = folder.listFiles().orEmpty().filter { it.name.startsWith("photo_") }

  @Test
  fun editWithPhoto_isKeptAsACopyAndSurvivesARestart() = runTest {
    val store = newStore()

    store.enqueue(PendingProfileEdit(uid, "New bio", Uri.fromFile(cameraFile)))

    val kept = store.edits.value.single()
    assertEquals(uid, kept.uid)
    assertEquals("New bio", kept.bio)
    assertFalse(kept.removePhoto)
    // A copy in the edit's folder, so the camera file may go away.
    assertNotEquals(Uri.fromFile(cameraFile), kept.photo)
    assertEquals(folder, File(kept.photo!!.path!!).parentFile)
    cameraFile.delete()
    assertArrayEquals(byteArrayOf(9, 8), store.readPhoto(kept))
    // A new store, as after a restart, reads the same edit back.
    val reloaded = newStore()
    assertEquals(listOf(kept), reloaded.edits.value)
    assertArrayEquals(byteArrayOf(9, 8), reloaded.readPhoto(reloaded.edits.value.single()))
  }

  @Test
  fun removalAndBioOnlyEdits_roundTripWithoutAPhoto() = runTest {
    val store = newStore()
    val removal = PendingProfileEdit(uid, "No photo", removePhoto = true)
    val bioOnly = PendingProfileEdit("uid-bob", "Only a bio")

    store.enqueue(removal)
    store.enqueue(bioOnly)

    assertEquals(setOf(removal, bioOnly), store.edits.value.toSet())
    assertEquals(setOf(removal, bioOnly), newStore().edits.value.toSet())
    assertNull(store.readPhoto(removal))
    assertTrue(photoFiles().isEmpty())
  }

  @Test
  fun laterEdit_replacesTheEarlierOneAndDeletesItsPhoto() = runTest {
    val store = newStore()
    store.enqueue(PendingProfileEdit(uid, "First", Uri.fromFile(cameraFile)))
    val firstPhoto = File(store.edits.value.single().photo!!.path!!)

    store.enqueue(PendingProfileEdit(uid, "Second", removePhoto = true))

    assertEquals(listOf(PendingProfileEdit(uid, "Second", removePhoto = true)), store.edits.value)
    assertFalse(firstPhoto.exists())
    assertEquals(listOf("edit.json"), folder.list()!!.toList())
    assertEquals(store.edits.value, newStore().edits.value)
  }

  @Test
  fun reEnqueuingTheKeptPhoto_keepsItsBytes() = runTest {
    // The edit screen starts from the queued edit, so its photo can be the kept copy itself.
    val store = newStore()
    store.enqueue(PendingProfileEdit(uid, "First", Uri.fromFile(cameraFile)))
    val first = store.edits.value.single()

    store.enqueue(first.copy(bio = "Second"))

    val second = store.edits.value.single()
    assertEquals("Second", second.bio)
    assertArrayEquals(byteArrayOf(9, 8), store.readPhoto(second))
    assertEquals(1, photoFiles().size)
  }

  @Test
  fun remove_deletesTheEditButNotOneThatReplacedIt() = runTest {
    val store = newStore()
    store.enqueue(PendingProfileEdit(uid, "First"))
    val first = store.edits.value.single()
    store.enqueue(PendingProfileEdit(uid, "Second", Uri.fromFile(cameraFile)))
    val second = store.edits.value.single()

    store.remove(first)

    assertEquals(listOf(second), store.edits.value)
    assertTrue(File(folder, "edit.json").isFile)

    store.remove(second)

    assertTrue(store.edits.value.isEmpty())
    assertFalse(folder.exists())
    assertTrue(newStore().edits.value.isEmpty())
  }

  @Test
  fun photoCopyOfASentEdit_isNotCopiedAgain_butTheBioIsKept() = runTest {
    val store = newStore()
    store.enqueue(PendingProfileEdit(uid, "First", Uri.fromFile(cameraFile)))
    val sent = store.edits.value.single()
    // Sent and removed, while the edit screen still points to its photo copy.
    store.remove(sent)

    store.enqueue(PendingProfileEdit(uid, "Second", sent.photo))

    assertEquals(listOf(PendingProfileEdit(uid, "Second")), store.edits.value)
  }

  @Test
  fun sameEditKeptAgain_isToldApart_andADifferentOneStartsOver() = runTest {
    val store = newStore()
    store.enqueue(PendingProfileEdit(uid, "Bio"))

    store.enqueue(PendingProfileEdit(uid, "Bio"))
    assertEquals(listOf(PendingProfileEdit(uid, "Bio", resaves = 1)), store.edits.value)

    store.enqueue(PendingProfileEdit(uid, "Other"))
    assertEquals(listOf(PendingProfileEdit(uid, "Other")), store.edits.value)
  }

  @Test
  fun unreadablePhoto_throwsAndKeepsTheEarlierEdit() = runTest {
    val store = newStore()
    store.enqueue(PendingProfileEdit(uid, "First", Uri.fromFile(cameraFile)))
    val first = store.edits.value.single()
    val second = PendingProfileEdit(uid, "Second", Uri.fromFile(File(context.filesDir, "no.jpg")))

    val error = runCatching { store.enqueue(second) }.exceptionOrNull()

    assertTrue(error is FileNotFoundException)
    assertEquals(listOf(first), store.edits.value)
    // The failed copy is deleted; the earlier edit and its photo stay.
    assertEquals(setOf("edit.json", File(first.photo!!.path!!).name), folder.list()!!.toSet())
    assertEquals(listOf(first), newStore().edits.value)
  }

  @Test
  fun load_dropsSavesCutShortAndSkipsUnreadableEdits() {
    // A save cut short before edit.json was written.
    val cutShort = File(directory, "uid-cut").apply { mkdirs() }
    File(cutShort, "photo_1.jpg").writeBytes(byteArrayOf(1))
    // An edit naming a photo that is gone, one naming a photo outside its folder, and bad JSON.
    writeEdit("uid-missing", """{"bio":"b","removePhoto":false,"photo":"photo_2.jpg"}""")
    File(directory, "outside.jpg").writeBytes(byteArrayOf(1))
    writeEdit("uid-escape", """{"bio":"b","removePhoto":false,"photo":"../outside.jpg"}""")
    writeEdit("uid-garbled", "not json")
    // A readable edit, with a file it no longer uses.
    writeEdit(uid, """{"bio":"Kept","removePhoto":true}""")
    File(folder, "photo_old.jpg").writeBytes(byteArrayOf(1))

    val store = newStore()

    assertEquals(listOf(PendingProfileEdit(uid, "Kept", removePhoto = true)), store.edits.value)
    assertFalse(cutShort.exists())
    assertEquals(listOf("edit.json"), folder.list()!!.toList())
  }

  @Test
  fun invalidUid_isRejected() = runTest {
    val store = newStore()

    for (uid in listOf("../escape", "a/b", "", ".")) {
      val error = runCatching { store.enqueue(PendingProfileEdit(uid, "bio")) }.exceptionOrNull()
      assertTrue(uid, error is IllegalArgumentException)
      val removal = runCatching { store.remove(PendingProfileEdit(uid, "bio")) }.exceptionOrNull()
      assertTrue(uid, removal is IllegalArgumentException)
    }
    assertTrue(store.edits.value.isEmpty())
    assertFalse(File(context.filesDir, "escape").exists())
  }

  private fun writeEdit(uid: String, json: String) {
    File(directory, uid).apply { mkdirs() }.resolve("edit.json").writeText(json)
  }
}
