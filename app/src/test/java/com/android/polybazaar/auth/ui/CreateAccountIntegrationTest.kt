// Portions of this code were generated with the help of Claude Code.
// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.auth.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.FirebaseAuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.viewmodel.AuthViewModel
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.WriteBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * Integration tests wiring [CreateAccountScreen], the real [AuthViewModel] and the real
 * [FirebaseAuthRepository] together. Only [FirebaseAuth] and [FirebaseFirestore] are mocked, so no
 * request reaches Firebase.
 */
@RunWith(AndroidJUnit4::class)
class CreateAccountIntegrationTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun string(id: Int) =
      ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

  private lateinit var mockAuth: FirebaseAuth
  private lateinit var mockAuthResult: AuthResult
  private lateinit var mockUser: FirebaseUser
  private lateinit var mockUsernameDoc: DocumentReference
  private lateinit var mockUsernameSnapshot: DocumentSnapshot
  private lateinit var mockProfileDoc: DocumentReference
  private lateinit var mockBatch: WriteBatch
  private lateinit var viewModel: AuthViewModel
  private var signedInCount = 0

  @Before
  fun setUp() {
    mockAuth = mock()
    mockAuthResult = mock()
    mockUser = mock()
    whenever(mockUser.uid).thenReturn("uid-ada")
    whenever(mockUser.email).thenReturn("ada@epfl.ch")
    whenever(mockAuthResult.user).thenReturn(mockUser)

    val mockFirestore = mock<FirebaseFirestore>()
    val mockUsernames = mock<CollectionReference>()
    mockUsernameDoc = mock()
    mockUsernameSnapshot = mock()
    whenever(mockFirestore.collection("usernames")).thenReturn(mockUsernames)
    whenever(mockUsernames.document("ada_lovelace")).thenReturn(mockUsernameDoc)
    whenever(mockUsernameSnapshot.exists()).thenReturn(false)
    whenever(mockUsernameDoc.get()).thenReturn(Tasks.forResult(mockUsernameSnapshot))
    val mockUsers = mock<CollectionReference>()
    mockProfileDoc = mock()
    mockBatch = mock()
    whenever(mockFirestore.collection("users")).thenReturn(mockUsers)
    whenever(mockUsers.document("uid-ada")).thenReturn(mockProfileDoc)
    whenever(mockFirestore.batch()).thenReturn(mockBatch)
    whenever(mockBatch.set(any(), any())).thenReturn(mockBatch)
    whenever(mockBatch.set(any(), any(), any<SetOptions>())).thenReturn(mockBatch)
    whenever(mockBatch.commit()).thenReturn(Tasks.forResult(null))

    viewModel = AuthViewModel(FirebaseAuthRepository(mockAuth, mockFirestore))

    composeTestRule.setContent {
      CreateAccountScreen(
          authViewModel = viewModel,
          onBack = {},
          onSignedIn = { signedInCount++ },
      )
    }
  }

  private fun fillAndSubmit(username: String, email: String, password: String) {
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.USERNAME_FIELD).performTextInput(username)
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.EMAIL_FIELD).performTextInput(email)
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.PASSWORD_FIELD).performTextInput(password)
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.CONFIRM_PASSWORD_FIELD)
        .performTextInput(password)
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.CREATE_BUTTON).performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun successfulSignUp_createsFirebaseUserSavesUsernameAndCallsOnSignedIn() {
    whenever(mockAuth.createUserWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(Tasks.forResult(mockAuthResult))

    fillAndSubmit(" ada_lovelace ", " ada@epfl.ch ", "secret123")

    verify(mockAuth).createUserWithEmailAndPassword("ada@epfl.ch", "secret123")
    verify(mockBatch).set(mockUsernameDoc, mapOf("uid" to "uid-ada"))
    verify(mockBatch)
        .set(eq(mockProfileDoc), eq(mapOf("username" to "ada_lovelace")), any<SetOptions>())
    verify(mockBatch).commit()
    assertEquals(
        User(uid = "uid-ada", email = "ada@epfl.ch", username = "ada_lovelace"),
        viewModel.uiState.value.user,
    )
    assertEquals(1, signedInCount)
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun firebaseRejection_showsMappedMessageAndDoesNotSignIn() {
    whenever(mockAuth.createUserWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(
            Tasks.forException(
                FirebaseAuthUserCollisionException(
                    "ERROR_EMAIL_ALREADY_IN_USE",
                    "The email address is already in use by another account.",
                )
            )
        )

    fillAndSubmit("ada_lovelace", "ada@epfl.ch", "secret123")

    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_email_already_in_use))
    composeTestRule
        .onNodeWithText("The email address is already in use by another account.")
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.CREATE_BUTTON).assertIsEnabled()
    verify(mockBatch, never()).commit()
    assertEquals(0, signedInCount)
  }

  @Test
  fun takenUsername_showsErrorAndDoesNotCreateAccount() {
    whenever(mockUsernameSnapshot.exists()).thenReturn(true)

    fillAndSubmit("ada_lovelace", "ada@epfl.ch", "secret123")

    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_username_taken))
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.CREATE_BUTTON).assertIsEnabled()
    verify(mockAuth, never()).createUserWithEmailAndPassword(any(), any())
    verify(mockBatch, never()).commit()
    assertEquals(0, signedInCount)
  }

  @Test
  fun usernameWriteFailure_rollsBackAuthUserAndShowsError() {
    whenever(mockAuth.createUserWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(Tasks.forResult(mockAuthResult))
    whenever(mockBatch.commit()).thenReturn(Tasks.forException(Exception("Firestore unavailable")))
    whenever(mockUser.delete()).thenReturn(Tasks.forResult(null))

    fillAndSubmit("ada_lovelace", "ada@epfl.ch", "secret123")

    verify(mockUser).delete()
    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_unknown))
    composeTestRule.onNodeWithTag(CreateAccountScreenTags.CREATE_BUTTON).assertIsEnabled()
    assertNull(viewModel.uiState.value.user)
    assertEquals(0, signedInCount)
  }

  @Test
  fun firebaseReturningNoUser_showsUnknownErrorMessage() {
    whenever(mockAuthResult.user).thenReturn(null)
    whenever(mockAuth.createUserWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(Tasks.forResult(mockAuthResult))

    fillAndSubmit("ada_lovelace", "ada@epfl.ch", "secret123")

    composeTestRule
        .onNodeWithTag(CreateAccountScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_unknown))
    assertEquals(0, signedInCount)
  }

  @Test
  fun pendingFirebaseRequest_disablesCreateButtonUntilItCompletes() {
    val pending = TaskCompletionSource<AuthResult>()
    whenever(mockAuth.createUserWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(pending.task)

    fillAndSubmit("ada_lovelace", "ada@epfl.ch", "secret123")

    composeTestRule.onNodeWithTag(CreateAccountScreenTags.CREATE_BUTTON).assertIsNotEnabled()
    assertEquals(0, signedInCount)

    pending.setResult(mockAuthResult)
    composeTestRule.waitForIdle()

    assertEquals(1, signedInCount)
    assertFalse(viewModel.uiState.value.isLoading)
  }
}
