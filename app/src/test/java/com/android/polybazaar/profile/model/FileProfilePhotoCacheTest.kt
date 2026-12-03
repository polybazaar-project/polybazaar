// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.model

import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileProfilePhotoCacheTest {

  @get:Rule val temporaryFolder = TemporaryFolder()

  private lateinit var directory: File
  private lateinit var cache: FileProfilePhotoCache

  @Before
  fun setUp() {
    // Not created yet, as on a first launch: the first write creates it.
    directory = File(temporaryFolder.root, "profile_photo")
    cache = FileProfilePhotoCache(directory)
  }

  @Test fun read_withNothingKept_isNull() = runTest { assertNull(cache.read("user-1")) }

  @Test
  fun write_thenRead_returnsThePhotoAndLeavesNoTemporaryFile() = runTest {
    cache.write("user-1", byteArrayOf(1, 2, 3))

    assertArrayEquals(byteArrayOf(1, 2, 3), cache.read("user-1"))
    assertEquals(listOf("user-1.jpg"), directory.list()!!.toList())
  }

  @Test
  fun write_again_replacesTheKeptPhoto() = runTest {
    cache.write("user-1", byteArrayOf(1, 2, 3))

    cache.write("user-1", byteArrayOf(4, 5))

    assertArrayEquals(byteArrayOf(4, 5), cache.read("user-1"))
    assertEquals(listOf("user-1.jpg"), directory.list()!!.toList())
  }

  @Test
  fun eachUser_hasTheirOwnPhoto() = runTest {
    cache.write("user-1", byteArrayOf(1))
    cache.write("user-2", byteArrayOf(2))

    cache.clear("user-1")

    assertNull(cache.read("user-1"))
    assertArrayEquals(byteArrayOf(2), cache.read("user-2"))
  }

  @Test
  fun clear_forgetsThePhoto() = runTest {
    cache.write("user-1", byteArrayOf(1, 2, 3))

    cache.clear("user-1")

    assertNull(cache.read("user-1"))
    assertEquals(emptyList<String>(), directory.list()!!.toList())
  }

  @Test
  fun clear_withNothingKept_isHarmless() = runTest {
    cache.clear("user-1")

    assertNull(cache.read("user-1"))
  }

  @Test
  fun clear_whenThePhotoCannotBeDeleted_doesNotThrow() = runTest {
    // A non-empty folder in the place of the photo cannot be deleted.
    File(directory, "user-1.jpg/inside").mkdirs()

    cache.clear("user-1")

    assertNull(cache.read("user-1"))
  }

  @Test
  fun read_withAFolderInThePlaceOfThePhoto_isNull() = runTest {
    File(directory, "user-1.jpg").mkdirs()

    assertNull(cache.read("user-1"))
  }

  @Test
  fun read_withAnUnreadablePhoto_isNull() = runTest {
    cache.write("user-1", byteArrayOf(1, 2, 3))
    val photo = File(directory, "user-1.jpg")
    photo.setReadable(false)
    // Windows, or a root user, can still read it.
    assumeFalse(photo.canRead())

    assertNull(cache.read("user-1"))
  }

  @Test
  fun write_whenTheFolderCannotBeCreated_onlyLosesTheCopy() = runTest {
    // A file in the way of the folder: the write fails without throwing.
    directory.writeBytes(byteArrayOf(0))

    cache.write("user-1", byteArrayOf(1, 2, 3))

    assertNull(cache.read("user-1"))
  }
}
