package com.nuvio.tv.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf

/**
 * True when the device currently has an active network. Capability
 * flags are deliberately not consulted beyond presence: DNS-VPN setups
 * present a network without the INTERNET capability, and Wi-Fi without
 * upstream internet still reports the INTERNET capability, so flag-based
 * checks misclassify both directions. "No active network at all"
 * (radios off / airplane mode) is the reliable offline signal; a
 * present-but-dead network fails individual loads instead. Defaults to
 * online when connectivity can't be determined, so a platform quirk
 * (or a mocked context) never blocks the UI.
 */
fun Context.isNetworkOnline(): Boolean {
    val manager = connectivityManagerOrNull() ?: return true
    return runCatching { manager.isNetworkOnline() }.getOrDefault(true)
}

private fun Context.connectivityManagerOrNull(): ConnectivityManager? =
    runCatching {
        getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }.getOrNull()

private fun ConnectivityManager.isNetworkOnline(): Boolean {
    // Offline only on positive evidence: no active network at all.
    // A present network whose capabilities cannot be read yet
    // (transition, or a mocked manager) fails open to online.
    val network = activeNetwork ?: return false
    getNetworkCapabilities(network)
    return true
}

/**
 * Emits the current online state immediately, then again whenever the
 * default network or its capabilities change. Registering for the
 * default network (rather than an INTERNET-capability request) keeps
 * VPN-only setups observable.
 */
fun Context.observeNetworkOnline(): Flow<Boolean> {
    val manager = connectivityManagerOrNull() ?: return flowOf(true)
    return callbackFlow {
        trySend(isNetworkOnline())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(manager.isNetworkOnline())
            }

            override fun onLost(network: Network) {
                // Another network may still be the active one.
                trySend(manager.isNetworkOnline())
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(manager.isNetworkOnline())
            }
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
            .onFailure { trySend(true) }
        awaitClose { runCatching { manager.unregisterNetworkCallback(callback) } }
    }
}
