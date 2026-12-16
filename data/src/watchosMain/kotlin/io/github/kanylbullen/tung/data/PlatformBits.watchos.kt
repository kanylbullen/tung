package io.github.kanylbullen.tung.data

import platform.WatchKit.WKHapticType
import platform.WatchKit.WKInterfaceDevice

internal actual fun platformVendorId(): String? = WKInterfaceDevice.currentDevice().identifierForVendor?.UUIDString

internal actual fun platformRestBuzz() {
    WKInterfaceDevice.currentDevice().playHaptic(WKHapticType.WKHapticTypeNotification)
}
