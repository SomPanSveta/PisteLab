package app.pistelab.android.data.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

enum class NetworkConnectionType {
    WIFI,
    CELLULAR,
    OTHER,
    OFFLINE
}

/**
 * Lightweight, permission-safe connectivity observer (`ACCESS_NETWORK_STATE` is declared in manifest)
 * used by the GPS & Signal diagnostics sheet to display live internet availability on the mountain.
 */
@Singleton
class NetworkStatusDataSource @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val connectivityManager: ConnectivityManager? by lazy {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }

    @SuppressLint("MissingPermission")
    fun currentConnectionType(): NetworkConnectionType {
        val cm = connectivityManager ?: return NetworkConnectionType.OFFLINE
        val activeNetwork = runCatching { cm.activeNetwork }.getOrNull()
            ?: return NetworkConnectionType.OFFLINE
        val caps = runCatching { cm.getNetworkCapabilities(activeNetwork) }.getOrNull()
            ?: return NetworkConnectionType.OFFLINE
        return resolveType(caps)
    }

    @SuppressLint("MissingPermission")
    fun observeConnectionType(): Flow<NetworkConnectionType> = callbackFlow {
        val cm = connectivityManager
        if (cm == null) {
            trySend(NetworkConnectionType.OFFLINE)
            close()
            return@callbackFlow
        }

        trySend(currentConnectionType())

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(currentConnectionType())
            }

            override fun onLost(network: Network) {
                trySend(currentConnectionType())
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                trySend(resolveType(networkCapabilities))
            }
        }

        val registered = runCatching {
            cm.registerDefaultNetworkCallback(callback)
            true
        }.getOrDefault(false)

        if (!registered) {
            close()
            return@callbackFlow
        }

        awaitClose {
            runCatching { cm.unregisterNetworkCallback(callback) }
        }
    }.distinctUntilChanged()

    private fun resolveType(caps: NetworkCapabilities): NetworkConnectionType {
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            return NetworkConnectionType.OFFLINE
        }
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkConnectionType.WIFI
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkConnectionType.CELLULAR
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkConnectionType.OTHER
            else -> NetworkConnectionType.OFFLINE
        }
    }
}
