package com.rudnam.wallet.core.data

import com.rudnam.wallet.core.network.WalletNetworkDataSource
import java.lang.reflect.Proxy

/** A server nothing is asked of: a fake one writes only what its test uses (`by unusedNetwork()`). */
internal fun unusedNetwork(): WalletNetworkDataSource =
    Proxy.newProxyInstance(WalletNetworkDataSource::class.java.classLoader, arrayOf(WalletNetworkDataSource::class.java)) { _, m, _ -> error("not used: ${m.name}") } as WalletNetworkDataSource
