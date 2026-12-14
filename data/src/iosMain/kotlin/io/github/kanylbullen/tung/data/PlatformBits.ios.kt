package io.github.kanylbullen.tung.data

import platform.AudioToolbox.AudioServicesPlaySystemSound
import platform.AudioToolbox.kSystemSoundID_Vibrate
import platform.UIKit.UIDevice

internal actual fun platformVendorId(): String? = UIDevice.currentDevice.identifierForVendor?.UUIDString

internal actual fun platformRestBuzz() {
    AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
}
