package com.sumizuri.app

import platform.Foundation.NSNumber
import platform.Foundation.setValue
import platform.UIKit.*

// The sides the screen of the iPhone is held to. The reader and the player may each ask for some, and the one that asked last wins until it lets go. A chapter opens before the one it takes the place of has gone, so each asks under a name of its own.
internal object ScreenTurn {
    private val asked = LinkedHashMap<Any, ULong>()

    fun hold(owner: Any, sides: ULong) {
        asked.remove(owner)
        asked[owner] = sides
        follow()
    }

    fun release(owner: Any) {
        if (asked.remove(owner) != null) follow()
    }

    // The sides are kept by the app, which the delegate of the app answers iOS with, and the window is asked to turn to them. iOS 16 turns it by its own call on the Swift side, and iOS 15 by setting the side of the device.
    private fun follow() {
        val sides = asked.values.lastOrNull() ?: IosApp.freeSides
        if (IosApp.screenSides == sides) return
        IosApp.screenSides = sides
        val major = UIDevice.currentDevice.systemVersion
            .substringBefore('.')
            .toIntOrNull() ?: 0
        // Kotlin names the classes of iOS directly, so one that only iOS 16 has would stop the app at its start on iOS 15.
        if (major >= 16) {
            IosApp.turnScreen()
        } else {
            val onSide = sides == UIInterfaceOrientationMaskLandscape
            val side = if (onSide) UIInterfaceOrientationLandscapeRight else UIInterfaceOrientationPortrait
            UIDevice.currentDevice.setValue(NSNumber(long = side), forKey = "orientation")
            UIViewController.attemptRotationToDeviceOrientation()
        }
    }
}
