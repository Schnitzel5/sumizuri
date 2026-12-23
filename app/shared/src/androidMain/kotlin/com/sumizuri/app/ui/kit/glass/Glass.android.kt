package com.sumizuri.app.ui.kit.glass

import android.os.Build

// The first Android with blur draws it only once and does not follow what moves behind it, so it is left out there.
internal actual val canBlurBehind: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2
