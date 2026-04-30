package app.reader.core

import platform.UIKit.UIDevice

private class IOSPlatform : Platform {
    override val name: String =
        "iOS ${UIDevice.currentDevice.systemVersion}"
}

actual fun currentPlatform(): Platform = IOSPlatform()
