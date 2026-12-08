// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.auth.model

data class User(
    val uid: String,
    /** Empty when read from another user's public profile, which does not store it. */
    val email: String,
    val username: String,
    /** Storage path of the profile photo, read with ProfileRepository.loadProfilePhoto. */
    val photoPath: String? = null,
    val bio: String = "",
    /**
     * The wallet the user pays and is paid with in USDC (#558), or null if they have none. Only set
     * by the profile repository: the signed-in user from [AuthRepository] always has null, so read
     * the profile for it.
     */
    val walletAddress: String? = null,
    /** Only set by [AuthRepository], for the signed-in user. Other sources leave it false. */
    val isEmailVerified: Boolean = false,
)
