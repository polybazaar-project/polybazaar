// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.connectivity.model

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the device can reach the internet, for features that need it (#339). */
interface ConnectivityRepository {
  /**
   * True while the device has a network that reaches the internet and Android lets this app use it.
   */
  val isOnline: StateFlow<Boolean>
}

/**
 * A [ConnectivityRepository] that follows Android's default network, and whether Android blocks
 * this app's use of it.
 *
 * Its callback is never unregistered: create one per process, with the application context, and
 * share it, so it lives as long as the app does.
 */
class AndroidConnectivityRepository(context: Context) : ConnectivityRepository {

  private val connectivityManager =
      context.applicationContext.getSystemService(ConnectivityManager::class.java)

  private val _isOnline =
      MutableStateFlow(
          reachesInternet(
              connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
          )
      )
  override val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

  /** The default network the callback last reported, or null once it is lost. */
  @Volatile private var defaultNetwork: Network? = connectivityManager.activeNetwork

  /** Whether the default network reaches the internet, whether or not this app may use it. */
  @Volatile private var hasInternet = _isOnline.value

  /**
   * Whether Android blocks this app's use of the default network, as it does for an app in the
   * background (Doze, App Standby): the device stays connected, but Firestore cannot resolve its
   * host, so this app is offline until it is unblocked (#740). Android tells it from API 29.
   */
  @Volatile private var blocked = false

  init {
    connectivityManager.registerDefaultNetworkCallback(
        object : ConnectivityManager.NetworkCallback() {
          // Also called right after a new default network becomes available.
          override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            defaultNetwork = network
            hasInternet = reachesInternet(capabilities)
            update()
          }

          // Also called right after a new default network becomes available, after its
          // capabilities: the previous network's status is replaced at once. The status of a
          // network that is no longer the default is ignored, like in onLost.
          override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
            if (network != defaultNetwork) return
            this@AndroidConnectivityRepository.blocked = blocked
            update()
          }

          // During a Wi-Fi/mobile handoff the old network can be lost after the new one became
          // the default: only losing the current default means the device is offline.
          override fun onLost(network: Network) {
            if (network != defaultNetwork) return
            defaultNetwork = null
            hasInternet = false
            update()
          }
        }
    )
  }

  private fun update() {
    _isOnline.value = hasInternet && !blocked
  }

  /** Whether [capabilities] reach the internet: validated, so not stuck behind a login page. */
  private fun reachesInternet(capabilities: NetworkCapabilities?): Boolean =
      capabilities != null &&
          capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
          capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
