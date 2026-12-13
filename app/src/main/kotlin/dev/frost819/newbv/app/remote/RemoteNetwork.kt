package dev.frost819.newbv.app.remote

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkRequest
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** 只在前台收集。网络回调只触发重读，忽略已经失效的事件地址和同一地址的重复通知。 */
internal fun inputAddresses(context: Context): Flow<String?> =
    callbackFlow<Unit> {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    trySend(Unit)
                }

                override fun onLost(network: Network) {
                    trySend(Unit)
                }

                override fun onLinkPropertiesChanged(
                    network: Network,
                    linkProperties: LinkProperties,
                ) {
                    trySend(Unit)
                }
            }
        val registered =
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    manager.registerDefaultNetworkCallback(callback)
                } else {
                    manager.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
                }
            }.isSuccess
        trySend(Unit)
        awaitClose {
            if (registered) runCatching { manager.unregisterNetworkCallback(callback) }
        }
    }.conflate()
        .addressChanges { localInputAddress(context) }
        .flowOn(Dispatchers.IO)

internal fun Flow<Unit>.addressChanges(read: () -> String): Flow<String?> =
    map { runCatching(read).getOrNull() }.distinctUntilChanged()
