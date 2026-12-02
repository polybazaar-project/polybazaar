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
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.SnapshotMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * Integration tests wiring [SignInScreen], the real [AuthViewModel] and the real
 * [FirebaseAuthRepository] together. Only [FirebaseAuth] and [FirebaseFirestore] are mocked, so no
 * request reaches Firebase.
 */
@RunWith(AndroidJUnit4::class)
class SignInIntegrationTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun string(id: Int) =
      ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)

  private lateinit var mockAuth: FirebaseAuth
  private lateinit var mockAuthResult: AuthResult
  private lateinit var mockUser: FirebaseUser
  private lateinit var mockUsernameLookup: QuerySnapshot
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
    val mockQuery = mock<Query>()
    val usernameDoc = mock<DocumentSnapshot>()
    mockUsernameLookup = mock()
    whenever(mockFirestore.collection("usernames")).thenReturn(mockUsernames)
    whenever(mockUsernames.whereEqualTo("uid", "uid-ada")).thenReturn(mockQuery)
    whenever(mockQuery.limit(1)).thenReturn(mockQuery)
    whenever(mockQuery.get()).thenReturn(Tasks.forResult(mockUsernameLookup))
    whenever(mockUsernameLookup.isEmpty).thenReturn(false)
    // A server answer: an empty result then means the username is missing, not just uncached.
    val serverMetadata = mock<SnapshotMetadata>()
    whenever(serverMetadata.isFromCache).thenReturn(false)
    whenever(mockUsernameLookup.metadata).thenReturn(serverMetadata)
    whenever(mockUsernameLookup.documents).thenReturn(listOf(usernameDoc))
    whenever(usernameDoc.id).thenReturn("ada_lovelace")
    val mockUsers = mock<CollectionReference>()
    val mockProfileDoc = mock<DocumentReference>()
    whenever(mockFirestore.collection("users")).thenReturn(mockUsers)
    whenever(mockUsers.document("uid-ada")).thenReturn(mockProfileDoc)
    whenever(mockProfileDoc.set(any(), any<SetOptions>())).thenReturn(Tasks.forResult(null))

    viewModel = AuthViewModel(FirebaseAuthRepository(mockAuth, mockFirestore))

    composeTestRule.setContent {
      SignInScreen(
          authViewModel = viewModel,
          onCreateAccount = {},
          onForgotPassword = {},
          onSignedIn = { signedInCount++ },
      )
    }
  }

  private fun fillAndSubmit(email: String, password: String) {
    composeTestRule.onNodeWithTag(SignInScreenTags.EMAIL_FIELD).performTextInput(email)
    composeTestRule.onNodeWithTag(SignInScreenTags.PASSWORD_FIELD).performTextInput(password)
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()
    composeTestRule.waitForIdle()
  }

  @Test
  fun successfulSignIn_sendsTrimmedEmailToFirebaseAndCallsOnSignedIn() {
    whenever(mockAuth.signInWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(Tasks.forResult(mockAuthResult))

    fillAndSubmit("  ada@epfl.ch ", "secret123")

    verify(mockAuth).signInWithEmailAndPassword("ada@epfl.ch", "secret123")
    assertEquals(
        User(uid = "uid-ada", email = "ada@epfl.ch", username = "ada_lovelace"),
        viewModel.uiState.value.user,
    )
    assertEquals(1, signedInCount)
    composeTestRule.onNodeWithTag(SignInScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun firebaseRejection_showsMappedMessageAndDoesNotSignIn() {
    whenever(mockAuth.signInWithEmailAndPassword("ada@epfl.ch", "wrong"))
        .thenReturn(
            Tasks.forException(
                FirebaseAuthInvalidCredentialsException(
                    "ERROR_WRONG_PASSWORD",
                    "The supplied auth credential is incorrect.",
                )
            )
        )

    fillAndSubmit("ada@epfl.ch", "wrong")

    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_invalid_credentials))
    composeTestRule
        .onNodeWithText("The supplied auth credential is incorrect.")
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).assertIsEnabled()
    assertNull(viewModel.uiState.value.user)
    assertEquals(0, signedInCount)
  }

  @Test
  fun unknownAccount_showsSameMessageAsWrongPassword() {
    whenever(mockAuth.signInWithEmailAndPassword("nobody@epfl.ch", "secret123"))
        .thenReturn(
            Tasks.forException(
                FirebaseAuthInvalidUserException(
                    "ERROR_USER_NOT_FOUND",
                    "There is no user record corresponding to this identifier.",
                )
            )
        )

    fillAndSubmit("nobody@epfl.ch", "secret123")

    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_invalid_credentials))
    composeTestRule
        .onNodeWithText("There is no user record corresponding to this identifier.")
        .assertDoesNotExist()
    assertEquals(0, signedInCount)
  }

  @Test
  fun offline_showsNetworkMessage() {
    whenever(mockAuth.signInWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(
            Tasks.forException(
                FirebaseNetworkException("A network error (such as timeout) has occurred.")
            )
        )

    fillAndSubmit("ada@epfl.ch", "secret123")

    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_network))
    composeTestRule
        .onNodeWithText("A network error (such as timeout) has occurred.")
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).assertIsEnabled()
    assertEquals(0, signedInCount)
  }

  @Test
  fun retryAfterFailure_clearsErrorAndSignsIn() {
    whenever(mockAuth.signInWithEmailAndPassword("ada@epfl.ch", "wrong"))
        .thenReturn(
            Tasks.forException(
                FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "Wrong password")
            )
        )
    whenever(mockAuth.signInWithEmailAndPassword("ada@epfl.ch", "wrong1"))
        .thenReturn(Tasks.forResult(mockAuthResult))
    fillAndSubmit("ada@epfl.ch", "wrong")
    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_invalid_credentials))

    composeTestRule.onNodeWithTag(SignInScreenTags.PASSWORD_FIELD).performTextInput("1")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(SignInScreenTags.ERROR_MESSAGE).assertDoesNotExist()
    assertEquals(1, signedInCount)
  }

  @Test
  fun firebaseReturningNoUser_showsUnknownErrorMessage() {
    whenever(mockAuthResult.user).thenReturn(null)
    whenever(mockAuth.signInWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(Tasks.forResult(mockAuthResult))

    fillAndSubmit("ada@epfl.ch", "secret123")

    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_unknown))
    assertEquals(0, signedInCount)
  }

  @Test
  fun userWithoutUsernameDocument_cannotSignIn() {
    whenever(mockUsernameLookup.isEmpty).thenReturn(true)
    whenever(mockAuth.signInWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(Tasks.forResult(mockAuthResult))

    fillAndSubmit("ada@epfl.ch", "secret123")

    composeTestRule
        .onNodeWithTag(SignInScreenTags.ERROR_MESSAGE)
        .assertTextEquals(string(R.string.error_unknown))
    assertEquals(0, signedInCount)
  }

  @Test
  fun pendingFirebaseRequest_disablesSignInButtonUntilItCompletes() {
    val pending = TaskCompletionSource<AuthResult>()
    whenever(mockAuth.signInWithEmailAndPassword("ada@epfl.ch", "secret123"))
        .thenReturn(pending.task)

    fillAndSubmit("ada@epfl.ch", "secret123")

    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).assertIsNotEnabled()
    assertEquals(0, signedInCount)

    pending.setResult(mockAuthResult)
    composeTestRule.waitForIdle()

    assertEquals(1, signedInCount)
    assertFalse(viewModel.uiState.value.isLoading)
  }
}
