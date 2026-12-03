// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.connectivity.model

/**
 * A [value] read from Firestore, with where it came from.
 *
 * @property isFromCache true when Firestore answered from its on-device cache rather than the
 *   server, for example offline: the value may then be out of date.
 */
data class Fetched<T>(val value: T, val isFromCache: Boolean)
