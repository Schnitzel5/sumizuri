package com.sumizuri.app.data.download

// Whether the device is on Wi-Fi or another connection that is not metered. Where the system cannot tell, as on a computer, it counts as one.
expect fun onUnmeteredNetwork(): Boolean

// Whether the system can tell the kind of connection, so the choice of Wi-Fi only means something.
expect val canTellNetwork: Boolean

// Whether the device is on any network at all, a home network with no internet too. Where the system cannot tell, it counts as being on one.
expect fun hasConnection(): Boolean

// Whether the system found the internet behind the network, as a Wi-Fi may be on and lead nowhere. Where it cannot tell, this is the same as being on a network.
expect fun hasInternet(): Boolean
